// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.InetAddress;
import java.net.Inet4Address;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

final class BuildEngine {
    static final String DEVELOPER = "/Applications/Xcode.app/Contents/Developer";
    static final String TOOL = DEVELOPER + "/usr/bin/xcodebuild";
    static final String PROJECTS = "/Users/darwin/MacDroid/";
    final File files, root, loader, inbox;
    final File bundledXcodesArchive;
    final boolean demo;
    private final Map<String,Task> tasks = new ConcurrentHashMap<>();
    private final Map<String,TerminalSession> terminals = new ConcurrentHashMap<>();
    private final Semaphore slot = new Semaphore(1, true);
    private volatile String installTerminalId="";
    static final String XCODE_27_3_URL =
            "https://download.developer.apple.com/Developer_Tools/Xcode_27.3/Xcode_27.3.xip";
    volatile long xipDownloaded, xipLength;
    private final Semaphore xipDownloadSlot = new Semaphore(1);
    private static final String XCODE_HELPER_URL = "https://github.com/XcodesOrg/xcodes/releases/download/2.2.1/xcodes.zip";
    private static final String XCODE_HELPER_ARCHIVE_SHA256 = "b7e60a095dcba4235a4634e6c996dbb7bbb65e3b580c79c3ed7eb5cf02e57ce3";
    private static final String XCODE_HELPER_BINARY_SHA256 = "a102fd8aa54dae6d92715f1c23746e11c95734aa15ce5a962181961bdfc76737";
    private static final String MACDROID_XCODE_HELPER_ARCHIVE_SHA256 = "db62e2371e77b81f8628afa48e1540b4b44594a0b0d2198ff7f643c4b0d53a0c";
    private static final String MACDROID_XCODE_HELPER_BINARY_SHA256 = "03787acf4beee64de81718c91629ab4dd4d8e232aabbf8fe6eddbb36709a68a9";
    private static final String XCODE_HELPER_GUEST_PATH = "/private/var/tmp/macdroid/xcodes";

    private static final class TerminalSession {
        final String id;
        final Process process;
        final OutputStream input;
        final StringBuilder output=new StringBuilder();
        long baseOffset, totalOffset;
        TerminalSession(String id,Process process) { this.id=id; this.process=process; input=process.getOutputStream(); }
        synchronized void append(byte[] bytes,int count) {
            String text=new String(bytes,0,count,StandardCharsets.UTF_8);
            output.append(text); totalOffset+=text.length();
            if (output.length()>262144) { int remove=output.length()-196608; output.delete(0,remove); baseOffset+=remove; }
        }
        synchronized String read(long offset) {
            int at=(int)Math.max(0,Math.min(output.length(),offset-baseOffset));
            return output.substring(at);
        }
    }

    BuildEngine(File files, File loader, boolean demo) {
        this(files,loader,demo,null);
    }

    BuildEngine(File files, File loader, boolean demo, File bundledXcodesArchive) {
        this.demo = demo;
        if (demo) files = new File(files,"simulation");
        this.files = files;
        this.loader = loader;
        this.bundledXcodesArchive=bundledXcodesArchive;
        root = new File(files, "mac/root");
        inbox = new File(files, "inbox");
    }

    String toolPath() {
        File selected=new File(root,"var/db/xcode_select_link");
        if (Files.isSymbolicLink(selected.toPath())) try {
            String target=Files.readSymbolicLink(selected.toPath()).toString();
            if (target.startsWith("/") && target.endsWith("/Contents/Developer")) {
                File candidate=new File(root,target.substring(1)+"/usr/bin/xcodebuild");
                if (candidate.isFile()) return target+"/usr/bin/xcodebuild";
            }
        } catch (IOException ignored) { }
        return TOOL;
    }
    File xcodebuildFile() { return new File(root,toolPath()); }

    File job(String id) throws IOException {
        if (!id.matches("[0-9a-f]{32}")) throw new IOException("Invalid job ID");
        return new File(inbox, id);
    }

    static void remove(File item) throws IOException {
        if (Files.isDirectory(item.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            File[] children = item.listFiles();
            if (children == null) throw new IOException("Cannot read directory");
            for (File child : children) remove(child);
        }
        Files.deleteIfExists(item.toPath());
    }

    static String digest(File file) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new FileInputStream(file)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = input.read(buf)) != -1) sha.update(buf,0,n);
        }
        StringBuilder text = new StringBuilder();
        for (byte b : sha.digest()) text.append(String.format(Locale.ROOT,"%02x",b & 255));
        return text.toString();
    }

    static File safe(File dir, String path) throws IOException {
        File file = new File(dir, path);
        if (path.startsWith("/") || path.contains("\\") || path.contains("\n") ||
                Arrays.asList(path.split("/")).contains("..") ||
                !file.getCanonicalPath().startsWith(dir.getCanonicalPath() + "/"))
            throw new IOException("Unsafe path");
        return file;
    }

    synchronized void commit(String id, String project, String checksum) throws Exception {
        File dir = job(id);
        File zip = new File(inbox, id+".zip");
        if (dir.exists()) throw new IOException("Job already exists");
        if (!digest(zip).equals(checksum)) {
            Files.deleteIfExists(zip.toPath());
            throw new IOException("Upload verification failed");
        }
        if (!(project.endsWith(".xcodeproj") || project.endsWith(".xcworkspace")))
            throw new IOException("An Xcode project or workspace is required");
        File stage = Files.createTempDirectory(inbox.toPath(),"incoming-").toFile();
        try {
            File source = new File(stage,"src");
            Files.createDirectory(source.toPath());
            long remaining = Math.min(4L<<30, files.getUsableSpace() - (512L<<20));
            int entries = 0;
            byte[] buf = new byte[65536];
            try (ZipInputStream input = new ZipInputStream(new FileInputStream(zip))) {
                ZipEntry entry;
                while ((entry=input.getNextEntry()) != null) {
                    if (++entries > 100000) throw new IOException("Too many files");
                    File file = safe(source,entry.getName());
                    if (entry.isDirectory()) {
                        Files.createDirectories(file.toPath());
                        continue;
                    }
                    Files.createDirectories(file.getParentFile().toPath());
                    try (OutputStream out = Files.newOutputStream(file.toPath(), StandardOpenOption.CREATE_NEW)) {
                        int n;
                        while ((n=input.read(buf)) != -1) {
                            remaining -= n;
                            if (remaining < 0) throw new IOException("Storage limit reached");
                            out.write(buf,0,n);
                        }
                    }
                    if (entry.getName().endsWith(".sh"))
                        file.setExecutable(true,true);
                }
            }
            if (!safe(source,project).isDirectory()) throw new IOException("Project missing from upload");
            Files.write(new File(stage,"project").toPath(),project.getBytes(StandardCharsets.UTF_8));
            Files.move(stage.toPath(),dir.toPath(),StandardCopyOption.ATOMIC_MOVE);
        } finally {
            remove(stage);
            Files.deleteIfExists(zip.toPath());
        }
    }

    static final class Task {
        volatile boolean cancelled;
        volatile boolean xcodeSuccess;
        volatile Process process;
        volatile HttpURLConnection connection;
        String state() { return cancelled ? "stopping" : process == null ? "queued" : "running"; }
        void cancel() {
            cancelled = true;
            Process p = process;
            if (p != null) p.destroyForcibly();
            HttpURLConnection c=connection;
            if (c!=null) c.disconnect();
        }
    }

    // Guest diagnostics can be split across process output reads.
    static final class XcodeOutput {
        private String overlap = "";
        boolean aborted, succeeded, fsEventsFailed, metalMissing, metalCatalogFailed;
        void accept(byte[] bytes, int length) {
            String chunk = overlap + new String(bytes, 0, length, StandardCharsets.ISO_8859_1);
            aborted |= chunk.contains("ikernel: abort_with_payload") ||
                    chunk.contains("assertion failure: \"error\" ->");
            succeeded |= chunk.contains("** BUILD SUCCEEDED **") || chunk.contains("** ARCHIVE SUCCEEDED **");
            fsEventsFailed |= chunk.contains("Failed to start fs event stream");
            metalMissing |= chunk.contains("missing Metal Toolchain") || chunk.contains("No downloaded assets found: Failed querying assets for assetType (com.apple.MobileAsset.MetalToolchain)");
            metalCatalogFailed |= chunk.contains("Failed fetching catalog for assetType (com.apple.MobileAsset.MetalToolchain)");
            overlap = chunk.substring(Math.max(0, chunk.length() - 160));
        }
    }

    String state(String id) {
        Task t = tasks.get(id);
        return t == null ? "idle" : t.state();
    }

    boolean cancel(String id) {
        Task t = tasks.get(id);
        if (t == null) return false;
        t.cancel();
        return true;
    }

    int cancelAll() {
        int count=tasks.size();
        for (Task task:tasks.values()) task.cancel();
        return count;
    }

    int activeTasks() { return tasks.size(); }

    int listJobs(OutputStream out) throws Exception {
        File[] entries=inbox.listFiles(File::isDirectory);
        int count=0;
        if (entries!=null) for (File entry:entries) {
            String id=entry.getName();
            if (!id.matches("[0-9a-f]{32}")) continue;
            File project=new File(entry,"project"), latestFile=new File(entry,"latest");
            String projectName=project.isFile()
                    ? new String(Files.readAllBytes(project.toPath()),StandardCharsets.UTF_8).trim() : "unknown";
            String latest=latestFile.isFile()
                    ? new String(Files.readAllBytes(latestFile.toPath()),StandardCharsets.UTF_8).trim() : "none";
            out.write(("job="+id+" state="+state(id)+" project="+projectName+" latest="+latest+"\n")
                    .getBytes(StandardCharsets.UTF_8));
            count++;
        }
        out.write(("jobs="+count+" active="+tasks.size()+"\n").getBytes(StandardCharsets.UTF_8));
        return 0;
    }

    void clean(String id) throws Exception {
        File dir=job(id);
        synchronized (tasks) {
            if (tasks.containsKey(id)) throw new IOException("Cancel or wait for the job before cleaning it");
            if (!dir.isDirectory()) throw new IOException("Missing job");
            File workspace=safe(root,PROJECTS.substring(1)+id);
            remove(dir);
            if (Files.exists(workspace.toPath(),LinkOption.NOFOLLOW_LINKS)) remove(workspace);
            Files.deleteIfExists(new File(inbox,id+".zip").toPath());
        }
    }

    synchronized int cleanAll() throws Exception {
        synchronized (tasks) {
            if (!tasks.isEmpty()) throw new IOException("Cancel or wait for active jobs before cleaning all job data");
            File[] entries=inbox.listFiles(File::isDirectory);
            int cleaned=0;
            if (entries!=null) for (File entry:entries) {
                if (!entry.getName().matches("[0-9a-f]{32}")) continue;
                clean(entry.getName());
                cleaned++;
            }
            return cleaned;
        }
    }

    private int invoke(Task task, File scratch, List<String> args, OutputStream out,
                       ByteArrayOutputStream capture) throws Exception {
        if (demo) return DemoTools.invoke(task,root,args,out,capture);
        int guestResult=GuestBuildWorker.invoke(this,task,args,out,capture);
        if (guestResult!=-1) return guestResult;
        List<String> cmd = new ArrayList<>(Arrays.asList(loader.getAbsolutePath(),
                "--root",root.getAbsolutePath(),"--scratch",scratch.getAbsolutePath(),"--panel-port","0"));
        cmd.addAll(args);
        if (task.cancelled) return 130;
        Process p = new ProcessBuilder(cmd).directory(root.getParentFile()).redirectErrorStream(true).start();
        task.process = p;
        XcodeOutput diagnostics = new XcodeOutput();
        try {
            p.getOutputStream().close();
            if (task.cancelled) p.destroyForcibly();
            try (InputStream input = p.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n=input.read(buf)) != -1) {
                    // The guest loader can return zero after an Xcode process
                    // aborts. Inspect its diagnostic across read boundaries.
                    diagnostics.accept(buf,n);
                    if (diagnostics.succeeded) task.xcodeSuccess=true;
                    if (capture != null && capture.size() < 65536) capture.write(buf,0,n);
                    out.write(buf,0,n);
                    out.flush();
                }
            }
            int result = p.waitFor();
            if (diagnostics.fsEventsFailed)
                out.write("\nMacDroid: Xcode could not start its filesystem event stream in this worker.\n".getBytes(StandardCharsets.UTF_8));
            if (diagnostics.aborted)
                out.write("\nMacDroid: Xcode aborted in the guest worker. Check launchd and signing service availability with macdroid-service-check. The filesystem event warning alone does not establish the cause.\n".getBytes(StandardCharsets.UTF_8));
            if (diagnostics.metalMissing || diagnostics.metalCatalogFailed)
                out.write("\nMacDroid: The matching Metal Toolchain is unavailable. Check Xcode component downloads and free storage.\n".getBytes(StandardCharsets.UTF_8));
            return task.cancelled ? 130 : diagnostics.aborted && result==0 ? 134 : result;
        } finally {
            if (p.isAlive()) p.destroyForcibly();
            task.process = null;
        }
    }

    int serverProfile(OutputStream out) throws Exception {
        File launchd = new File(root,"sbin/launchd");
        File xcodebuild = xcodebuildFile();
        File pruneStamp = new File(root,"System/Library/xpc/.launchd.pruned");
        String pruneVersion = pruneStamp.isFile()
                ? new String(Files.readAllBytes(pruneStamp.toPath()),StandardCharsets.UTF_8).trim() : "missing";
        List<String> simulatorData = new ArrayList<>();
        for (String relative : Arrays.asList(
                "Library/Developer/CoreSimulator/Profiles/Runtimes",
                "Library/Developer/CoreSimulator/Volumes")) {
            if (new File(root,relative).isDirectory()) simulatorData.add(relative);
        }
        String report = "simulation="+demo+"\n"+
                "profile=fwprep-trimmed + panel-off + no-simulator-target\n"+
                "macOSGuestPresent="+launchd.isFile()+"\n"+
                "xcodebuildPresent="+xcodebuild.isFile()+"\n"+
                "macOSPruningStamp="+pruneVersion+"\n"+
                "interactivePanel=false\n"+
                "loaderPanelPort=0\n"+
                "simulatorBuilds=false\n"+
                "simulatorRuntimeDataDirs="+(simulatorData.isEmpty() ? "none" : String.join(",",simulatorData))+"\n"+
                "activeBuildSlots=1\n"+
                "compilerJobs=2\n"+
                "freeBytes="+files.getUsableSpace()+"\n";
        boolean ready = demo || (launchd.isFile() && xcodebuild.isFile() && pruneVersion.startsWith("mac-"));
        // A prepared filesystem does not establish that Xcode can build.
        // Only successful real jobs publish a latest result pointer.
        boolean previousBuild = false;
        if (!demo) {
            File[] jobs = inbox.listFiles(File::isDirectory);
            if (jobs != null) for (File entry : jobs) {
                String id = entry.getName();
                if (!id.matches("[0-9a-f]{32}")) continue;
                File latest = new File(entry,"latest");
                if (!latest.isFile()) continue;
                String result = new String(Files.readAllBytes(latest.toPath()),StandardCharsets.UTF_8).trim();
                if (result.matches("results/[0-9a-fA-F-]{36}") &&
                        new File(root,PROJECTS+id+"/"+result).isDirectory()) {
                    previousBuild = true;
                    break;
                }
            }
        }
        report += "profileReady="+ready+"\n"+"xcodeVersionVerified=false\n"+
                "previousRealBuild="+(demo ? "simulation_only" : previousBuild ? "recorded" : "unverified")+"\n";
        out.write(report.getBytes(StandardCharsets.UTF_8));
        return ready ? 0 : 24;
    }

    int guestFseventsCheck(byte[] source, byte[] runner, OutputStream out) throws Exception {
        if (demo) throw new IOException("FSEvents checks are unavailable in simulation");
        if (!new File(root,"sbin/launchd").isFile() || !xcodebuildFile().isFile())
            throw new IOException("Install macOS and Xcode before running diagnostics");
        if (!slot.tryAcquire()) throw new IOException("The build worker is busy. Try again after the active job.");
        String key="fsevents-"+UUID.randomUUID();
        Task task=new Task();
        tasks.put(key,task);
        File scratch=null;
        try {
            String script=GuestDiagnostics.install(root,source,runner);
            out.write(("diagnosticHelper="+script+"\n").getBytes(StandardCharsets.UTF_8));
            scratch=Files.createTempDirectory(files.toPath(),"fsevents-check-").toFile();
            return invoke(task,scratch,Arrays.asList("/bin/sh",script),out,null);
        } finally {
            tasks.remove(key,task);
            try { if (scratch!=null) remove(scratch); }
            finally { slot.release(); }
        }
    }

    int guestNetworkCheck(OutputStream out) throws Exception {
        if (demo) throw new IOException("Guest network checks are unavailable in simulation");
        File curl=new File(root,"usr/bin/curl");
        if (!curl.isFile()) throw new IOException("macOS curl is missing");
        File scratch=Files.createTempDirectory(files.toPath(),"network-check-").toFile();
        try {
            Task task=new Task();
            List<String> args=Arrays.asList(curl.getAbsolutePath(),"-sS","-o","/dev/null","-w",
                    "http_code=%{http_code}\\nremote_ip=%{remote_ip}\\nssl_verify_result=%{ssl_verify_result}\\n",
                    "--connect-timeout","8","--max-time","12",
                    "https://itunes.apple.com/lookup?id=497799835&country=us");
            int rc=invoke(task,scratch,args,out,null);
            out.write(("guestHttpExit="+rc+"\n").getBytes(StandardCharsets.UTF_8));
            return rc;
        } finally { remove(scratch); }
    }

    private File stageXcodes() throws Exception {
        ensureAppleDownloadHosts();
        boolean useBundled=bundledXcodesArchive!=null && bundledXcodesArchive.isFile();
        String binaryHash=useBundled?MACDROID_XCODE_HELPER_BINARY_SHA256:XCODE_HELPER_BINARY_SHA256;
        if (useBundled && !digest(bundledXcodesArchive).equals(MACDROID_XCODE_HELPER_ARCHIVE_SHA256))
            throw new IOException("bundled MacDroid xcodes archive checksum mismatch");
        File staged = safe(root,"private/var/tmp/macdroid/xcodes");
        if (staged.isFile() && digest(staged).equals(binaryHash)) return staged;
        Files.createDirectories(staged.getParentFile().toPath());
        File archive = useBundled?bundledXcodesArchive:new File(files,"xcodes-2.2.1.zip");
        if (!useBundled && (!archive.isFile() || !digest(archive).equals(XCODE_HELPER_ARCHIVE_SHA256))) {
            Files.deleteIfExists(archive.toPath());
            HttpURLConnection connection=(HttpURLConnection)new URL(XCODE_HELPER_URL).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(60000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent","MacDroid-XcodeServer");
            try {
                connection.connect();
                if (connection.getResponseCode()!=200) throw new IOException("xcodes download returned HTTP "+connection.getResponseCode());
                long length=connection.getContentLengthLong();
                if (length>96L*1024*1024) throw new IOException("xcodes helper archive exceeds size limit");
                try (InputStream input=connection.getInputStream(); OutputStream output=new FileOutputStream(archive)) {
                    byte[] buffer=new byte[32768]; int n; long total=0;
                    while ((n=input.read(buffer))!=-1) {
                        total+=n;
                        if (total>96L*1024*1024) throw new IOException("xcodes helper archive exceeds size limit");
                        output.write(buffer,0,n);
                    }
                }
            } finally { connection.disconnect(); }
            if (!digest(archive).equals(XCODE_HELPER_ARCHIVE_SHA256)) {
                Files.deleteIfExists(archive.toPath());
                throw new IOException("xcodes archive checksum mismatch");
            }
        }
        File extracted=new File(files,"xcodes-2.2.1.bin.part");
        Files.deleteIfExists(extracted.toPath());
        int matches=0;
        try (ZipInputStream zip=new ZipInputStream(new FileInputStream(archive))) {
            ZipEntry entry;
            while ((entry=zip.getNextEntry())!=null) {
                String name=entry.getName();
                if (name.startsWith("/") || name.contains("\\") || Arrays.asList(name.split("/")).contains(".."))
                    throw new IOException("unsafe path in xcodes archive");
                if (!entry.isDirectory() && new File(name).getName().equals("xcodes")) {
                    if (++matches>1) throw new IOException("multiple xcodes executables in archive");
                    try (OutputStream target=new FileOutputStream(extracted)) {
                        byte[] buffer=new byte[32768]; int n;
                        while ((n=zip.read(buffer))!=-1) target.write(buffer,0,n);
                    }
                }
            }
        }
        if (matches!=1 || !digest(extracted).equals(binaryHash)) {
            Files.deleteIfExists(extracted.toPath());
            throw new IOException("xcodes executable checksum mismatch");
        }
        Files.copy(extracted.toPath(),staged.toPath(),StandardCopyOption.REPLACE_EXISTING);
        Files.deleteIfExists(extracted.toPath());
        if (!staged.setExecutable(true,false)) throw new IOException("could not mark xcodes executable");
        return staged;
    }

    private void ensureAppleDownloadHosts() throws Exception {
        final String marker="# MacDroid Apple Xcode download host";
        File hosts=safe(root,"etc/hosts");
        if (!hosts.isFile()) throw new IOException("macOS guest hosts file is missing");
        LinkedHashMap<String,LinkedHashSet<String>> entries=new LinkedHashMap<>();
        for (String name:Arrays.asList("appstoreconnect.apple.com","idmsa.apple.com",
                "appleid.apple.com","appleid.cdn-apple.com","account.apple.com",
                "gsa.apple.com","www.apple.com","itunesconnect.apple.com",
                "download.developer.apple.com","developer.apple.com")) {
            LinkedHashSet<String> addresses=new LinkedHashSet<>();
            try {
                for (InetAddress address:InetAddress.getAllByName(name))
                    if (address instanceof Inet4Address && !address.isLoopbackAddress() && !address.isAnyLocalAddress())
                        addresses.add(address.getHostAddress());
            } catch (java.net.UnknownHostException unavailable) {
                // Other Apple endpoints may still work. Leave this name to the guest resolver.
            }
            if (!addresses.isEmpty()) entries.put(name,addresses);
        }
        List<String> lines=new ArrayList<>();
        for (String line:Files.readAllLines(hosts.toPath(),StandardCharsets.UTF_8))
            if (!line.contains(marker)) lines.add(line);
        lines.add("");
        for (Map.Entry<String,LinkedHashSet<String>> entry:entries.entrySet())
            for (String address:entry.getValue()) lines.add(address+" "+entry.getKey()+" "+marker);
        File temporary=new File(hosts.getParentFile(),"hosts.macdroid.part");
        Files.write(temporary.toPath(),(String.join("\n",lines)+"\n").getBytes(StandardCharsets.UTF_8));
        temporary.setReadable(true,false);
        try { Files.move(temporary.toPath(),hosts.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary.toPath(),hosts.toPath(),StandardCopyOption.REPLACE_EXISTING);
        }
    }

    int xcodeTools(OutputStream out) throws Exception {
        if (demo) throw new IOException("Xcode tools are unavailable in simulation");
        File helper=stageXcodes();
        out.write(("xcodes=2.2.1\npath="+XCODE_HELPER_GUEST_PATH+"\nsha256="+digest(helper)+"\n").getBytes(StandardCharsets.UTF_8));
        out.flush(); return 0;
    }

    String terminalStart(String command) throws Exception {
        if (demo || !new File(root,"sbin/launchd").isFile()) throw new IOException("macOS guest is unavailable");
        File scratch=Files.createTempDirectory(files.toPath(),"terminal-").toFile();
        List<String> cmd=new ArrayList<>(Arrays.asList(loader.getAbsolutePath(),"--root",root.getAbsolutePath(),
                "--scratch",scratch.getAbsolutePath(),"--panel-port","0","/usr/bin/script","-q","/dev/null","/bin/sh","-i"));
        // Pass generated commands as arguments. Sending a long command through
        // the PTY can hit its canonical input limit and leave the shell waiting.
        if (command!=null && !command.isEmpty()) {
            cmd.remove(cmd.size()-1);
            cmd.add("-c");
            cmd.add(command);
        }
        Process process=new ProcessBuilder(cmd).directory(root.getParentFile()).redirectErrorStream(true).start();
        String id=UUID.randomUUID().toString().replace("-","");
        TerminalSession session=new TerminalSession(id,process);
        terminals.put(id,session);
        Thread reader=new Thread(() -> {
            try (InputStream stream=process.getInputStream()) {
                byte[] bytes=new byte[4096]; int count;
                while ((count=stream.read(bytes))!=-1) session.append(bytes,count);
            } catch (IOException ignored) { }
            finally { try { remove(scratch); } catch (IOException ignored) { } }
        },"MacDroid guest terminal "+id.substring(0,8));
        reader.setDaemon(true); reader.start();
        return id;
    }

    int terminalWrite(String id,String text,OutputStream out) throws Exception {
        TerminalSession session=terminal(id);
        if (text==null || text.length()>8192) throw new IOException("Terminal input limit is 8192 characters");
        session.input.write(text.getBytes(StandardCharsets.UTF_8)); session.input.flush();
        out.write(("terminal="+id+" inputAccepted=true\n").getBytes(StandardCharsets.UTF_8)); return 0;
    }

    int terminalRead(String id,long offset,OutputStream out) throws Exception {
        TerminalSession session=terminal(id);
        String text;
        long next;
        synchronized (session) { text=session.read(offset); next=session.totalOffset; }
        out.write(("terminal="+id+" offset="+next+" running="+session.process.isAlive()+"\n").getBytes(StandardCharsets.UTF_8));
        out.write(text.getBytes(StandardCharsets.UTF_8)); out.flush(); return 0;
    }

    int awaitTerminal(String id) throws Exception {
        return terminal(id).process.waitFor();
    }

    int terminalStop(String id,OutputStream out) throws Exception {
        TerminalSession session=terminals.remove(id);
        if (session==null) throw new IOException("Unknown terminal session");
        if (id.equals(installTerminalId)) installTerminalId="";
        session.process.destroy();
        if (session.process.isAlive()) session.process.destroyForcibly();
        out.write(("terminal="+id+" stopped\n").getBytes(StandardCharsets.UTF_8)); return 0;
    }

    private TerminalSession terminal(String id) throws IOException {
        if (id==null || !id.matches("[a-f0-9]{32}")) throw new IOException("Invalid terminal session ID");
        TerminalSession session=terminals.get(id);
        if (session==null) throw new IOException("Unknown terminal session");
        return session;
    }

    File xipFile(String id) throws IOException {
        if (demo || id==null || !id.matches("[a-f0-9]{32}")) throw new IOException("Invalid XIP import ID");
        return safe(root,"private/var/tmp/macdroid/imports/"+id+".xip");
    }

    String fetchXip(String id,String source) throws Exception {
        if (!xipDownloadSlot.tryAcquire()) throw new IOException("An Xcode download is already running");
        try {
            xipDownloaded=0;
            xipLength=-1;
            return fetchXipExclusive(id,source);
        } finally { xipDownloadSlot.release(); }
    }

    private String fetchXipExclusive(String id,String source) throws Exception {
        File destination=xipFile(id);
        java.net.URL url=new java.net.URL(source);
        Files.createDirectories(destination.getParentFile().toPath());
        if (!destination.createNewFile()) throw new IOException("XIP import already exists");
        boolean complete=false;
        try {
            for (int redirects=0; redirects<8; redirects++) {
                String host=url.getHost().toLowerCase(Locale.ROOT);
                if (!url.getProtocol().equals("https") || url.getUserInfo()!=null ||
                    (url.getPort()!=-1 && url.getPort()!=443) ||
                    !(host.endsWith(".apple.com") || host.endsWith(".cdn-apple.com")))
                    throw new IOException("Only Apple HTTPS download links are supported");
                HttpURLConnection connection=(HttpURLConnection)url.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(120000);
                try {
                    int status=connection.getResponseCode();
                    if (status>=300 && status<400) {
                        String location=connection.getHeaderField("Location");
                        if (location==null) throw new IOException("Apple redirect missing location");
                        url=new java.net.URL(url,location);
                        continue;
                    }
                    if (status!=200) throw new IOException("Apple download returned HTTP "+status);
                    xipLength=connection.getContentLengthLong();
                    long total=0;
                    try (PushbackInputStream input=new PushbackInputStream(connection.getInputStream(),4);
                         OutputStream output=new FileOutputStream(destination)) {
                        byte[] magic=new byte[4];
                        int header=0;
                        while (header<4) {
                            int n=input.read(magic,header,4-header);
                            if (n<0) throw new IOException("Apple returned an incomplete download.");
                            header+=n;
                        }
                        if (magic[0]!='x' || magic[1]!='a' || magic[2]!='r' || magic[3]!='!')
                            throw new IOException("Apple requires sign-in for this download. Import an official XIP instead.");
                        input.unread(magic);
                        byte[] buffer=new byte[65536]; int n;
                        while ((n=input.read(buffer))!=-1) {
                            total+=n;
                            if (total>64L*1024*1024*1024) throw new IOException("XIP exceeds size limit");
                            output.write(buffer,0,n);
                            xipDownloaded=total;
                        }
                    }
                    try (InputStream check=new FileInputStream(destination)) {
                        if (check.read()!='x' || check.read()!='a' || check.read()!='r' || check.read()!='!')
                            throw new IOException("Apple returned a sign-in page instead of an XIP");
                    }
                    complete=true;
                    return digest(destination);
                } finally { connection.disconnect(); }
            }
            throw new IOException("Too many Apple download redirects");
        } finally { if (!complete) destination.delete(); }
    }

    static String xcodeFirstLaunchCommand() {
        return "setup_xcode() { "+
                "/usr/bin/xcode-select --switch /Applications/Xcode.app/Contents/Developer || return 1; "+
                "/usr/bin/xcodebuild -license accept || return 1; "+
                "if /usr/bin/xcodebuild -runFirstLaunch; then "+
                "/usr/bin/xcodebuild -showsdks; return $?; fi; "+
                "pkg=/Applications/Xcode.app/Contents/Resources/Packages/XcodeSystemResources.pkg; "+
                "dest=/Library/Developer/PrivateFrameworks; "+
                "test -f \"$pkg\" || return 1; "+
                "echo 'Preparing bundled Xcode frameworks in the guest…'; "+
                "(work=$(/usr/bin/mktemp -d) || exit 1; "+
                "trap '/bin/chmod -R u+w \"$work\" 2>/dev/null; /bin/rm -rf \"$work\"' EXIT; "+
                "/usr/sbin/pkgutil --expand-full \"$pkg\" \"$work/expanded\" || exit 1; "+
                "src=\"$work/expanded/Payload/Library/Developer/PrivateFrameworks\"; "+
                "test -d \"$src/CoreSimulator.framework\" && /bin/mkdir -p \"$dest\" || exit 1; "+
                "for framework in \"$src/\"*.framework; do "+
                "test -d \"$framework\" || continue; name=${framework##*/}; "+
                "if [ ! -e \"$dest/$name\" ] && [ ! -L \"$dest/$name\" ]; then "+
                "/bin/mv \"$framework\" \"$dest/$name\" || exit 1; fi; done) || return 1; "+
                "test -x \"$dest/CoreSimulator.framework/Versions/A/CoreSimulator\" || return 1; "+
                "/usr/bin/xcodebuild -showsdks || return 1; "+
                "echo 'Xcode SDKs detected. Run a project build to verify the guest toolchain.'; }; setup_xcode";
    }

    synchronized String completeXcodeSetup() throws Exception {
        if (demo || !xcodebuildFile().isFile()) throw new IOException("Xcode.app missing");
        TerminalSession active=terminals.get(installTerminalId);
        if (active!=null && active.process.isAlive()) return installTerminalId;
        installTerminalId=terminalStart(xcodeFirstLaunchCommand());
        return installTerminalId;
    }

    synchronized String installXip(String id,String expected) throws Exception {
        if (expected==null || !expected.matches("[a-f0-9]{64}")) throw new IOException("SHA-256 required");
        File archive=xipFile(id);
        if (!archive.isFile() || archive.length()<1 || archive.length()>64L*1024*1024*1024)
            throw new IOException("XIP archive missing or invalid");
        if (!digest(archive).equals(expected)) throw new IOException("XIP checksum mismatch");
        if (new File(root,"Applications/Xcode.app").exists())
            throw new IOException("Xcode.app already exists; preserve or move it before importing");
        TerminalSession active=terminals.get(installTerminalId);
        if (active!=null && active.process.isAlive()) throw new IOException("An Xcode installation is already active");
        installTerminalId=XipExpander.installArchive(this,archive,id);
        return installTerminalId;
    }

    synchronized String startXcodeInstall(String version) throws Exception {
        if (demo) throw new IOException("Xcode installation is unavailable in simulation");
        if (version==null || !version.matches("27(?:\\.[0-9]+){1,2}"))
            throw new IOException("Unsupported Xcode version from App Store lookup");
        TerminalSession active=terminals.get(installTerminalId);
        if (active!=null && active.process.isAlive()) return installTerminalId;
        stageXcodes();
        String downloadDir="/private/var/tmp/macdroid/downloads";
        String archive=downloadDir+"/Xcode_"+version+".xip";
        String url="https://download.developer.apple.com/Developer_Tools/Xcode_"+version+"/Xcode_"+version+".xip";
        String command="/bin/stty -echo; /bin/mkdir -p '"+downloadDir+"' || exit 1; "+
                "if [ \"$(/usr/bin/head -c 4 '"+archive+"' 2>/dev/null)\" != 'xar!' ]; then "+
                "echo 'Trying official Apple XIP download'; "+
                "code=$(/usr/bin/curl --proto '=https' --connect-timeout 12 --speed-limit 1024 --speed-time 90 --fail --progress-bar --output '"+archive+".part' --write-out '%{http_code}' '"+url+"'); "+
                "if [ \"$code\" = 200 ] && [ \"$(/usr/bin/head -c 4 '"+archive+".part' 2>/dev/null)\" = 'xar!' ]; then "+
                "/bin/mv -f '"+archive+".part' '"+archive+"'; else /bin/rm -f '"+archive+".part'; fi; fi; "+
                "if [ \"$(/usr/bin/head -c 4 '"+archive+"' 2>/dev/null)\" = 'xar!' ]; then "+
                "echo 'Expanding cached Apple XIP'; /bin/mkdir -p '"+downloadDir+"/expanded' && cd '"+downloadDir+"/expanded' && "+
                "/usr/bin/xip --expand '"+archive+"' && test -x Xcode.app/Contents/Developer/usr/bin/xcodebuild && "+
                "test ! -e /Applications/Xcode.app && /bin/mv Xcode.app /Applications/Xcode.app && "+
                "(" + xcodeFirstLaunchCommand() + "); exit $?; fi; "+
                "echo 'Direct Apple download requires authentication; trying Xcodes'; "+
                "key=$(/usr/bin/curl -fsSI --max-time 15 https://appstoreconnect.apple.com/logout | "+
                "/usr/bin/sed -n -E 's/^[Ll]ocation:.*[?&]widgetKey=([^&[:space:]]+).*/\\1/p' | /usr/bin/tr -d '\\r'); "+
                "if [ -z \"$key\" ]; then echo 'Could not retrieve Apple sign-in key.'; exit 1; fi; "+
                "cache_dir=\"${HOME:-/var/root}/Library/Caches/org.xcodes.XcodesLoginKit\"; "+
                "/bin/mkdir -p \"$cache_dir\" && /usr/bin/printf '%s' \"$key\" > \"$cache_dir/apple-service-key.txt\" || exit 1; "+
                "/bin/chmod 600 \"$cache_dir/apple-service-key.txt\"; "+
                "export MACDROID_WIDGET_KEY=\"$key\"; "+
                "if '"+XCODE_HELPER_GUEST_PATH+"' install '"+version+"' --directory /Applications --no-superuser --no-aria2; then "+
                "(" + xcodeFirstLaunchCommand() + "); exit $?; fi; "+
                "if [ -n \"$FASTLANE_SESSION\" ]; then "+
                "echo 'Trying configured Fastlane Apple session'; "+
                "if '"+XCODE_HELPER_GUEST_PATH+"' install '"+version+"' --directory /Applications --no-superuser --no-aria2 --use-fastlane-auth; then "+
                "(" + xcodeFirstLaunchCommand() + "); exit $?; fi; fi; "+
                "echo 'Apple authentication failed. Use macdroid xcode-import with an official local XIP to install without guest sign-in.'; exit 1";

        installTerminalId=terminalStart(command);
        return installTerminalId;
    }

    private static long logicalBytes(File dir) throws IOException {
        final long[] bytes={0};
        Files.walkFileTree(dir.toPath(),new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs) {
                if (attrs.isRegularFile()) bytes[0]+=attrs.size();
                return FileVisitResult.CONTINUE;
            }
        });
        return bytes[0];
    }

    int trimSimulatorData(boolean apply,OutputStream out) throws Exception {
        List<String> candidates=Arrays.asList(
                "Library/Developer/CoreSimulator/Profiles/Runtimes",
                "Library/Developer/CoreSimulator/Volumes");
        StringBuilder report=new StringBuilder("simulation=").append(demo).append('\n')
                .append("operation=").append(apply ? "trim-simulator-data" : "trim-plan").append('\n')
                .append("simulatorBuilds=false\n");
        long total=0;
        for (String relative:candidates) {
            File candidate=safe(root,relative);
            if (Files.isDirectory(candidate.toPath(),LinkOption.NOFOLLOW_LINKS)) {
                long bytes=logicalBytes(candidate);
                total+=bytes;
                report.append("candidate=").append(relative).append(" logicalBytes=").append(bytes).append('\n');
            }
        }
        report.append("candidateLogicalBytes=").append(total).append('\n');
        if (apply && total>0) {
            Files.createDirectories(files.toPath());
            File scratch=Files.createTempDirectory(files.toPath(),"trim-check-").toFile();
            try {
                ByteArrayOutputStream version=new ByteArrayOutputStream();
                Task task=new Task();
                int rc=invoke(task,scratch,Arrays.asList(toolPath(),"-version"),new ByteArrayOutputStream(),version);
                if (rc!=0 || !version.toString("UTF-8").matches("(?ms).*^(?:\\[SIMULATION\\] )?Xcode 27(?:[.]|$).*")) {
                    report.append("trimApplied=false\nreason=Xcode 27 version check failed\n");
                    out.write(report.toString().getBytes(StandardCharsets.UTF_8));
                    return 24;
                }
                for (String relative:candidates) {
                    File candidate=safe(root,relative);
                    if (Files.exists(candidate.toPath(),LinkOption.NOFOLLOW_LINKS)) remove(candidate);
                }
                report.append("trimApplied=true\nremoved=CoreSimulator runtime data and volumes\n")
                        .append("xcodebuildAndSDKsRetained=true\nmacOSSystemFilesRetained=true\n");
            } finally { remove(scratch); }
        } else {
            report.append("trimApplied=false\n");
            if (total==0) report.append("reason=no simulator runtime data found\n");
            else report.append("reason=plan only; run trim-simulators to remove candidates after review\n");
        }
        out.write(report.toString().getBytes(StandardCharsets.UTF_8));
        return 0;
    }

    int run(String action, String id, String sdk, String scheme, String configuration,
            String deployment, OutputStream client) throws Exception {
        if (action.equals("server-profile")) return serverProfile(client);
        if (action.equals("guest-network-check")) return guestNetworkCheck(client);
        if (action.equals("trim-plan")) return trimSimulatorData(false,client);
        if (action.equals("trim-simulators")) return trimSimulatorData(true,client);
        if (action.equals("jobs")) return listJobs(client);
        if (action.equals("cancel-all")) {
            int count=cancelAll();
            client.write(("cancelled="+count+"\n").getBytes(StandardCharsets.UTF_8));
            return 0;
        }
        if (action.equals("clean")) {
            clean(id);
            client.write(("cleaned="+id+"\n").getBytes(StandardCharsets.UTF_8));
            return 0;
        }
        if (action.equals("clean-all")) {
            int count=cleanAll();
            client.write(("cleanedJobs="+count+"\n").getBytes(StandardCharsets.UTF_8));
            return 0;
        }
        if (!Arrays.asList("probe","sdks","build","resolve","schemes","archive","export").contains(action))
            throw new IOException("Unknown action");
        boolean global = action.equals("probe") || action.equals("sdks");
        File dir = global ? null : job(id);
        if (dir != null && !dir.isDirectory()) throw new IOException("Missing job");
        if (!demo && !new File(root,"sbin/launchd").isFile()) throw new IOException("macOS guest missing");
        if (!demo && !xcodebuildFile().isFile()) throw new IOException("Xcode.app missing");
        Files.createDirectories(files.toPath());
        String key = global ? "probe" : id;
        Task task = new Task();
        synchronized (tasks) {
            if (dir != null && !dir.isDirectory()) throw new IOException("Missing job");
            if (tasks.putIfAbsent(key,task) != null) throw new IOException("Job already running");
        }
        boolean acquired = false;
        File scratch = null;
        try {
            while (!(acquired = slot.tryAcquire(1,TimeUnit.SECONDS))) {
                if (task.cancelled) return 130;
            }
            if (action.equals("archive") || action.equals("build"))
                Files.deleteIfExists(new File(dir,"latest").toPath());
            scratch = Files.createTempDirectory(files.toPath(),"worker-").toFile();
            try (OutputStream log = new FileOutputStream(new File(global ? files : dir,"log"))) {
                OutputStream stream = new OutputStream() {
                    public void write(int b) throws IOException { log.write(b); client.write(b); }
                    public void write(byte[] b,int off,int n) throws IOException {
                        log.write(b,off,n);
                        client.write(b,off,n);
                    }
                    public void flush() throws IOException { log.flush(); client.flush(); }
                };
                ByteArrayOutputStream version = new ByteArrayOutputStream();
                int rc = invoke(task,scratch,Arrays.asList(toolPath(),"-version"),stream,version);
                if (rc != 0) return rc;
                if (!demo && !version.toString("UTF-8").matches("(?ms).*^Xcode 27(?:[.]|$).*")) return 24;
                if (action.equals("probe")) return 0;
                if (action.equals("sdks")) return invoke(task,scratch,Arrays.asList(toolPath(),"-showsdks"),stream,null);
                String project = new String(Files.readAllBytes(new File(dir,"project").toPath()),StandardCharsets.UTF_8);
                String base = PROJECTS+id;
                File workspace = new File(root,base);
                Files.createDirectories(workspace.toPath());
                File source = new File(workspace,"src");
                if (!source.exists()) Files.move(new File(dir,"src").toPath(),source.toPath(),StandardCopyOption.ATOMIC_MOVE);
                if (!demo && GuestBuildWorker.active(this)) {
                    File owned=new File(dir,"guest-owned");
                    if (!owned.exists()) {
                        GuestBuildWorker.ownWorkspace(this,scratch,base,true);
                        Files.createFile(owned.toPath());
                    }
                }
                if (!safe(source,project).isDirectory()) throw new IOException("Missing project");
                String kind = project.endsWith(".xcworkspace") ? "-workspace" : "-project";
                List<String> args = new ArrayList<>(Arrays.asList(toolPath(),kind,base+"/src/"+project));
                if (action.equals("schemes")) {
                    Collections.addAll(args,"-list","-json");
                    return invoke(task,scratch,args,stream,null);
                }
                if (action.equals("export")) {
                    File options=new File(source,"ExportOptions.plist");
                    if (!options.isFile()) throw new IOException("Upload ExportOptions.plist with the project first");
                    byte[] optionBytes=Files.readAllBytes(options.toPath());
                    String optionText=new String(optionBytes,StandardCharsets.UTF_8);
                    if (optionText.startsWith("bplist") || optionText.toLowerCase(Locale.ROOT).contains("<string>upload</string>"))
                        throw new IOException("Only local archive exports are supported; Apple upload destinations are disabled");
                    String latest=new String(Files.readAllBytes(new File(dir,"latest").toPath()),StandardCharsets.UTF_8).trim();
                    if (!latest.matches("results/[0-9a-fA-F-]{36}")) throw new IOException("No valid archive result is available");
                    File previous= safe(workspace,latest);
                    File archive=new File(previous,"App.xcarchive");
                    if (!archive.isDirectory()) throw new IOException("Archive this job before exporting it");
                    args.clear();
                    args.add(toolPath());
                    Collections.addAll(args,"-exportArchive","-archivePath",base+"/"+latest+"/App.xcarchive",
                            "-exportPath",base+"/"+latest+"/Exported","-exportOptionsPlist",
                            base+"/src/ExportOptions.plist");
                    return invoke(task,scratch,args,stream,null);
                }
                boolean ios = sdk.equals("iphoneos");
                if ((!ios && !sdk.equals("macosx")) || scheme.trim().isEmpty() ||
                        scheme.startsWith("-") || configuration.startsWith("-"))
                    throw new IOException("Check SDK, scheme and configuration");
                Collections.addAll(args,"-scheme",scheme,"-configuration",configuration,"-sdk",sdk,
                    "-destination","generic/platform="+(ios ? "iOS" : "macOS"),"-derivedDataPath",
                    base+"/DerivedData","-jobs","2");
                if (!demo) GuestBuildWorker.selectMatchingMetal(this,args);
                if (!deployment.isEmpty()) {
                    if (!deployment.matches("[0-9]+([.][0-9]+){0,2}")) throw new IOException("Invalid deployment target");
                    args.add((ios ? "IPHONEOS_DEPLOYMENT_TARGET=" : "MACOSX_DEPLOYMENT_TARGET=")+deployment);
                }
                if (action.equals("resolve")) {
                    args.add("-resolvePackageDependencies");
                    return invoke(task,scratch,args,stream,null);
                }
                String result = "results/"+UUID.randomUUID();
                Files.createDirectories(new File(workspace,result).toPath());
                if (!demo && GuestBuildWorker.active(this))
                    GuestBuildWorker.ownWorkspace(this,scratch,base+"/"+result,false);
                String output = base+"/"+result;
                Collections.addAll(args,"-resultBundlePath",output+"/Build.xcresult");
                if (action.equals("archive")) Collections.addAll(args,"-archivePath",output+"/App.xcarchive","archive");
                else Collections.addAll(args,"SYMROOT="+output+"/Products","CODE_SIGNING_ALLOWED=NO","build");
                task.xcodeSuccess=false;
                rc = invoke(task,scratch,args,stream,null);
                if (!demo && rc == 0 && !task.xcodeSuccess) {
                    stream.write("\nXcode exited without a build or archive success marker. No result was published.\n".getBytes(StandardCharsets.UTF_8));
                    rc = 1;
                }
                if (rc == 0) Files.write(new File(dir,"latest").toPath(),result.getBytes(StandardCharsets.UTF_8));
                return rc;
            }
        } finally {
            if (acquired) slot.release();
            tasks.remove(key,task);
            if (scratch != null) remove(scratch);
        }
    }
}
