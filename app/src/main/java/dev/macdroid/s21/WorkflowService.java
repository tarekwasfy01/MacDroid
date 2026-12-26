// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Runs saved Xcode workflows in the guest and keeps bounded logs on Android. */
public final class WorkflowService extends Service {
    private static volatile java.lang.Process process;
    private static volatile String activeId="", state="idle";
    private static volatile boolean cancelled;
    private static final Object lock=new Object();
    private File directory(Context c) { return new File(c.getFilesDir(),"workflows"); }
    static File folder(Context c) { return new File(c.getFilesDir(),"workflows"); }
    static String id(String id) throws IOException {
        if (id==null || !id.matches("[a-zA-Z0-9_-]{1,64}")) throw new IOException("Invalid workflow ID");
        return id;
    }
    static String quote(String s) { return "'" + s.replace("'","'\\''") + "'"; }
    static String path(String s) throws IOException {
        if (!s.startsWith("/") || Arrays.asList(s.split("/")).contains("..") || s.indexOf('\0')>=0)
            throw new IOException("Use absolute guest paths without ..");
        return s;
    }
    static String repository(JSONObject w) throws IOException {
        String repo=w.optString("githubRepo");
        if (!repo.isEmpty() && !repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))
            throw new IOException("GitHub repository must be owner/repository");
        String branch=w.optString("branch","main");
        if (!branch.matches("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*")) throw new IOException("Invalid GitHub branch");
        if (w.optBoolean("watchGitHub",false) && repo.isEmpty()) throw new IOException("GitHub repository is required for polling");
        return repo;
    }
    static JSONObject validate(JSONObject w) throws Exception {
        if (w.optInt("version",0)!=1) throw new IOException("Workflow version must be 1");
        id(w.getString("id"));
        String sdk=w.optString("sdk","iphoneos"), action=w.optString("action","build");
        if (!sdk.equals("iphoneos") && !sdk.equals("macosx")) throw new IOException("Invalid SDK");
        if (!action.equals("build") && !action.equals("archive")) throw new IOException("Invalid action");
        for (String key:new String[]{"scheme","configuration"}) {
            String s=w.optString(key,key.equals("configuration")?"Release":"");
            if (s.trim().isEmpty() || s.startsWith("-") || s.indexOf('\0')>=0) throw new IOException("Invalid "+key);
        }
        String project=path(w.getString("project"));
        if (!project.endsWith(".xcworkspace") && !project.endsWith(".xcodeproj")) throw new IOException("Select an Xcode project or workspace");
        String mount=w.optString("mount");
        String repo=repository(w);
        if (!repo.isEmpty()) {
            String checkout="/Users/darwin/MacDroid/Repositories/"+id(w.getString("id"));
            if (!project.startsWith(checkout+"/") || !mount.isEmpty())
                throw new IOException("GitHub projects must be inside "+checkout+" with no SMB mount");
        }
        if (!mount.isEmpty()) {
            path(mount);
            if (!mount.startsWith("/Volumes/") || !project.startsWith(mount+"/")) throw new IOException("Project must be inside the SMB mount under /Volumes");
        }
        String url=w.optString("shareURL");
        if (!url.isEmpty()) {
            URI u=new URI(url);
            if (!"smb".equals(u.getScheme()) || u.getHost()==null || u.getPath()==null || u.getPath().length()<2 ||
                    (u.getUserInfo()!=null && u.getUserInfo().contains(":")) || u.getQuery()!=null || u.getFragment()!=null || mount.isEmpty())
                throw new IOException("Use smb://[user@]host/share without a password and specify a mount");
        }
        String result=path(w.optString("resultRoot","/Users/darwin/MacDroid/WorkflowResults"));
        String derived=path(w.optString("derivedData","/Users/darwin/MacDroid/WorkflowDerivedData"));
        if (derived.startsWith("/Volumes/")) throw new IOException("DerivedData must be on guest storage");
        String deployment=w.optString("deployment");
        if (!deployment.isEmpty() && !deployment.matches("[0-9]+([.][0-9]+){0,2}")) throw new IOException("Invalid deployment target");
        String export=w.optString("exportOptions");
        if (!export.isEmpty()) {
            path(export);
            if (!action.equals("archive") || !w.optBoolean("allowSigning",false))
                throw new IOException("IPA export requires archive action and signing");
        }
        return w;
    }
    static synchronized void save(Context c,JSONObject w) throws Exception {
        validate(w);
        File dir=folder(c); Files.createDirectories(dir.toPath());
        File target=new File(dir,id(w.getString("id"))+".json"), temp=new File(dir,UUID.randomUUID()+".tmp");
        Files.write(temp.toPath(),w.toString(2).getBytes(StandardCharsets.UTF_8));
        Files.move(temp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
        WorkflowScheduler.schedule(c);
    }
    static JSONObject load(Context c,String key) throws Exception {
        return validate(new JSONObject(new String(Files.readAllBytes(new File(folder(c),id(key)+".json").toPath()),StandardCharsets.UTF_8)));
    }
    static JSONArray list(Context c) throws Exception {
        JSONArray out=new JSONArray();
        File[] files=folder(c).listFiles((d,n)->n.endsWith(".json"));
        if (files!=null) for (File file:files) out.put(load(c,file.getName().replaceFirst("[.]json$","")));
        return out;
    }
    static synchronized void delete(Context c,String key) throws Exception {
        if (key.equals(activeId)) throw new IOException("Stop the workflow first");
        Files.deleteIfExists(new File(folder(c),id(key)+".json").toPath());
        WorkflowScheduler.schedule(c);
    }
    static String status() { return "state="+state+" workflow="+activeId; }
    static String log(Context c,String key) throws Exception {
        File f=new File(folder(c),id(key)+".log");
        if (!f.isFile()) return "";
        try (RandomAccessFile in=new RandomAccessFile(f,"r")) {
            in.seek(Math.max(0,in.length()-131072)); byte[] bytes=new byte[(int)(in.length()-in.getFilePointer())];
            in.readFully(bytes); return new String(bytes,StandardCharsets.UTF_8);
        }
    }
    static synchronized JSONArray history(Context c,String key) throws Exception {
        File f=new File(folder(c),id(key)+".history.json");
        return f.isFile()?new JSONArray(new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8)):new JSONArray();
    }
    private static synchronized void record(Context c,String key,String revision) {
        try {
            JSONArray entries=history(c,key);
            while(entries.length()>=100) entries.remove(0);
            entries.put(new JSONObject().put("time",System.currentTimeMillis()).put("state",state)
                    .put("revision",revision==null?"":revision));
            Files.createDirectories(folder(c).toPath());
            Files.write(new File(folder(c),id(key)+".history.json").toPath(),entries.toString().getBytes(StandardCharsets.UTF_8));
        } catch(Exception ignored) { }
    }
    static String command(JSONObject w,String revision) throws Exception {
        validate(w);
        String mount=w.optString("mount"), url=w.optString("shareURL"), project=w.getString("project");
        String sdk=w.optString("sdk","iphoneos"), action=w.optString("action","build");
        String run=UUID.randomUUID().toString();
        String result=w.optString("resultRoot","/Users/darwin/MacDroid/WorkflowResults")+"/"+run;
        String derived=w.optString("derivedData","/Users/darwin/MacDroid/WorkflowDerivedData")+"/"+run;
        StringBuilder s=new StringBuilder("set -eu; ");
        String repo=repository(w);
        if (!repo.isEmpty()) {
            String checkout="/Users/darwin/MacDroid/Repositories/"+id(w.getString("id"));
            String branch=w.optString("branch","main");
            if (revision!=null && !revision.isEmpty() && !revision.matches("[a-f0-9]{40}")) throw new IOException("Invalid Git revision");
            String ref=revision==null || revision.isEmpty() ? "refs/heads/"+branch : revision;
            s.append("mkdir -p /Users/darwin/MacDroid/Repositories; if [ ! -d ")
                .append(quote(checkout+"/.git")).append(" ]; then /usr/bin/git clone --no-checkout ")
                .append(quote("https://github.com/"+repo+".git")).append(" ").append(quote(checkout)).append("; fi; ")
                .append("/usr/bin/git -C ").append(quote(checkout)).append(" fetch --depth 1 ")
                .append(quote("https://github.com/"+repo+".git")).append(" ").append(quote(ref)).append("; ")
                .append("/usr/bin/git -C ").append(quote(checkout)).append(" checkout --detach --force FETCH_HEAD; ");
        }
        if (!mount.isEmpty()) {
            String check="/sbin/mount -t smbfs | /usr/bin/grep -F -- "+quote(" on "+mount+" (")+" >/dev/null";
            if (!url.isEmpty()) {
                URI u=new URI(url);
                s.append("if ! ").append(check).append("; then mkdir -p ").append(quote(mount))
                    .append("; test -z \"$(/bin/ls -A ").append(quote(mount)).append(")\"; /sbin/mount_smbfs -N ")
                    .append(quote("//"+u.getRawAuthority()+u.getRawPath())).append(" ").append(quote(mount)).append("; fi; ");
            }
            s.append(check).append("; ");
        }
        s.append("test -d ").append(quote(project)).append("; ");
        s.append("version=$(").append(quote("/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild")).append(" -version); ")
            .append("printf '%s\\n' \"$version\"; printf '%s\\n' \"$version\" | /usr/bin/grep -Eq '^Xcode 27([.]|$)'; ");
        s.append("mkdir -p ").append(quote(result)).append(" ").append(quote(derived)).append("; ")
            .append("/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild ")
            .append(project.endsWith(".xcworkspace")?"-workspace ":"-project ").append(quote(project))
            .append(" -scheme ").append(quote(w.getString("scheme")))
            .append(" -configuration ").append(quote(w.optString("configuration","Release")))
            .append(" -sdk ").append(sdk).append(" -destination ").append(quote("generic/platform="+(sdk.equals("iphoneos")?"iOS":"macOS")))
            .append(" -derivedDataPath ").append(quote(derived)).append(" -resultBundlePath ").append(quote(result+"/Build.xcresult"));
        if (!w.optString("deployment").isEmpty())
            s.append(" ").append(sdk.equals("iphoneos")?"IPHONEOS_DEPLOYMENT_TARGET=":"MACOSX_DEPLOYMENT_TARGET=").append(w.getString("deployment"));
        if (!w.optBoolean("allowSigning",false)) s.append(" CODE_SIGNING_ALLOWED=NO");
        if (action.equals("archive")) s.append(" -archivePath ").append(quote(result+"/App.xcarchive"));
        s.append(" ").append(action).append("; ");
        if (!w.optString("exportOptions").isEmpty())
            s.append("/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild -exportArchive -archivePath ")
                .append(quote(result+"/App.xcarchive")).append(" -exportPath ").append(quote(result+"/Exported"))
                .append(" -exportOptionsPlist ").append(quote(w.getString("exportOptions"))).append("; ");
        return s.append("printf '\\nResult: %s\\n' ").append(quote(result)).toString();
    }
    static synchronized void start(Context c,String key) throws Exception {
        load(c,key);
        if (!Device.MAC.installed(c)) throw new IOException("Install macOS first");
        synchronized (lock) {
            if (!activeId.isEmpty()) throw new IOException("A workflow is already running");
            activeId=key; state="starting"; cancelled=false;
        }
        Intent i=new Intent(c,WorkflowService.class).putExtra("id",key);
        try { c.startForegroundService(i); }
        catch (RuntimeException e) { activeId=""; state="failed"; throw e; }
    }
    static boolean scheduled(Context c,String key,String revision) throws Exception {
        load(c,key);
        synchronized (lock) {
            if (!activeId.isEmpty()) return false;
            activeId=key; state="starting"; cancelled=false;
        }
        execute(c,key,revision);
        return "succeeded".equals(state);
    }
    static void cancel(String key) throws Exception {
        synchronized (lock) {
            if (!id(key).equals(activeId)) throw new IOException("Workflow is not running");
            cancelled=true;
            if (process!=null) process.destroyForcibly();
        }
    }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("macdroid-workflows","Xcode workflows",NotificationManager.IMPORTANCE_LOW));
        Notification n=new Notification.Builder(this,"macdroid-workflows").setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("MacDroid workflow").setContentText("Running Xcode in macOS").setOngoing(true).build();
        if (Build.VERSION.SDK_INT>=29) startForeground(29,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(29,n);
        String key=intent==null?"":intent.getStringExtra("id");
        new Thread(()->{
            execute(this,key,null);
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
        },"MacDroid workflow").start();
        return START_NOT_STICKY;
    }
    private static void execute(Context context,String key,String revision) {
        File scratch=null;
        try {
            JSONObject w=load(context,key);
            File root=new File(context.getFilesDir(),"mac/root");
            File loader=new File(context.getApplicationInfo().nativeLibraryDir,"libikernel.so");
            scratch=Files.createTempDirectory(context.getFilesDir().toPath(),"workflow-").toFile();
            Files.createDirectories(folder(context).toPath());
            try (OutputStream out=new FileOutputStream(new File(folder(context),id(key)+".log"))) {
                String cmd=command(w,revision);
                synchronized (lock) {
                    if (cancelled) throw new IOException("Cancelled");
                    process=new ProcessBuilder(loader.getAbsolutePath(),"--root",root.getAbsolutePath(),
                            "--scratch",scratch.getAbsolutePath(),"--panel-port","0","/bin/sh","-c",cmd)
                            .directory(root.getParentFile()).redirectErrorStream(true).start();
                    state="running";
                }
                process.getOutputStream().close();
                try (InputStream in=process.getInputStream()) {
                    byte[] buf=new byte[8192]; int n; long total=0;
                    while ((n=in.read(buf))!=-1) {
                        if (total<16*1024*1024) { out.write(buf,0,n); out.flush(); total+=n; }
                    }
                }
                int rc=process.waitFor();
                state=cancelled?"cancelled":rc==0?"succeeded":"failed";
                out.write(("\nExit: "+rc+"\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            state=cancelled?"cancelled":"failed";
            try (OutputStream out=new FileOutputStream(new File(folder(context),id(key)+".log"),true)) {
                out.write(("\n"+e.getMessage()+"\n").getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) { }
        } finally {
            record(context,key,revision);
            synchronized (lock) { process=null; activeId=""; }
            if (scratch!=null) try {
                Files.walkFileTree(scratch.toPath(),new SimpleFileVisitor<Path>() {
                    @Override public FileVisitResult visitFile(Path p,java.nio.file.attribute.BasicFileAttributes a) throws IOException { Files.delete(p); return FileVisitResult.CONTINUE; }
                    @Override public FileVisitResult postVisitDirectory(Path p,IOException e) throws IOException { Files.delete(p); return FileVisitResult.CONTINUE; }
                });
            } catch (IOException ignored) { }
        }
    }
}
