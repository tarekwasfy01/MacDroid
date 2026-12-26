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

/** Authenticated full-access MCP launched as root inside the macOS guest. */
final class LocalMcpService {
    static final int PORT=8767;
    private static Process process;
    private static String token;
    private static final String DIRECTORY="/private/var/tmp/macdroid/mcp/";
    private static final String BIN=DIRECTORY+"workspace-mcp";
    private static final String LOG="local-mcp-root.log";

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("macdroid_privileged_mcp",Context.MODE_PRIVATE);
    }
    static synchronized void start(Context context,BuildEngine engine) throws Exception {
        restore(context);
        if ("ready".equals(status())) return;
        if (engine.demo || !new File(engine.root,"sbin/launchd").isFile())
            throw new IOException("macOS guest is unavailable");
        File directory=BuildEngine.safe(engine.root,DIRECTORY.substring(1));
        Files.createDirectories(directory.toPath());
        copy(context,"workspace-mcp-darwin-arm64",new File(directory,"workspace-mcp"));
        File credential=new File(directory,"token");
        if (token==null) {
            byte[] secret=new byte[32]; new SecureRandom().nextBytes(secret);
            token=Base64.encodeToString(secret,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
            if (!prefs(context).edit().putString("token",token).commit())
                throw new IOException("Cannot save MCP credential");
        }
        Files.write(credential.toPath(),token.getBytes(StandardCharsets.US_ASCII));
        Os.chmod(credential.getAbsolutePath(),0600);
        File scratch=Files.createTempDirectory(engine.files.toPath(),"root-mcp-").toFile();
        File log=new File(engine.files,LOG);
        ProcessBuilder builder=new ProcessBuilder(engine.loader.getAbsolutePath(),"--root",
                engine.root.getAbsolutePath(),"--scratch",scratch.getAbsolutePath(),"--panel-port","0",
                BIN,"-listen","127.0.0.1:"+PORT,"-profile","full","-root","computer=/",
                "-token-file",DIRECTORY+"token");
        builder.redirectErrorStream(true).redirectOutput(log);
        process=builder.start();
        long deadline=android.os.SystemClock.elapsedRealtime()+20000;
        while (android.os.SystemClock.elapsedRealtime()<deadline) {
            if ("ready".equals(status())) {
                Process launched=process;
                Thread cleanup=new Thread(() -> {
                    try { launched.waitFor(); } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    } finally { try { engine.remove(scratch); } catch (IOException ignored) { } }
                },"MacDroid root MCP lifecycle");
                cleanup.setDaemon(true); cleanup.start();
                return;
            }
            if (!process.isAlive()) break;
            Thread.sleep(250);
        }
        String detail="";
        if (log.isFile()) try (RandomAccessFile f=new RandomAccessFile(log,"r")) {
            long start=Math.max(0,f.length()-4096); f.seek(start);
            byte[] data=new byte[(int)(f.length()-start)]; f.readFully(data);
            detail=new String(data,StandardCharsets.UTF_8);
        }
        process.destroy(); process=null;
        engine.remove(scratch);
        throw new IOException("Root MCP failed to start"+(detail.isEmpty()?"":"\n"+detail));
    }
    private static void copy(Context c,String asset,File dest) throws IOException {
        try (InputStream input=c.getAssets().open(asset)) {
            Files.copy(input,dest.toPath(),StandardCopyOption.REPLACE_EXISTING);
        }
    }
    static synchronized void restore(Context c) {
        if (token==null) token=prefs(c).getString("token",null);
    }
    static synchronized String status() {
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
    static synchronized String connection() throws IOException {
        if (!"ready".equals(status())) throw new IOException("Privileged MCP is not ready");
        return "endpoint=http://127.0.0.1:"+PORT+"/mcp\ntoken="+token+"\n";
    }
    static synchronized boolean isRunning() { return "ready".equals(status()); }
    static synchronized void stop() {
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
        if (process!=null) process.destroy();
        process=null;
    }
    static void relay(byte[] request,OutputStream client) throws IOException {
        String credential;
        synchronized (LocalMcpService.class) {
            if (!isRunning()) throw new IOException("Privileged MCP is not ready.");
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
    static void log(BuildEngine engine,OutputStream out) throws IOException {
        out.write(("mcp="+status()+"\nGuest process: isolated root MCP\n").getBytes(StandardCharsets.UTF_8));
    }
}
