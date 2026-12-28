// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.content.Context;
import android.content.SharedPreferences;
import android.system.Os;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;

/** Authenticated MCP launched in the macOS desktop session. */
final class LocalMcpService {
    static final int PORT=18768;
    private static String token;
    private static final String AGENTS="Users/darwin/Library/LaunchAgents";
    private static final String AGENT="dev.macdroid.desktop-mcp.plist";
    private static final String DIRECTORY="/Users/darwin/MacDroid/guest-worker/desktop-mcp/";

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("macdroid_privileged_mcp",Context.MODE_PRIVATE);
    }
    static synchronized void start(Context context,BuildEngine engine) throws Exception {
        restore(context);
        boolean alreadyReady="ready".equals(status(context));
        if (engine.demo || !new File(engine.root,"sbin/launchd").isFile())
            throw new IOException("macOS guest is unavailable");
        File directory=BuildEngine.safe(engine.root,DIRECTORY.substring(1));
        Files.createDirectories(directory.toPath());
        Os.chmod(directory.getAbsolutePath(),0700);
        install(context,"workspace-mcp-darwin-arm64",directory,"workspace-mcp",0700);
        install(context,"start-desktop-mcp.sh",directory,"start-mcp.sh",0700);
        install(context,"remote-desktop/guest.sh",directory,"guest.sh",0700);
        install(context,"remote-desktop/input.swift",directory,"input.swift",0600);
        if (token==null) {
            byte[] secret=new byte[32];
            new SecureRandom().nextBytes(secret);
            token=Base64.encodeToString(secret,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
            if (!prefs(context).edit().putString("token",token).commit()) {
                token=null;
                throw new IOException("Cannot save MCP credential");
            }
        }
        Path credential=Files.createTempFile(directory.toPath(),".token-",".tmp");
        try {
            Os.chmod(credential.toString(),0600);
            Files.write(credential,token.getBytes(StandardCharsets.US_ASCII));
            Files.move(credential,new File(directory,"token").toPath(),
                    StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(credential); }

        File agents=BuildEngine.safe(engine.root,AGENTS);
        Files.createDirectories(agents.toPath());
        install(context,AGENT,agents,AGENT,0644);

        File scratch=Files.createTempDirectory(engine.files.toPath(),"desktop-mcp-setup-").toFile();
        try {
            for (String name : new String[]{"workspace-mcp","start-mcp.sh","guest.sh","input.swift","token"})
                GuestBuildWorker.ownWorkspace(engine,scratch,DIRECTORY+name,false);
            GuestBuildWorker.ownWorkspace(engine,scratch,DIRECTORY,false);
            GuestBuildWorker.ownWorkspace(engine,scratch,"/"+AGENTS+"/"+AGENT,false);
        } finally { BuildEngine.remove(scratch); }

        if (alreadyReady) {
            // Refresh the capture helper even when the MCP service is already running.
            MacDroidPanelControl.awaitDesktop();
            MacDroidPanelControl.launchWorker(DIRECTORY+"start-mcp.sh --register");
            return;
        }
        MacDroidPanelControl.awaitDesktop();
        MacDroidPanelControl.launchWorker(DIRECTORY+"start-mcp.sh --register");
        long deadline=android.os.SystemClock.elapsedRealtime()+30000;
        while (android.os.SystemClock.elapsedRealtime()<deadline) {
            if ("ready".equals(status(context))) return;
            Thread.sleep(500);
        }
        throw new IOException("Desktop MCP did not start. Check the unlocked guest desktop and mcp-log.");
    }

    private static void install(Context context,String asset,File directory,String name,int mode) throws Exception {
        Path staged=Files.createTempFile(directory.toPath(),".mcp-",".tmp");
        try (InputStream input=context.getAssets().open(asset)) {
            Files.copy(input,staged,StandardCopyOption.REPLACE_EXISTING);
            Os.chmod(staged.toString(),mode);
            Files.move(staged,new File(directory,name).toPath(),
                    StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(staged); }
    }

    static synchronized void restore(Context c) {
        if (token==null) token=prefs(c).getString("token",null);
    }
    static synchronized String status(Context context) {
        restore(context);
        if (token==null) return "stopped";
        try (Socket socket=new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1",PORT),1000);
            socket.setSoTimeout(1500);
            OutputStream out=socket.getOutputStream();
            out.write(("GET /health HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer "+token+
                    "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            String line=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII)).readLine();
            if (line!=null && line.startsWith("HTTP/1.1 200")) return "ready";
        } catch (IOException ignored) { }
        return "stopped";
    }
    static synchronized String connection(Context context) throws IOException {
        restore(context);
        if (!"ready".equals(status(context))) throw new IOException("Privileged MCP is not ready");
        return "endpoint=http://127.0.0.1:"+PORT+"/mcp\ntoken="+token+"\n";
    }
    static synchronized boolean isRunning(Context context) { return "ready".equals(status(context)); }
    static synchronized void stop(Context context) {
        restore(context);
        String credential=token;
        if (credential!=null) try (Socket socket=new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1",PORT),1000);
            OutputStream out=socket.getOutputStream();
            out.write(("POST /admin/shutdown HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer "+
                    credential+"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.flush(); socket.setSoTimeout(1500);
            new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII)).readLine();
        } catch (IOException ignored) { }
    }
    static void relay(Context context,byte[] request,OutputStream client) throws IOException {
        String credential;
        synchronized (LocalMcpService.class) {
            if (!isRunning(context)) throw new IOException("Privileged MCP is not ready.");
            credential=token;
        }
        try (Socket socket=new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1",PORT),2000);
            socket.setSoTimeout(1830000);
            OutputStream upstream=socket.getOutputStream();
            upstream.write(("POST /mcp HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer "+credential+
                    "\r\nContent-Type: application/json\r\nAccept: application/json, text/event-stream"+
                    "\r\nContent-Length: "+request.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            upstream.write(request); upstream.flush();
            byte[] buffer=new byte[8192]; int count;
            InputStream response=socket.getInputStream();
            while ((count=response.read(buffer))!=-1) client.write(buffer,0,count);
            client.flush();
        }
    }
    static void log(Context context,BuildEngine engine,OutputStream out) throws IOException {
        out.write(("mcp="+status(context)+"\nGuest process: desktop user MCP\n").getBytes(StandardCharsets.UTF_8));
        File log=BuildEngine.safe(engine.root,DIRECTORY.substring(1)+"mcp.log");
        if (log.isFile()) try (RandomAccessFile file=new RandomAccessFile(log,"r")) {
            int length=(int)Math.min(4096,file.length());
            file.seek(file.length()-length);
            byte[] tail=new byte[length];
            file.readFully(tail);
            out.write(tail);
        }
    }
}
