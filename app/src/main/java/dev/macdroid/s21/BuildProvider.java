// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.ParcelFileDescriptor;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.concurrent.*;
import java.nio.file.*;

public final class BuildProvider extends ContentProvider {
    @Override public android.os.Bundle call(String method, String arg, android.os.Bundle extras) {
        if (!"mirrorcord-pair".equals(method)) throw new IllegalArgumentException("Unknown method");
        if (Binder.getCallingUid() != 2000) throw new SecurityException("ADB shell required");
        MirrorcordHost.pair(getContext(), arg);
        return new android.os.Bundle();
    }
    private static volatile BuildProvider active;
    static void showGuestDesktop() throws IOException {
        BuildProvider provider=active;
        if (provider==null || provider.getContext()==null) throw new IOException("MacDroid is unavailable");
        MainActivity.requestGuestPanel(provider.getContext(), Device.MAC);
    }
    static long[] xipProgress() {
        BuildProvider provider=active;
        if (provider==null || provider.real==null) return new long[]{0,-1};
        return new long[]{provider.real.xipDownloaded,provider.real.xipLength};
    }
    private BuildEngine real, simulation;
    private final ExecutorService pool = new ThreadPoolExecutor(0,12,30,TimeUnit.SECONDS,
            new SynchronousQueue<>());
    private final ExecutorService guestControl = Executors.newSingleThreadExecutor(r -> {
        Thread t=new Thread(r,"macdroid-guest-control");
        t.setDaemon(true);
        return t;
    });
    private boolean serverMode() {
        return "xcode_server".equals(getContext().getSharedPreferences("macdroid",Context.MODE_PRIVATE)
                .getString("mode","mac_vm"));
    }
    private File iosIpa(String id) throws IOException {
        if (!id.matches("[a-f0-9]{32}")) throw new IOException("Invalid IPA transfer ID");
        File directory=new File(getContext().getFilesDir(),"ios-inbox");
        Files.createDirectories(directory.toPath());
        return new File(directory,id+".ipa");
    }
    static void uploadIosIpa(Context context,String id,InputStream input,long length) throws IOException {
        if (length<1 || length>2L*1024*1024*1024) throw new IOException("IPA must be between 1 byte and 2 GiB");
        BuildProvider provider=active;
        if (provider==null || provider.getContext()==null) throw new IOException("MacDroid provider is unavailable");
        File target=provider.iosIpa(id);
        File temporary=new File(target.getParentFile(),id+".part");
        boolean complete=false;
        try (OutputStream output=new FileOutputStream(temporary)) {
            byte[] buffer=new byte[65536]; long remaining=length;
            while (remaining>0) {
                int count=input.read(buffer,0,(int)Math.min(buffer.length,remaining));
                if (count<0) throw new EOFException("IPA upload ended early");
                output.write(buffer,0,count); remaining-=count;
            }
            output.flush();
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
            complete=true;
        } finally { if (!complete) Files.deleteIfExists(temporary.toPath()); }
    }
    private String stageWorker() throws Exception {
        try (InputStream input=getContext().getAssets().open("guest-worker-darwin-arm64");
             InputStream metal=getContext().getAssets().open("install-metal.py");
             InputStream zip=getContext().getAssets().open("7zz")) {
            String result=GuestBuildWorker.prepare(real,input,metal,zip);
            MetalAssets.prepare(real);
            GuestBuildWorker.ensureRunning(real);
            return result;
        }
    }

    private String finishSetupAfter(String session) {
        Thread setup=new Thread(() -> {
            try {
                if (real.awaitTerminal(session)==0 && real.xcodebuildFile().isFile()) {
                    stageWorker();
                    LocalMcpService.start(getContext(),real);
                    android.util.Log.i("MacDroid","Xcode worker staged after setup");
                }
            } catch (Exception error) {
                android.util.Log.w("MacDroid","Xcode worker setup could not finish: "+error.getClass().getSimpleName());
            }
        },"MacDroid Xcode setup");
        setup.setDaemon(true);
        setup.start();
        return session;
    }
    private String startNetworkAndGetPairingInfo() throws Exception {
        if (!NetworkBuildService.isRunning(getContext())) NetworkBuildService.start(getContext());
        for (int i=0;i<50 && !NetworkBuildService.isRunning(getContext());i++) Thread.sleep(100);
        if (!NetworkBuildService.isRunning(getContext())) throw new IOException("Network server did not start");
        return NetworkBuildService.pairingInfo(getContext());
    }
    private static String latestXcodeVersion() throws Exception {
        HttpURLConnection connection=(HttpURLConnection)new URL(
                "https://itunes.apple.com/lookup?id=497799835&country=us").openConnection();
        connection.setConnectTimeout(4000);
        connection.setReadTimeout(4000);
        connection.setRequestProperty("Accept","application/json");
        try {
            if (connection.getResponseCode()!=200) throw new IOException("App Store lookup failed");
            ByteArrayOutputStream body=new ByteArrayOutputStream();
            try (InputStream input=connection.getInputStream()) {
                byte[] buffer=new byte[8192];
                int count;
                while ((count=input.read(buffer))!=-1) {
                    if (body.size()+count>65536) throw new IOException("App Store response too large");
                    body.write(buffer,0,count);
                }
            }
            JSONObject result=new JSONObject(body.toString("UTF-8")).getJSONArray("results").getJSONObject(0);
            String version=result.optString("version","");
            if (!version.matches("[0-9]+(?:\\.[0-9]+){1,2}")) throw new IOException("Invalid App Store version");
            return version;
        } finally { connection.disconnect(); }
    }
    private static void writeGuestLogTail(OutputStream out, File file, int maxBytes) throws Exception {
        out.write(("\n--- "+file.getName()+" ---\n").getBytes("UTF-8"));
        if (!file.isFile()) {
            out.write("(not present)\n".getBytes("UTF-8"));
            return;
        }
        try (RandomAccessFile input=new RandomAccessFile(file,"r")) {
            long start=Math.max(0,input.length()-maxBytes);
            input.seek(start);
            byte[] data=new byte[(int)(input.length()-start)];
            input.readFully(data);
            if (start>0) out.write("[earlier log bytes omitted]\n".getBytes("UTF-8"));
            out.write(data);
            if (data.length>0 && data[data.length-1]!='\n') out.write('\n');
        }
    }
    private byte[] diagnosticAsset(String name) throws IOException {
        try (InputStream input=getContext().getAssets().open(name);
             ByteArrayOutputStream output=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[4096];
            int count;
            while ((count=input.read(buffer))!=-1) {
                if (output.size()+count>65536) throw new IOException("Diagnostic asset exceeds size limit");
                output.write(buffer,0,count);
            }
            return output.toByteArray();
        }
    }
    private static File copyBundledXcodesArchive(Context context) {
        File target=new File(context.getFilesDir(),"macdroid-xcodes-patched-arm64.zip");
        File temporary=new File(context.getFilesDir(),"macdroid-xcodes-patched-arm64.zip.part");
        try (InputStream input=context.getAssets().open("xcodes-patched-arm64.zip");
             OutputStream output=new FileOutputStream(temporary)) {
            byte[] buffer=new byte[32768]; int count;
            while ((count=input.read(buffer))!=-1) output.write(buffer,0,count);
            output.flush();
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException error) {
            try { Files.deleteIfExists(temporary.toPath()); } catch (IOException ignored) { }
            return null;
        }
    }
    @Override public boolean onCreate() {
        active = this;
        Context c = getContext();
        LocalMcpService.restore(c);
        File loader = new File(c.getApplicationInfo().nativeLibraryDir,"libikernel.so");
        real = new BuildEngine(c.getFilesDir(),loader,false,copyBundledXcodesArchive(c));
        simulation = new BuildEngine(c.getFilesDir(),loader,true);
        return true;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        // The bundled iDroid installer reads the staged IPA through this same-app URI.
        // Keep this read path scoped to the MacDroid UID; ADB remains write-only here.
        if ("r".equals(mode) && uri.getPathSegments().size()==2
                && "ios-ipa".equals(uri.getPathSegments().get(0))) {
            if (Binder.getCallingUid()!=getContext().getApplicationInfo().uid)
                throw new SecurityException("MacDroid installer UID required");
            try { return ParcelFileDescriptor.open(iosIpa(uri.getLastPathSegment()),ParcelFileDescriptor.MODE_READ_ONLY); }
            catch (IOException error) { throw new FileNotFoundException(error.toString()); }
        }
        if (Binder.getCallingUid() != 2000) throw new SecurityException("ADB shell required");
        try {
            if (mode.equals("w") || mode.equals("wt")) {
                if (uri.getPathSegments().size()!=2) throw new IOException("Missing upload path");
                if ("ios-input".equals(uri.getPathSegments().get(0)))
                    return iosInputPipe();
                if ("terminal-input".equals(uri.getPathSegments().get(0)))
                    return terminalInputPipe(uri.getLastPathSegment());
                if ("xcode-xip".equals(uri.getPathSegments().get(0))) {
                    File file=real.xipFile(uri.getLastPathSegment());
                    Files.createDirectories(file.getParentFile().toPath());
                    if (!file.createNewFile()) throw new IOException("XIP import already exists");
                    return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_WRITE_ONLY);
                }
                if ("ios-ipa".equals(uri.getPathSegments().get(0))) {
                    File file=iosIpa(uri.getLastPathSegment());
                    if (!file.createNewFile()) throw new IOException("IPA transfer already exists");
                    return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_WRITE_ONLY);
                }
                String route = uri.getPathSegments().get(0);
                BuildEngine engine = "demo-upload".equals(route) ? simulation : real;
                if (engine == real && !serverMode()) throw new IOException("Select XcodeServer mode in MacDroid first");
                if (engine == real && !"upload".equals(route))
                    throw new IOException("Missing upload path");
                String id = uri.getLastPathSegment();
                File dir = engine.job(id);
                Files.createDirectories(engine.inbox.toPath());
                File zip = new File(engine.inbox,id+".zip");
                if (dir.exists() || !zip.createNewFile()) throw new IOException("Job already exists");
                return ParcelFileDescriptor.open(zip,ParcelFileDescriptor.MODE_WRITE_ONLY);
            }
            if (!mode.equals("r")) throw new IOException("Unsupported access mode");
            JSONObject request = new JSONObject(new String(Base64.decode(uri.getLastPathSegment(),
                    Base64.URL_SAFE | Base64.NO_WRAP),"UTF-8"));
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createReliablePipe();
            try {
                pool.execute(() -> respond(request,pipe[1]));
            } catch (RejectedExecutionException full) {
                pipe[0].close();
                pipe[1].close();
                throw new IOException("Server busy");
            }
            return pipe[0];
        } catch (Exception e) { throw new FileNotFoundException(e.toString()); }
    }

    private ParcelFileDescriptor iosInputPipe() throws IOException {
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createReliablePipe();
        try {
            pool.execute(() -> {
                try (BufferedReader input = new BufferedReader(new InputStreamReader(
                        new ParcelFileDescriptor.AutoCloseInputStream(pipe[0]), "UTF-8"))) {
                    String line;
                    while ((line = input.readLine()) != null) {
                        if (line.length() > 4096) break;
                        JSONObject event = new JSONObject(line);
                        if ("touch".equals(event.optString("type"))) IosGuestControl.touch(event);
                        else if ("key".equals(event.optString("type")))
                            IosGuestControl.key(event, new ByteArrayOutputStream());
                    }
                } catch (Exception ignored) {
                    // Closing or switching the panel ends this input stream.
                }
            });
        } catch (RejectedExecutionException full) {
            pipe[0].close();
            pipe[1].close();
            throw new IOException("Server busy");
        }
        return pipe[1];
    }

    private ParcelFileDescriptor terminalInputPipe(String id) throws IOException {
        if (!id.matches("[a-f0-9]{32}")) throw new IOException("Invalid terminal session ID");
        ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createReliablePipe();
        try {
            pool.execute(() -> {
                try (InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(pipe[0])) {
                    ByteArrayOutputStream data=new ByteArrayOutputStream();
                    byte[] buffer=new byte[4096];
                    int count;
                    while ((count=input.read(buffer))!=-1) {
                        if (data.size()+count>8192) throw new IOException("Terminal input is too long");
                        data.write(buffer,0,count);
                    }
                    real.terminalWrite(id,data.toString("UTF-8"),new ByteArrayOutputStream());
                } catch (Exception ignored) {
                    // Terminal input can contain passwords. Keep it out of Android logs.
                }
            });
        } catch (RejectedExecutionException full) {
            pipe[0].close();
            pipe[1].close();
            throw new IOException("Server busy");
        }
        return pipe[1];
    }

    private void respond(JSONObject req,ParcelFileDescriptor write) {
        try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(write)) {
            int rc = 1;
            try {
                rc = execute(req,out);
            } catch (Exception e) {
                out.write((e.toString()+"\n").getBytes("UTF-8"));
            }
            out.write(("\nMACDROID_EXIT="+rc+"\n").getBytes("UTF-8"));
        } catch (IOException disconnected) {
            android.util.Log.i("MacDroid","ADB disconnected");
        }
    }

    private int execute(JSONObject req,OutputStream out) throws Exception {
        BuildEngine engine = req.optBoolean("demo",false) ? simulation : real;
        String action = req.getString("action");
        String id = req.optString("id");
        // XcodeServer actions always address the macOS root, even while the interactive
        // iOS guest is selected. Device selection controls the panel, not the build target.

        if (!engine.demo && "server-start".equals(action))
            getContext().getSharedPreferences("macdroid",Context.MODE_PRIVATE).edit()
                    .putString("mode","xcode_server").apply();
        boolean modeIndependent=Arrays.asList("status","server-status","server-start","server-stop",
                "network-status","network-stop","network-info","guest-status","guest-start",
                "guest-restart","guest-stop","guest-diagnostics","guest-gpu-enable",
                "guest-network-check","guest-worker-prepare","fsevents-check","xcode-tools","xcode-install","xcode-import","xcode-fetch","xcode-expand-local","xcode-repair-local","xcode-finalize-local","xcode-complete-setup","terminal-start",
                "terminal-read","terminal-write","terminal-stop","mcp-start","mcp-stop","mcp-status","mcp-info","mcp-log",
                "workflow-list","workflow-save","workflow-status","workflow-run","workflow-log","workflow-history","workflow-cancel","workflow-delete").contains(action);
        if (action.startsWith("ios-") || "screen-profile".equals(action) || "mirrorcord-host".equals(action)) modeIndependent=true;
        if (!engine.demo && !modeIndependent && !serverMode()) {
            out.write("Select XcodeServer mode in MacDroid before starting remote jobs.\n".getBytes("UTF-8"));
            return 77;
        }
        if (engine.demo && action.startsWith("guest-"))
            throw new IOException("Guest control is unavailable in simulation");
        switch (action) {
            case "mirrorcord-host":
                return MirrorcordHost.execute(getContext(), id, out);
            case "screen-profile": {
                android.content.SharedPreferences prefs=getContext().getSharedPreferences("macdroid",Context.MODE_PRIVATE);
                String profile=req.optString("id","").trim().toLowerCase(java.util.Locale.ROOT);
                if (!profile.isEmpty()) {
                    if (!Arrays.asList("fast","sharp","hevc").contains(profile))
                        throw new IOException("Screen profile must be fast, sharp, or hevc");
                    prefs.edit().putString("screen_profile",profile).apply();
                }
                out.write(("screenProfile="+prefs.getString("screen_profile","sharp")+"\n"+
                        "selectedGuest="+(Device.current(getContext()).ios()?"ios":"macos")+"\n").getBytes("UTF-8"));
                return 0;
            }
            case "workflow-list":
                out.write(WorkflowService.list(getContext()).toString().getBytes("UTF-8")); return 0;
            case "workflow-save":
                WorkflowService.save(getContext(),req.getJSONObject("workflow"));
                out.write("Workflow saved\n".getBytes("UTF-8")); return 0;
            case "workflow-status":
                out.write(WorkflowService.status().getBytes("UTF-8")); return 0;
            case "workflow-run":
                WorkflowService.start(getContext(),id);
                out.write("Workflow started\n".getBytes("UTF-8")); return 0;
            case "workflow-log":
                out.write(WorkflowService.log(getContext(),id).getBytes("UTF-8")); return 0;
            case "workflow-history":
                out.write(WorkflowService.history(getContext(),id).toString().getBytes("UTF-8")); return 0;
            case "workflow-cancel":
                WorkflowService.cancel(id);
                out.write("Cancellation requested\n".getBytes("UTF-8")); return 0;
            case "workflow-delete":
                WorkflowService.delete(getContext(),id);
                out.write("Workflow deleted\n".getBytes("UTF-8")); return 0;
            case "mcp-start":
                if (engine.demo) throw new IOException("Local MCP is unavailable in simulation");
                if (!"macos".equals(id) && Device.current(getContext()).ios()) {
                    out.write("mcp=ios-control-ready\ntransport=authorized ADB or paired HTTPS\n".getBytes("UTF-8"));
                    return 0;
                }
                LocalMcpService.start(getContext(),engine);
                out.write(("mcp="+LocalMcpService.status(getContext())+"\n").getBytes("UTF-8")); return 0;
            case "mcp-stop":
                if (!"macos".equals(id) && Device.current(getContext()).ios()) {
                    out.write("mcp=ios-control-ready\n".getBytes("UTF-8")); return 0;
                }
                LocalMcpService.stop(getContext());
                out.write("mcp=stopped\n".getBytes("UTF-8")); return 0;
            case "mcp-status":
                if (!"macos".equals(id) && Device.current(getContext()).ios()) {
                    out.write("mcp=ios-control-ready\n".getBytes("UTF-8")); return 0;
                }
                out.write(("mcp="+LocalMcpService.status(getContext())+"\n").getBytes("UTF-8")); return 0;
            case "mcp-info":
                if (!"macos".equals(id) && Device.current(getContext()).ios()) {
                    out.write("endpoint=MacDroid authenticated RPC /mcp\ntransport=ADB or paired HTTPS\n".getBytes("UTF-8"));
                    return 0;
                }
                out.write(LocalMcpService.connection(getContext()).getBytes("UTF-8")); return 0;
            case "mcp-log":
                LocalMcpService.log(getContext(),engine,out); return 0;
            case "ios-status":
                return IosGuestControl.status(getContext(),out);
            case "ios-open": {
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                MainActivity.requestGuestPanel(getContext(), Device.PHONE);
                out.write("Requested the iOS panel. Check ios-status for the connection.\n".getBytes("UTF-8"));
                return 0;
            }
            case "ios-start":
            case "ios-restart":
            case "ios-stop":
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                if (!Device.PHONE.installed(getContext())) throw new IOException("iOS firmware is not installed");
                if ("ios-start".equals(action)) IosGuestRuntimeService.start(getContext(), Device.PHONE);
                else if ("ios-restart".equals(action)) IosGuestRuntimeService.restart(getContext(), Device.PHONE);
                else IosGuestRuntimeService.stop(getContext(), Device.PHONE);
                out.write(("Requested " + action + "\n").getBytes("UTF-8"));
                return 0;
            case "ios-install": {
                return installIosIpa(getContext(),req.optString("id",""),out);
            }
            case "ios-exec": {
                if (!req.has("command")) req.put("command",id);
                return IosGuestControl.exec(getContext(),req,out);
            }
            case "ios-screenshot":
                return IosGuestControl.screenshot(out);
            case "ios-stream":
                IosGuestControl.stream(out);
                return 0;
            case "ios-render-status":
                File iosHome = Device.PHONE.home(getContext());
                out.write(("cpuRenderingSelected=" + Gpu.cpuChosen(getContext()) + "\n").getBytes("UTF-8"));
                writeGuestLogTail(out, new File(iosHome,"gpu-probe.log"), 8192);
                writeGuestLogTail(out, new File(iosHome,"gpu-host.log"), 16384);
                writeGuestLogTail(out, new File(iosHome,"ikernel.log"), 65536);
                return 0;
            case "ios-store-screenshot":
                return IosGuestControl.desktopScreenshot(out);
            case "ios-tap":
                return IosGuestControl.tap(req,out);
            case "ios-key":
                return IosGuestControl.key(req,out);
            case "xcode-complete-setup":
                out.write(("terminalSession="+finishSetupAfter(engine.completeXcodeSetup())+"\n").getBytes("UTF-8")); return 0;
            case "xcode-fetch": {
                if (engine.demo) throw new IOException("XIP download is unavailable in simulation");
                String hash=engine.fetchXip(id,req.optString("url",""));
                String session=finishSetupAfter(engine.installXip(id,hash));
                out.write(("terminalSession="+session+"\n").getBytes("UTF-8"));
                return 0;
            }
            case "xcode-import": {
                if (engine.demo) throw new IOException("XIP import is unavailable in simulation");
                String session=finishSetupAfter(engine.installXip(id,req.optString("sha256","")));
                out.write(("terminalSession="+session+"\n").getBytes("UTF-8"));
                return 0;
            }
            case "xcode-expand-local": {
                if (engine.demo) throw new IOException("XIP expansion is unavailable in simulation");
                String session=finishSetupAfter(XipExpander.expand(engine));
                out.write(("terminalSession="+session+"\n").getBytes("UTF-8"));
                return 0;
            }
            case "xcode-repair-local":
                if (engine.demo) throw new IOException("Xcode repair is unavailable in simulation");
                out.write((XipExpander.repairInstalled(engine)+"\n").getBytes("UTF-8"));
                return 0;
            case "xcode-finalize-local": {
                if (engine.demo) throw new IOException("Xcode setup is unavailable in simulation");
                String session=finishSetupAfter(XipExpander.finalizeStage(engine,id));
                out.write(("terminalSession="+session+"\n").getBytes("UTF-8"));
                return 0;
            }
            case "xcode-tools":
                return engine.xcodeTools(out);
            case "xcode-install": {
                if (engine.demo) throw new IOException("Xcode installation is unavailable in simulation");
                String idForDownload=java.util.UUID.randomUUID().toString().replace("-","");
                String hash=engine.fetchXip(idForDownload,BuildEngine.XCODE_27_3_URL);
                String terminal=finishSetupAfter(engine.installXip(idForDownload,hash));
                out.write(("xcodeVersion=27.3\nterminalSession="+terminal+"\n"+
                        "Connect with `macdroid terminal --attach "+terminal+"` to watch progress or complete Apple sign-in.\n")
                        .getBytes("UTF-8"));
                return 0;
            }
            case "terminal-start": {
                String terminal=engine.terminalStart("");
                out.write(("terminalSession="+terminal+"\n").getBytes("UTF-8"));
                return 0;
            }
            case "terminal-read":
                return engine.terminalRead(id,req.optLong("offset",0),out);
            case "terminal-write":
                return engine.terminalWrite(id,req.optString("input",""),out);
            case "terminal-stop":
                return engine.terminalStop(id,out);
            case "guest-status":
                out.write(("firmwarePresent="+Device.MAC.installed(getContext())+"\n"+
                        "guestState="+(Kernel.panelAnswers(getContext(),Device.MAC) ? "running" : "stopped")+"\n"+
                        "xcodebuildPresent="+engine.xcodebuildFile().isFile()+"\n")
                        .getBytes("UTF-8"));
                return 0;
            case "guest-diagnostics":
                if (engine.demo) throw new IOException("Guest diagnostics are unavailable in simulation");
                File macHome=Device.MAC.home(getContext());
                out.write(("firmwarePresent="+Device.MAC.installed(getContext())+"\n"+
                        "guestState="+(Kernel.panelAnswers(getContext(),Device.MAC) ? "running" : "stopped")+"\n"+
                        "xcodebuildPresent="+real.xcodebuildFile().isFile()+"\n"+
                        "cpuRenderingSelected="+Gpu.cpuChosen(getContext())+"\n")
                        .getBytes("UTF-8"));
                writeGuestLogTail(out,new File(macHome,"gpu-probe.log"),32768);
                writeGuestLogTail(out,new File(macHome,"gpu-host.log"),65536);
                writeGuestLogTail(out,new File(macHome,"ikernel.log"),65536);
                for (String resource : new String[] {
                        "Contents/SharedFrameworks/DVTFoundation.framework/Resources/Built-in Syntax Types.xcsynspec",
                        "Contents/SharedFrameworks/XCBuild.framework/Versions/A/PlugIns/XCBBuildService.bundle/Contents/PlugIns/XCBSpecifications.ideplugin/Contents/Resources/AppIntentsMetadata.xcspec" }) {
                    File file=new File(real.root,"Applications/Xcode.app/"+resource);
                    if (file.isFile()) {
                        byte[] prefix=new byte[16];
                        try (InputStream input=new FileInputStream(file)) {
                            int count=input.read(prefix);
                            StringBuilder hex=new StringBuilder();
                            for (int i=0;i<count;i++) hex.append(String.format(java.util.Locale.ROOT,"%02x",prefix[i]&255));
                            out.write(("resource="+resource+" size="+file.length()+" prefix="+hex+"\n").getBytes("UTF-8"));
                        }
                    }
                }
                return 0;
            case "guest-gpu-enable":
                if (engine.demo) throw new IOException("Guest GPU control is unavailable in simulation");
                Gpu.chooseCpu(getContext(),false);
                Gpu.DriverMode.TURNIP.save(getContext());
                out.write("CPU rendering disabled; Turnip selected for the next guest start.\n".getBytes("UTF-8"));
                return 0;
            case "guest-network-check":
                return engine.guestNetworkCheck(out);
            case "guest-worker-prepare":
                if (engine.demo) throw new IOException("Guest worker is unavailable in simulation");
                try (InputStream input=getContext().getAssets().open("guest-worker-darwin-arm64");
                     InputStream metal=getContext().getAssets().open("install-metal.py");
             InputStream zip=getContext().getAssets().open("7zz")) {
                    out.write(GuestBuildWorker.prepare(engine,input,metal,zip).getBytes("UTF-8"));
                }
                return 0;
            case "fsevents-check":
                if (engine.demo) throw new IOException("FSEvents checks are unavailable in simulation");
                return engine.guestFseventsCheck(diagnosticAsset("diagnostics/fsevents.c"),
                        diagnosticAsset("diagnostics/check.sh"),out);
            case "guest-start":
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                if (!Device.MAC.installed(getContext())) throw new IOException("macOS firmware is not installed");
                BackgroundService.start(getContext().getApplicationContext());
                guestControl.execute(() -> {
                    Context app=getContext().getApplicationContext();
                    IosGuestRuntimeService.start(app,Device.MAC);
                    android.util.Log.i("MacDroid","macOS guest start requested");
                });
                out.write("macOS guest start requested\n".getBytes("UTF-8"));
                return 0;
            case "guest-restart":
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                if (!Device.MAC.installed(getContext())) throw new IOException("macOS firmware is not installed");
                guestControl.execute(() -> {
                    Context app=getContext().getApplicationContext();
                    IosGuestRuntimeService.restart(app,Device.MAC);
                    BackgroundService.start(app);
                });
                out.write("macOS guest restart requested\n".getBytes("UTF-8"));
                return 0;
            case "guest-stop":
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                guestControl.execute(() -> IosGuestRuntimeService.stop(getContext().getApplicationContext(),Device.MAC));
                out.write("macOS guest stop requested\n".getBytes("UTF-8"));
                return 0;
            case "server-status":
                JSONObject server = new JSONObject();
                server.put("mode",serverMode() ? "xcode_server" : "mac_vm");
                server.put("network",NetworkBuildService.isRunning(getContext()));
                server.put("interactiveGuest",Kernel.panelAnswers(getContext(),Device.MAC) ? "running" : "stopped");
                server.put("iosGuest",!Device.PHONE.installed(getContext()) ? "not-installed"
                        : Kernel.panelAnswers(getContext(),Device.PHONE) ? "running" : "stopped");
                server.put("macOSRoot",new File(engine.root,"sbin/launchd").isFile());
                server.put("xcodebuild",engine.xcodebuildFile().isFile());
                server.put("activeBuilds",engine.activeTasks());
                out.write(server.toString().getBytes("UTF-8"));
                return 0;
            case "server-start":
                if (engine.demo) throw new IOException("Server control is unavailable in simulation");
                if (!Device.MAC.installed(getContext())) throw new IOException("macOS firmware is not installed");
                if (android.os.Build.VERSION.SDK_INT>=36 &&
                        getContext().checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")!=
                                android.content.pm.PackageManager.PERMISSION_GRANTED)
                    throw new IOException("Grant MacDroid Local network access once in the app before starting the server from the Mac");
                ByteArrayOutputStream setup = new ByteArrayOutputStream();
                String latestVersion=null, latestError=null;
                try { latestVersion=latestXcodeVersion(); }
                catch (Exception unavailable) { latestError=unavailable.getClass().getSimpleName(); }
                setup.write(("latestXcode="+(latestVersion==null ? "unavailable" : latestVersion)+"\n")
                        .getBytes("UTF-8"));
                File xcodeFile=real.xcodebuildFile();
                if (!xcodeFile.isFile()) {
                    String version=latestVersion!=null && latestVersion.matches("27(?:[.][0-9]+){1,2}")
                            ? latestVersion : "27.3";
                    String session=finishSetupAfter(real.startXcodeInstall(version));
                    setup.write(("xcodeSetup=install_started\nterminalSession="+session+"\n")
                            .getBytes("UTF-8"));
                } else if (latestVersion==null) {
                    setup.write(stageWorker().getBytes("UTF-8"));
                    setup.write(("xcodeSetup=version_check_unavailable\n"+
                            "reason="+latestError+"\n").getBytes("UTF-8"));
                } else {
                    setup.write(stageWorker().getBytes("UTF-8"));
                    ByteArrayOutputStream versionOutput=new ByteArrayOutputStream();
                    int probeCode=real.run("probe","","macosx","","Release","",versionOutput);
                    String installed=versionOutput.toString("UTF-8");
                    java.util.regex.Matcher versionMatch=java.util.regex.Pattern
                            .compile("(?m)^Xcode ([0-9]+(?:\\.[0-9]+){1,2})\\b").matcher(installed);
                    String installedVersion=versionMatch.find() ? versionMatch.group(1) : "unknown";
                    setup.write(("installedXcode="+installedVersion+"\n").getBytes("UTF-8"));
                    if (probeCode!=0 || !latestVersion.equals(installedVersion)) {
                        setup.write(("xcodeSetup=update_required\n"+
                                "next=Open MacDroid and choose Set up Xcode 27.3 to select an Apple download or a local XIP.\n")
                                .getBytes("UTF-8"));
                    } else {
                        ByteArrayOutputStream trim=new ByteArrayOutputStream();
                        int trimCode=real.trimSimulatorData(true,trim);
                        setup.write(("xcodeSetup="+(trimCode==0 ? "version_verified" : "version_check_failed")+"\n")
                                .getBytes("UTF-8"));
                        setup.write(trim.toByteArray());
                    }
                }
                if (xcodeFile.isFile()) {
                    try {
                        LocalMcpService.start(getContext(),real);
                        setup.write(("privilegedMcp="+LocalMcpService.status(getContext())+"\n").getBytes("UTF-8"));
                        if (!LocalMcpService.isRunning(getContext()))
                            setup.write("See mcp-log for the guest MCP startup error.\n".getBytes("UTF-8"));
                    } catch (Exception error) {
                        setup.write(("privilegedMcp=unavailable\nreason="+error.getMessage()+"\n").getBytes("UTF-8"));
                    }
                }
                setup.write("buildVerification=not_run\n".getBytes("UTF-8"));
                String pairing=startNetworkAndGetPairingInfo();
                out.write(("XcodeServer started; headless build workers start on demand\n"+
                        setup.toString("UTF-8")+pairing+"\n")
                        .getBytes("UTF-8"));
                return 0;
            case "server-stop":
                if (engine.demo) throw new IOException("Server control is unavailable in simulation");
                Context app=getContext().getApplicationContext();
                guestControl.execute(() -> {
                    real.cancelAll();
                    LocalMcpService.stop(getContext());
                    IosGuestRuntimeService.stop(app,Device.MAC);
                    // The paired listener also serves the independent iOS guest.
                });
                out.write("macOS guest shutdown and XcodeServer stop requested\n".getBytes("UTF-8"));
                return 0;
            case "network-status":
                out.write(("networkServerRunning="+NetworkBuildService.isRunning(getContext())+"\n")
                        .getBytes("UTF-8"));
                return 0;
            case "network-info":
                if (!NetworkBuildService.isRunning(getContext())) throw new IOException("Network server is not running");
                out.write(NetworkBuildService.pairingInfo(getContext()).getBytes("UTF-8"));
                return 0;
            case "network-start":
                if (engine.demo) throw new IOException("Network server control is unavailable in simulation");
                if (android.os.Build.VERSION.SDK_INT>=36 &&
                        getContext().checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")!=
                                android.content.pm.PackageManager.PERMISSION_GRANTED)
                    throw new IOException("Grant MacDroid Local network access once in the app before starting the server from the Mac");
                out.write((startNetworkAndGetPairingInfo()+"\n").getBytes("UTF-8"));
                return 0;
            case "network-stop":
                if (engine.demo) throw new IOException("Network server control is unavailable in simulation");
                NetworkBuildService.stop(getContext());
                out.write("Network server stop requested\n".getBytes("UTF-8"));
                return 0;
            case "status":
                JSONObject state = new JSONObject();
                state.put("simulation",engine.demo);
                state.put("mode",engine.demo ? "simulation" : serverMode() ? "xcode_server" : "mac_vm");
                state.put("selectedGuest",engine.demo ? "simulation" :
                        (Device.current(getContext()).ios() ? "ios" : "macos"));
                state.put("loader",engine.loader.isFile());
                state.put("macOS",new File(engine.root,"sbin/launchd").isFile());
                state.put("xcodebuild",engine.xcodebuildFile().isFile());
                state.put("free_bytes",real.files.getUsableSpace());
                state.put("needed_bytes",Setup.storageNeeded(getContext()));
                state.put("state",engine.state(id));
                out.write(state.toString().getBytes("UTF-8"));
                return 0;
            case "server-profile": return engine.serverProfile(out);
            case "commit":
                engine.commit(id,req.getString("project"),req.getString("sha256"));
                out.write(id.getBytes("UTF-8"));
                return 0;
            case "cancel": return engine.cancel(id) ? 0 : 1;
            case "cancel-all":
                out.write(("cancelled="+engine.cancelAll()+"\n").getBytes("UTF-8"));
                return 0;
            case "jobs": return engine.listJobs(out);
            case "clean":
                engine.clean(id);
                out.write(("cleaned="+id+"\n").getBytes("UTF-8"));
                return 0;
            case "clean-all":
                out.write(("cleanedJobs="+engine.cleanAll()+"\n").getBytes("UTF-8"));
                return 0;
            case "log":
                Files.copy(new File(engine.job(id),"log").toPath(),out);
                return 0;
            case "download":
                File job = engine.job(id);
                String latest = new String(Files.readAllBytes(new File(job,"latest").toPath()),"UTF-8");
                File folder = BuildEngine.safe(new File(engine.root,BuildEngine.PROJECTS+id),latest);
                // Compress in Java. tar -z can fork gzip, and Android may close
                // the process pipe when tar exits before gzip finishes writing.
                Process tar = new ProcessBuilder("/system/bin/tar","-cf","-",".").directory(folder).start();
                try (InputStream input = tar.getInputStream()) {
                    java.util.zip.GZIPOutputStream gzip=new java.util.zip.GZIPOutputStream(out,65536);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n=input.read(buf)) != -1) gzip.write(buf,0,n);
                    int result=tar.waitFor();
                    if (result==0) gzip.finish();
                    gzip.flush();
                    return result;
                } finally { if (tar.isAlive()) tar.destroyForcibly(); }
            default:
                return engine.run(action,id,req.optString("sdk"),req.optString("scheme"),
                        req.optString("configuration","Release"),req.optString("deployment"),out);
        }
    }

    /** Shared authenticated-network entry point; it reuses the provider's engines and job queue. */
    static int executeNetwork(JSONObject request,OutputStream output) throws Exception {
        BuildProvider provider=active;
        if (provider==null) throw new IOException("Build provider is not ready");
        return provider.execute(request,output);
    }

    static int installIosIpa(Context context,String transfer,OutputStream out) throws Exception {
        BuildProvider provider=active;
        if (provider==null) throw new IOException("Build provider is not ready");
        if (!Device.current(context).ios()) throw new IOException("Select and start the iOS guest in MacDroid before installing an IPA");
        if (!Device.PHONE.installed(context)) throw new IOException("Install the iOS guest first");
        File ipa=provider.iosIpa(transfer);
        if (!ipa.isFile() || ipa.length()==0) throw new IOException("Transferred IPA is missing");
        Uri uri=Uri.parse("content://dev.macdroid.s21.build/ios-ipa/"+transfer);
        ClipData clip=ClipData.newRawUri(ipa.getName(),uri);
        Intent intent=new Intent(context,InstallActivity.class)
                .setAction(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM,
                        new java.util.ArrayList<>(java.util.Collections.singletonList(uri)))
                .setType("application/octet-stream")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(clip);
        context.startActivity(intent);
        out.write(("ipa=handed-to-installer\ntransfer="+transfer+"\nbytes="+ipa.length()+"\n").getBytes("UTF-8"));
        return 0;
    }

    static void uploadXip(String id,InputStream input,long length) throws Exception {
        BuildProvider provider=active;
        if (provider==null) throw new IOException("Build provider is not ready");
        if (length<1 || length>64L*1024*1024*1024) throw new IOException("Invalid XIP size");
        File file=provider.real.xipFile(id);
        Files.createDirectories(file.getParentFile().toPath());
        if (!file.createNewFile()) throw new IOException("XIP import already exists");
        boolean complete=false;
        try (OutputStream out=new FileOutputStream(file)) {
            byte[] buffer=new byte[65536]; long remaining=length;
            while (remaining>0) {
                int n=input.read(buffer,0,(int)Math.min(buffer.length,remaining));
                if (n<0) throw new EOFException("XIP upload ended early");
                out.write(buffer,0,n); remaining-=n;
            }
            complete=true;
        } finally { if (!complete) file.delete(); }
    }

    /** Store a bounded network upload in the same inbox used by the ADB provider. */
    static void uploadNetwork(String id,InputStream input,long length,boolean demo) throws Exception {
        BuildProvider provider=active;
        if (provider==null) throw new IOException("Build provider is not ready");
        if (!id.matches("[a-f0-9]{32}") || length<1 || length>1024L*1024*1024)
            throw new IOException("Invalid job ID or project archive size");
        if (!demo && !provider.serverMode()) throw new IOException("Select XcodeServer mode in MacDroid first");
        BuildEngine engine=demo?provider.simulation:provider.real;
        File directory=engine.job(id);
        Files.createDirectories(engine.inbox.toPath());
        File zip=new File(engine.inbox,id+".zip");
        if (directory.exists() || !zip.createNewFile()) throw new IOException("Job already exists");
        boolean complete=false;
        try (OutputStream out=new FileOutputStream(zip)) {
            byte[] buffer=new byte[65536]; long remaining=length;
            while (remaining>0) {
                int n=input.read(buffer,0,(int)Math.min(buffer.length,remaining));
                if (n<0) throw new EOFException("Project upload ended early");
                out.write(buffer,0,n); remaining-=n;
            }
            complete=true;
        } finally { if (!complete) zip.delete(); }
    }

    @Override public String getType(Uri uri) {
        if (uri.getPathSegments().size()==2 && "ios-ipa".equals(uri.getPathSegments().get(0)))
            return "application/octet-stream";
        return "application/octet-stream";
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order) {
        if (uri.getPathSegments().size()!=2 || !"ios-ipa".equals(uri.getPathSegments().get(0))) return null;
        String[] columns=projection==null?new String[]{android.provider.OpenableColumns.DISPLAY_NAME,
                android.provider.OpenableColumns.SIZE}:projection;
        android.database.MatrixCursor cursor=new android.database.MatrixCursor(columns,1);
        Object[] values=new Object[columns.length];
        try {
            File file=iosIpa(uri.getLastPathSegment());
            for (int i=0;i<columns.length;i++) {
                if (android.provider.OpenableColumns.DISPLAY_NAME.equals(columns[i])) values[i]=file.getName();
                else if (android.provider.OpenableColumns.SIZE.equals(columns[i])) values[i]=file.length();
            }
            cursor.addRow(values);
            return cursor;
        } catch (IOException error) { cursor.close(); return null; }
    }
    @Override public Uri insert(Uri u,ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u,String s,String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u,ContentValues v,String s,String[] args) { throw new UnsupportedOperationException(); }
}
