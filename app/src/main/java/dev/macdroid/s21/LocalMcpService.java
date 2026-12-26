// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.content.Context;
import android.system.Os;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;

/** Owner-started, authenticated loopback MCP sidecar in the macOS guest. */
final class LocalMcpService {
    private static Process process;
    private static String token;
    static final int PORT=8766;
    static synchronized void start(Context context,BuildEngine engine) throws Exception {
        if (process!=null && process.isAlive()) return;
        if (engine.demo || !new File(engine.root,"sbin/launchd").isFile())
            throw new IOException("macOS guest is unavailable");
        File directory=new File(engine.root,"private/var/tmp/macdroid/mcp");
        Files.createDirectories(directory.toPath());
        File binary=new File(directory,"workspace-mcp");
        File temp=new File(directory,"workspace-mcp.new");
        try (InputStream input=context.getAssets().open("workspace-mcp-darwin-arm64")) {
            Files.copy(input,temp.toPath(),StandardCopyOption.REPLACE_EXISTING);
        }
        Os.chmod(temp.getAbsolutePath(),0755);
        Files.move(temp.toPath(),binary.toPath(),StandardCopyOption.REPLACE_EXISTING);
        byte[] secret=new byte[32]; new SecureRandom().nextBytes(secret);
        token=Base64.encodeToString(secret,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
        File credential=new File(directory,"token");
        Files.write(credential.toPath(),token.getBytes(StandardCharsets.US_ASCII));
        Os.chmod(credential.getAbsolutePath(),0600);
        File scratch=Files.createTempDirectory(engine.files.toPath(),"mcp-").toFile();
        File log=new File(engine.files,"local-mcp.log");
        ProcessBuilder builder=new ProcessBuilder(engine.loader.getAbsolutePath(),"--root",
                engine.root.getAbsolutePath(),"--scratch",scratch.getAbsolutePath(),"--panel-port","0",
                "/private/var/tmp/macdroid/mcp/workspace-mcp","-listen","127.0.0.1:"+PORT,
                "-profile","full","-root","computer=/");
        builder.redirectErrorStream(true).redirectOutput(log);
        try { process=builder.start(); }
        catch (Exception e) { credential.delete(); engine.remove(scratch); token=null; throw e; }
        Process launched=process;
        Thread cleanup=new Thread(() -> {
            try { launched.waitFor(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            finally { try { engine.remove(scratch); } catch (IOException ignored) { } }
        },"MacDroid MCP lifecycle");
        cleanup.setDaemon(true); cleanup.start();
    }
    static synchronized void stop() {
        if (process!=null) process.destroy();
        process=null; token=null;
    }
    static synchronized String status() {
        if (process==null || !process.isAlive()) return "stopped";
        try (Socket socket=new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1",PORT),1000);
            socket.setSoTimeout(1000);
            OutputStream out=socket.getOutputStream();
            out.write(("GET /health HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer "+token+
                    "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            String line=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII)).readLine();
            return line!=null && line.startsWith("HTTP/1.1 200") ? "ready" : "starting";
        } catch (IOException e) { return "starting"; }
    }
    static synchronized String connection() throws IOException {
        if (!"ready".equals(status())) throw new IOException("Local MCP is not ready");
        return "endpoint=http://127.0.0.1:"+PORT+"/mcp\ntoken="+token+"\n";
    }
    static synchronized boolean isRunning() {
        return process!=null && process.isAlive() && token!=null;
    }

    static void relay(byte[] request,OutputStream client) throws IOException {
        String credential;
        synchronized (LocalMcpService.class) {
            if (!isRunning()) throw new IOException("Start Local MCP in MacDroid.");
            credential=token;
        }
        try (Socket socket=new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1",PORT),2000);
            // run_command supports up to 30 minutes. Leave a small transport
            // margin so long Xcode workflows can finish without a relay timeout.
            socket.setSoTimeout(1830000);
            OutputStream upstream=socket.getOutputStream();
            upstream.write(("POST /mcp HTTP/1.1\r\nHost: 127.0.0.1\r\n"+
                    "Authorization: Bearer "+credential+"\r\nContent-Type: application/json\r\n"+
                    "Accept: application/json, text/event-stream\r\nContent-Length: "+request.length+
                    "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            upstream.write(request);
            upstream.flush();
            InputStream response=socket.getInputStream();
            byte[] buffer=new byte[8192];
            int count;
            while ((count=response.read(buffer))!=-1) client.write(buffer,0,count);
            client.flush();
        }
    }

    static void log(BuildEngine engine,OutputStream out) throws IOException {
        File log=new File(engine.files,"local-mcp.log");
        if (!log.isFile()) return;
        try (RandomAccessFile input=new RandomAccessFile(log,"r")) {
            input.seek(Math.max(0,input.length()-16384));
            byte[] buffer=new byte[4096]; int n;
            while ((n=input.read(buffer))!=-1) out.write(buffer,0,n);
        }
    }
}
