// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

final class BuildEngine {
    static final String DEVELOPER = "/Applications/Xcode.app/Contents/Developer";
    static final String TOOL = DEVELOPER + "/usr/bin/xcodebuild";
    static final String PROJECTS = "/Users/darwin/MacDroid/";
    final File files, root, loader, inbox;
    final boolean demo;
    private final Map<String,Task> tasks = new ConcurrentHashMap<>();
    private final Semaphore slot = new Semaphore(1, true);

    BuildEngine(File files, File loader, boolean demo) {
        this.demo = demo;
        if (demo) files = new File(files,"simulation");
        this.files = files;
        this.loader = loader;
        root = new File(files, "mac/root");
        inbox = new File(files, "inbox");
    }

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
        volatile Process process;
        String state() { return cancelled ? "stopping" : process == null ? "queued" : "running"; }
        void cancel() {
            cancelled = true;
            Process p = process;
            if (p != null) p.destroyForcibly();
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
        List<String> cmd = new ArrayList<>(Arrays.asList(loader.getAbsolutePath(),
                "--root",root.getAbsolutePath(),"--scratch",scratch.getAbsolutePath(),"--panel-port","0"));
        cmd.addAll(args);
        if (task.cancelled) return 130;
        Process p = new ProcessBuilder(cmd).directory(root.getParentFile()).redirectErrorStream(true).start();
        task.process = p;
        try {
            p.getOutputStream().close();
            if (task.cancelled) p.destroyForcibly();
            try (InputStream input = p.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n=input.read(buf)) != -1) {
                    if (capture != null && capture.size() < 65536) capture.write(buf,0,n);
                    out.write(buf,0,n);
                    out.flush();
                }
            }
            int result = p.waitFor();
            return task.cancelled ? 130 : result;
        } finally {
            if (p.isAlive()) p.destroyForcibly();
            task.process = null;
        }
    }

    int serverProfile(OutputStream out) throws Exception {
        File launchd = new File(root,"sbin/launchd");
        File xcodebuild = new File(root,TOOL);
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
        report += "profileReady="+ready+"\n"+"xcodeVersionVerified=false\n";
        out.write(report.getBytes(StandardCharsets.UTF_8));
        return ready ? 0 : 24;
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
                int rc=invoke(task,scratch,Arrays.asList(TOOL,"-version"),new ByteArrayOutputStream(),version);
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
        if (!demo && !new File(root,TOOL).isFile()) throw new IOException("Xcode.app missing");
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
                int rc = invoke(task,scratch,Arrays.asList(TOOL,"-version"),stream,version);
                if (rc != 0) return rc;
                if (!demo && !version.toString("UTF-8").matches("(?ms).*^Xcode 27(?:[.]|$).*")) return 24;
                if (action.equals("probe")) return 0;
                if (action.equals("sdks")) return invoke(task,scratch,Arrays.asList(TOOL,"-showsdks"),stream,null);
                String project = new String(Files.readAllBytes(new File(dir,"project").toPath()),StandardCharsets.UTF_8);
                String base = PROJECTS+id;
                File workspace = new File(root,base);
                Files.createDirectories(workspace.toPath());
                File source = new File(workspace,"src");
                if (!source.exists()) Files.move(new File(dir,"src").toPath(),source.toPath(),StandardCopyOption.ATOMIC_MOVE);
                if (!safe(source,project).isDirectory()) throw new IOException("Missing project");
                String kind = project.endsWith(".xcworkspace") ? "-workspace" : "-project";
                List<String> args = new ArrayList<>(Arrays.asList(TOOL,kind,base+"/src/"+project));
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
                    args.add(TOOL);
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
                String output = base+"/"+result;
                Collections.addAll(args,"-resultBundlePath",output+"/Build.xcresult");
                if (action.equals("archive")) Collections.addAll(args,"-archivePath",output+"/App.xcarchive","archive");
                else Collections.addAll(args,"SYMROOT="+output+"/Products","CODE_SIGNING_ALLOWED=NO","build");
                rc = invoke(task,scratch,args,stream,null);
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
