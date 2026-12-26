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

/** Persistent, authenticated root MCP in the macOS guest. */
final class LocalMcpService {
    static final int PORT=8767;
    private static String token;
    private static long requestedAt;
    private static final String STAGE=GuestBuildWorker.DIRECTORY+"privileged-mcp/";

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("macdroid_privileged_mcp",Context.MODE_PRIVATE);
    }
    static synchronized void start(Context context,BuildEngine engine) throws Exception {
        if (engine.demo || !new File(engine.root,"sbin/launchd").isFile())
            throw new IOException("macOS guest is unavailable");
        if (token==null) token=prefs(context).getString("token",null);
        if ("ready".equals(status())) return;
        if (requestedAt!=0 && android.os.SystemClock.elapsedRealtime()-requestedAt<300000) return;
        if (!MacDroidPanelControl.available())
            throw new IOException("Open and unlock the macOS desktop to approve privileged MCP installation.");
        if (token==null) {
            byte[] secret=new byte[32]; new SecureRandom().nextBytes(secret);
            token=Base64.encodeToString(secret,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
            if (!prefs(context).edit().putString("token",token).commit())
                throw new IOException("Cannot save MCP credential");
        }
        File dir=BuildEngine.safe(engine.root,STAGE.substring(1));
        Files.createDirectories(dir.toPath());
        copy(context,"workspace-mcp-darwin-arm64",new File(dir,"workspace-mcp"));
        copy(context,"install-privileged-mcp.sh",new File(dir,"install.sh"));
        copy(context,"privileged-mcp.plist",new File(dir,"daemon.plist"));
        File credential=new File(dir,"token");
        Files.write(credential.toPath(),token.getBytes(StandardCharsets.US_ASCII));
        Os.chmod(credential.getAbsolutePath(),0600);
        String approve="#!/bin/sh\necho 'Approve MacDroid privileged MCP installation with your macOS administrator password.'\n"+
                "/usr/bin/sudo /bin/sh "+STAGE+"install.sh install\n"+
                "result=$?; echo \"MacDroid setup exit: $result\"; exit \"$result\"\n";
        Files.write(new File(dir,"approve.sh").toPath(),approve.getBytes(StandardCharsets.UTF_8));
        File scratch=Files.createTempDirectory(engine.files.toPath(),"privileged-owner-").toFile();
        try { GuestBuildWorker.ownWorkspace(engine,scratch,STAGE.substring(0,STAGE.length()-1),true); }
        finally { BuildEngine.remove(scratch); }
        MacDroidPanelControl.launchWorker(STAGE+"approve.sh");
        requestedAt=android.os.SystemClock.elapsedRealtime();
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
            if (line!=null && line.startsWith("HTTP/1.1 200")) { requestedAt=0; return "ready"; }
        } catch (IOException ignored) { }
        return requestedAt!=0 && android.os.SystemClock.elapsedRealtime()-requestedAt<300000
                ? "approval_required" : "stopped";
    }
    static synchronized String connection() throws IOException {
        if (!"ready".equals(status())) throw new IOException("Privileged MCP is not ready");
        return "endpoint=http://127.0.0.1:"+PORT+"/mcp\ntoken="+token+"\n";
    }
    static synchronized boolean isRunning() { return "ready".equals(status()); }
    // The guest LaunchDaemon persists across Android service restarts.
    static synchronized void stop() { requestedAt=0; }
    static void uninstall(BuildEngine engine) throws Exception {
        if (!MacDroidPanelControl.available()) throw new IOException("Unlock the macOS desktop first");
        File dir=BuildEngine.safe(engine.root,STAGE.substring(1));
        if (!new File(dir,"install.sh").isFile()) throw new IOException("Privileged MCP installer is missing");
        String script="#!/bin/sh\n/usr/bin/sudo /bin/sh "+STAGE+"install.sh remove\n";
        Files.write(new File(dir,"remove.sh").toPath(),script.getBytes(StandardCharsets.UTF_8));
        MacDroidPanelControl.launchWorker(STAGE+"remove.sh");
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
        out.write(("mcp="+status()+"\nGuest service: system/dev.macdroid.mcp\n").getBytes(StandardCharsets.UTF_8));
    }
}
