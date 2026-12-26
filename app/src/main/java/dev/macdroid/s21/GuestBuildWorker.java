// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Xcode worker and matching Metal setup in the booted guest. */
final class GuestBuildWorker {
    static final String DIRECTORY="/Users/darwin/MacDroid/guest-worker/desktop/";
    private static final String METAL_ID="com.apple.dt.toolchain.Metal.32023.925.10";

    // The extracted Metal component is selected only for its matching Xcode build.
    static void selectMatchingMetal(BuildEngine engine,List<String> args) throws IOException {
        File info=new File(engine.root,"Users/darwin/Library/Developer/Toolchains/Metal.xctoolchain/ToolchainInfo.plist");
        File compiler=new File(info.getParentFile(),"usr/metal/32023/bin/metal");
        File version=new File(engine.root,"Applications/Xcode.app/Contents/version.plist");
        if (!info.isFile() || !compiler.isFile() || !version.isFile()) return;
        if (info.length()>65536 || version.length()>65536) return;
        String metadata=new String(Files.readAllBytes(info.toPath()),StandardCharsets.ISO_8859_1);
        String build=new String(Files.readAllBytes(version.toPath()),StandardCharsets.ISO_8859_1);
        if (metadata.contains(METAL_ID) && build.contains("27C47"))
            Collections.addAll(args,"-toolchain",METAL_ID);
    }
    private static final Pattern DATA=Pattern.compile("\"data\":\"([A-Za-z0-9+/=]+)\"");
    private static final Pattern EXIT=Pattern.compile("\"exit\":(-?[0-9]+)");

    static String prepare(BuildEngine engine,InputStream input,InputStream metalInstaller,InputStream sevenZip) throws Exception {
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
        Files.copy(metalInstaller,new File(dir,"install-metal.py").toPath(),StandardCopyOption.REPLACE_EXISTING);
        File zip=new File(dir,"7zz");
        Files.copy(sevenZip,zip.toPath(),StandardCopyOption.REPLACE_EXISTING);
        if (!zip.setExecutable(true,true)) throw new IOException("Cannot make 7zz executable");
        Path start=new File(dir,"start-worker.sh").toPath();
        String startup="#!/bin/sh\nset -eu\n"+
                "d="+DIRECTORY+"\n"+
                "if [ -x /Users/darwin/Library/Developer/Toolchains/Metal.xctoolchain/usr/metal/32023/bin/metal ]; then rm -f \"$d/metal-27C47.aar\" \"$d/metal-27C47.key\"; fi\n"+
                "if [ -f \"$d/metal-27C47.key\" ] || ( [ ! -x /Users/darwin/Library/Developer/Toolchains/Metal.xctoolchain/usr/metal/32023/bin/metal ] && ! /usr/bin/xcrun -sdk macosx metal -v >/dev/null 2>&1 ); then\n"+
                "  if [ -f \"$d/metal-27C47.aar\" ] && [ -f \"$d/metal-27C47.key\" ]; then\n"+
                "    if ! /usr/bin/python3 \"$d/install-metal.py\" --aea \"$d/metal-27C47.aar\" --key \"$d/metal-27C47.key\" --7zz \"$d/7zz\" > \"$d/metal-setup.log\" 2>&1; then\n"+
                "      echo 'Metal installation failed; see metal-setup.log' >&2; exit 1; fi\n"+
                "    rm -f \"$d/metal-27C47.aar\" \"$d/metal-27C47.key\"\n"+
                "  else\n"+
                "    if ! /Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild -downloadComponent metalToolchain > \"$d/metal-setup.log\" 2>&1; then\n"+
                "      echo 'Metal component download failed; see metal-setup.log' >&2; exit 1; fi\n"+
                "  fi\n"+
                "fi\n"+
                "if [ -f \"$d/token\" ] && [ -f \"$d/endpoint\" ]; then\n"+
                "  if /usr/bin/python3 -c 'import pathlib,urllib.request,json; d=pathlib.Path(\""+DIRECTORY+"\"); p=int((d/\"endpoint\").read_text()); t=(d/\"token\").read_text().strip(); r=urllib.request.Request(\"http://127.0.0.1:%d/v1/status\"%p,headers={\"Authorization\":\"Bearer \"+t}); assert json.load(urllib.request.urlopen(r,timeout=5))[\"bootstrap_available\"]' >/dev/null 2>&1; then exit 0; fi\n"+
                "fi\n"+
                "rm -f \"$d/token\" \"$d/endpoint\"\n"+
                "exec \"$d/worker\" -token-file \"$d/token\"\n";
        Files.write(start,startup.getBytes(StandardCharsets.UTF_8));
        File agents=BuildEngine.safe(root,"Users/darwin/Library/LaunchAgents");
        Files.createDirectories(agents.toPath());
        Path agent=new File(agents,"dev.macdroid.xcode-desktop-worker.plist").toPath();
        String plist="<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"+
                "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n"+
                "<plist version=\"1.0\"><dict><key>Label</key><string>dev.macdroid.xcode-desktop-worker</string>"+
                "<key>ProgramArguments</key><array><string>/bin/sh</string><string>"+DIRECTORY+"start-worker.sh</string></array>"+
                "<key>RunAtLoad</key><true/><key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>"+
                "<key>ThrottleInterval</key><integer>30</integer>"+
                "<key>StandardOutPath</key><string>"+DIRECTORY+"launcher.log</string>"+
                "<key>StandardErrorPath</key><string>"+DIRECTORY+"launcher.log</string></dict></plist>\n";
        Files.write(agent,plist.getBytes(StandardCharsets.UTF_8));
        File desktop=BuildEngine.safe(root,"Users/darwin/Desktop");
        Files.createDirectories(desktop.toPath());
        Path launcher=new File(desktop,"Start-MacDroid-Server.command").toPath();
        String script="#!/bin/sh\nexec /bin/sh "+DIRECTORY+"start-worker.sh\n";
        if (!Files.exists(launcher,LinkOption.NOFOLLOW_LINKS)) {
            Files.write(launcher,script.getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
            if (!launcher.toFile().setExecutable(true,true)) throw new IOException("Cannot make launcher executable");
        }
        File scratch=Files.createTempDirectory(engine.files.toPath(),"worker-setup-").toFile();
        try {
            Process p=new ProcessBuilder(engine.loader.getAbsolutePath(),"--root",root.getAbsolutePath(),
                    "--scratch",scratch.getAbsolutePath(),"--panel-port","0","/usr/sbin/chown",
                    "501:20",DIRECTORY,DIRECTORY+"worker",DIRECTORY+"start-worker.sh",DIRECTORY+"install-metal.py",DIRECTORY+"7zz",
                    "/Users/darwin/Desktop/Start-MacDroid-Server.command","/Users/darwin/Library/LaunchAgents",
                    "/Users/darwin/Library/LaunchAgents/dev.macdroid.xcode-desktop-worker.plist")
                    .redirectErrorStream(true).redirectOutput(new File(scratch,"chown.log")).start();
            if (!p.waitFor(30,java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("Guest worker ownership setup timed out");
            }
            if (p.exitValue()!=0) throw new IOException("Guest worker ownership setup failed");
        } finally { BuildEngine.remove(scratch); }
        return "Worker staged for automatic startup.\n";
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

    // The Android loader creates a separate Mach IPC arena. Launch through
    // the running desktop so the worker inherits its launchd context.
    static synchronized void ensureRunning(BuildEngine engine) throws Exception {
        File directory=new File(engine.root,DIRECTORY.substring(1));
        if (!new File(directory,"worker").isFile()) return;
        if (workerReady(directory) && !new File(directory,"metal-27C47.key").isFile()) return;
        if (!MacDroidPanelControl.available()) BuildProvider.showGuestDesktop();
        long panelDeadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(120);
        while (!MacDroidPanelControl.available() && System.nanoTime()<panelDeadline) Thread.sleep(500);
        if (!MacDroidPanelControl.available())
            throw new IOException("The macOS desktop is unavailable. Start the guest and unlock its desktop.");
        MacDroidPanelControl.launchWorker(DIRECTORY+"start-worker.sh");
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(1200);
        while (System.nanoTime()<deadline) {
            if (workerReady(directory) && !new File(directory,"metal-27C47.key").isFile()) return;
            Thread.sleep(500);
        }
        throw new IOException("The macOS desktop could not start the worker. Check Terminal in the guest.");
    }

    private static boolean workerReady(File directory) throws IOException {
        File tokenFile=new File(directory,"token"), endpoint=new File(directory,"endpoint");
        if (!tokenFile.isFile() || !endpoint.isFile() || tokenFile.length()>128 || endpoint.length()>5) return false;
        String token=new String(Files.readAllBytes(tokenFile.toPath()),StandardCharsets.US_ASCII).trim();
        if (!token.matches("[A-Za-z0-9_-]{43}")) return false;
        int port;
        try { port=Integer.parseInt(new String(Files.readAllBytes(endpoint.toPath()),StandardCharsets.US_ASCII).trim()); }
        catch (NumberFormatException invalid) { return false; }
        if (port<1024 || port>65535) return false;
        HttpURLConnection status=connect("/v1/status",token,port);
        try {
            status.setConnectTimeout(1500); status.setReadTimeout(1500);
            if (status.getResponseCode()!=200) return false;
            ByteArrayOutputStream body=new ByteArrayOutputStream();
            try (InputStream input=status.getInputStream()) {
                byte[] buffer=new byte[512]; int count;
                while (body.size()<4096 && (count=input.read(buffer))!=-1) body.write(buffer,0,count);
            }
            String value=body.toString("UTF-8");
            if (!value.contains("\"protocol\":1")) return false;
            return value.contains("\"bootstrap_available\":true");
        } catch (IOException unavailable) { return false; }
        finally { status.disconnect(); }
    }

    static int invoke(BuildEngine engine,BuildEngine.Task task,List<String> args,
                      OutputStream out,ByteArrayOutputStream capture) throws Exception {
        ensureRunning(engine);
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
