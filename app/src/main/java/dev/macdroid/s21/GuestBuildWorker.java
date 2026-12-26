// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Optional Xcode worker explicitly started in the booted guest. */
final class GuestBuildWorker {
    static final String DIRECTORY="/Users/darwin/MacDroid/guest-worker/";
    private static final Pattern DATA=Pattern.compile("\"data\":\"([A-Za-z0-9+/=]+)\"");
    private static final Pattern EXIT=Pattern.compile("\"exit\":(-?[0-9]+)");

    static String prepare(BuildEngine engine,InputStream input) throws Exception {
        File root=engine.root;
        File dir=BuildEngine.safe(root,DIRECTORY.substring(1));
        Files.createDirectories(dir.toPath());
        Path target=new File(dir,"worker").toPath();
        Path temp=Files.createTempFile(dir.toPath(),".worker-",".tmp");
        try {
            Files.copy(input,temp,StandardCopyOption.REPLACE_EXISTING);
            if (!temp.toFile().setExecutable(true,true)) throw new IOException("Cannot make worker executable");
            Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temp); }
        File desktop=BuildEngine.safe(root,"Users/darwin/Desktop");
        Files.createDirectories(desktop.toPath());
        Path launcher=new File(desktop,"Start-MacDroid-Worker.command").toPath();
        String script="#!/bin/sh\nworker="+DIRECTORY+"worker\n"+
                "if [ ! -x \"$worker\" ]; then echo 'Worker missing'; exit 1; fi\n"+
                "if ! /bin/launchctl print system >/dev/null 2>&1; then echo 'Bootstrap unavailable'; exit 1; fi\n"+
                "if [ -f "+DIRECTORY+"token ]; then echo 'Worker token exists. Check the running worker before restarting.'; exit 1; fi\n"+
                "if ! /usr/bin/xcrun -sdk macosx metal -v >/dev/null 2>&1; then\n"+
                "  xb=/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild\n"+
                "  dmg="+DIRECTORY+"metalToolchain.dmg\n"+
                "  if [ -f \"$dmg\" ]; then\n"+
                "    \"$xb\" -importComponent metalToolchain -importPath \"$dmg\" || echo 'Metal import failed.'\n"+
                "  else\n"+
                "    \"$xb\" -downloadComponent metalToolchain || echo 'Metal download failed. A matching exported component can be placed at the guest-worker/metalToolchain.dmg path.'\n"+
                "  fi\n"+
                "  /usr/bin/xcrun -sdk macosx metal -v >/dev/null 2>&1 || echo 'Metal builds remain unavailable.'\n"+
                "fi\n"+
                "echo 'Starting MacDroid Xcode worker. Press Control-C to stop.'\n"+
                "exec \"$worker\" -token-file "+DIRECTORY+"token\n";
        if (!Files.exists(launcher,LinkOption.NOFOLLOW_LINKS)) {
            Files.write(launcher,script.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
            if (!launcher.toFile().setExecutable(true,true)) throw new IOException("Cannot make launcher executable");
        }
        File scratch=Files.createTempDirectory(engine.files.toPath(),"worker-setup-").toFile();
        try {
            Process p=new ProcessBuilder(engine.loader.getAbsolutePath(),"--root",root.getAbsolutePath(),
                    "--scratch",scratch.getAbsolutePath(),"--panel-port","0","/usr/sbin/chown",
                    "501:20",DIRECTORY,DIRECTORY+"worker","/Users/darwin/Desktop/Start-MacDroid-Worker.command")
                    .redirectErrorStream(true).redirectOutput(new File(scratch,"chown.log")).start();
            if (!p.waitFor(30,java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("Guest worker ownership setup timed out");
            }
            if (p.exitValue()!=0) throw new IOException("Guest worker ownership setup failed");
        } finally { BuildEngine.remove(scratch); }
        return "Worker staged. Open Start-MacDroid-Worker.command on the macOS desktop.\n";
    }

    private static HttpURLConnection connect(String path,String token,int port) throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL("http://127.0.0.1:"+port+path).openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(5000);
        c.setReadTimeout(1800000);
        c.setRequestProperty("Authorization","Bearer "+token);
        return c;
    }

    private static String quote(String value) {
        StringBuilder b=new StringBuilder("\"");
        for (int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if (c=='"' || c=='\\') b.append('\\').append(c);
            else if (c<32) b.append(String.format(Locale.ROOT,"\\u%04x",(int)c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    static void ownWorkspace(BuildEngine engine,File scratch,String guestPath,boolean recursive) throws Exception {
        List<String> command=new ArrayList<>(Arrays.asList(engine.loader.getAbsolutePath(),
                "--root",engine.root.getAbsolutePath(),"--scratch",scratch.getAbsolutePath(),
                "--panel-port","0","/usr/sbin/chown"));
        if (recursive) command.add("-R");
        command.add("501:20");
        command.add(guestPath);
        Process p=new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(new File(scratch,"workspace-owner.log")).start();
        if (!p.waitFor(120,java.util.concurrent.TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IOException("Guest workspace ownership setup timed out");
        }
        if (p.exitValue()!=0) throw new IOException("Guest workspace ownership setup failed");
    }

    static boolean active(BuildEngine engine) {
        return new File(engine.root,DIRECTORY.substring(1)+"token").isFile();
    }

    static int invoke(BuildEngine engine,BuildEngine.Task task,List<String> args,
                      OutputStream out,ByteArrayOutputStream capture) throws Exception {
        File tokenFile=new File(engine.root,DIRECTORY.substring(1)+"token");
        if (!tokenFile.isFile()) return -1;
        if (tokenFile.length()>128) throw new IOException("Invalid guest worker token file");
        String token=new String(Files.readAllBytes(tokenFile.toPath()),StandardCharsets.US_ASCII).trim();
        if (!token.matches("[A-Za-z0-9_-]{43}")) throw new IOException("Invalid guest worker token file");
        File endpoint=new File(tokenFile.getParentFile(),"endpoint");
        int port=18767;
        if (endpoint.isFile()) {
            if (endpoint.length()>5) throw new IOException("Invalid guest worker endpoint");
            try { port=Integer.parseInt(new String(Files.readAllBytes(endpoint.toPath()),StandardCharsets.US_ASCII).trim()); }
            catch (NumberFormatException e) { throw new IOException("Invalid guest worker endpoint",e); }
            if (port<1024 || port>65535) throw new IOException("Invalid guest worker port");
        }
        HttpURLConnection status=connect("/v1/status",token,port);
        try {
            status.setReadTimeout(5000);
            if (status.getResponseCode()!=200) throw new IOException("Guest worker authentication failed");
            StringBuilder body=new StringBuilder();
            try (BufferedReader reader=new BufferedReader(new InputStreamReader(status.getInputStream(),StandardCharsets.UTF_8))) {
                String line;
                while ((line=reader.readLine())!=null && body.length()<4096) body.append(line);
            }
            if (!body.toString().contains("\"protocol\":1") ||
                    !body.toString().contains("\"bootstrap_available\":true"))
                throw new IOException("Guest worker cannot access the macOS bootstrap domain");
        } finally { status.disconnect(); }
        StringBuilder json=new StringBuilder("{\"args\":[");
        for (int i=1;i<args.size();i++) {
            if (i>1) json.append(',');
            json.append(quote(args.get(i)));
        }
        json.append("]}");
        HttpURLConnection c=connect("/v1/run",token,port);
        task.connection=c;
        try {
            if (task.cancelled) return 130;
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");
            try (OutputStream request=c.getOutputStream()) {
                request.write(json.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (c.getResponseCode()!=200) throw new IOException("Guest worker rejected the build request");
            BuildEngine.XcodeOutput diagnostics=new BuildEngine.XcodeOutput();
            Integer exit=null;
            try (BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))) {
                String line;
                while ((line=reader.readLine())!=null) {
                    if (task.cancelled) return 130;
                    Matcher data=DATA.matcher(line), end=EXIT.matcher(line);
                    if (data.find()) {
                        byte[] bytes=Base64.getDecoder().decode(data.group(1));
                        diagnostics.accept(bytes,bytes.length);
                        if (diagnostics.succeeded) task.xcodeSuccess=true;
                        if (capture!=null && capture.size()<65536) capture.write(bytes,0,bytes.length);
                        out.write(bytes); out.flush();
                    } else if (end.find()) exit=Integer.valueOf(end.group(1));
                    else if (line.equals("{\"heartbeat\":true}")) continue;
                    else throw new IOException("Invalid guest worker response");
                }
            }
            if (exit==null) throw new IOException("Guest worker disconnected before reporting its exit status");
            return task.cancelled ? 130 : diagnostics.aborted && exit==0 ? 134 : exit;
        } finally {
            task.connection=null;
            c.disconnect();
        }
    }
}
