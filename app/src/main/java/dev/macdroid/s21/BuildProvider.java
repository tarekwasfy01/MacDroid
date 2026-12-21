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
import java.util.Arrays;
import java.util.concurrent.*;
import java.nio.file.*;

public final class BuildProvider extends ContentProvider {
    private static volatile BuildProvider active;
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
    private String startNetworkAndGetPairingInfo() throws Exception {
        if (!NetworkBuildService.isRunning(getContext())) NetworkBuildService.start(getContext());
        for (int i=0;i<50 && !NetworkBuildService.isRunning(getContext());i++) Thread.sleep(100);
        if (!NetworkBuildService.isRunning(getContext())) throw new IOException("Network server did not start");
        return NetworkBuildService.pairingInfo(getContext());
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
    @Override public boolean onCreate() {
        active = this;
        Context c = getContext();
        File loader = new File(c.getApplicationInfo().nativeLibraryDir,"libikernel.so");
        real = new BuildEngine(c.getFilesDir(),loader,false);
        simulation = new BuildEngine(c.getFilesDir(),loader,true);
        return true;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        if (Binder.getCallingUid() != 2000) throw new SecurityException("ADB shell required");
        try {
            if (mode.equals("w") || mode.equals("wt")) {
                if (uri.getPathSegments().size()!=2) throw new IOException("Missing upload path");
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
        if (!engine.demo && "server-start".equals(action))
            getContext().getSharedPreferences("macdroid",Context.MODE_PRIVATE).edit()
                    .putString("mode","xcode_server").apply();
        boolean modeIndependent=Arrays.asList("status","server-status","server-start","server-stop",
                "network-status","network-stop","network-info","guest-status","guest-start",
                "guest-restart","guest-stop","guest-diagnostics","guest-gpu-enable").contains(action);
        if (!engine.demo && !modeIndependent && !serverMode()) {
            out.write("Select XcodeServer mode in MacDroid before starting remote jobs.\n".getBytes("UTF-8"));
            return 77;
        }
        if (engine.demo && action.startsWith("guest-"))
            throw new IOException("Guest control is unavailable in simulation");
        switch (action) {
            case "guest-status":
                out.write(("firmwarePresent="+Kernel.hasFirmware(getContext())+"\n"+
                        "guestState="+(Kernel.panelAnswers(getContext()) ? "running" : "stopped")+"\n"+
                        "xcodebuildPresent="+new File(engine.root,BuildEngine.TOOL).isFile()+"\n")
                        .getBytes("UTF-8"));
                return 0;
            case "guest-diagnostics":
                if (engine.demo) throw new IOException("Guest diagnostics are unavailable in simulation");
                File macHome=Device.MAC.home(getContext());
                out.write(("firmwarePresent="+Kernel.hasFirmware(getContext())+"\n"+
                        "guestState="+(Kernel.panelAnswers(getContext()) ? "running" : "stopped")+"\n"+
                        "xcodebuildPresent="+new File(macHome,BuildEngine.TOOL).isFile()+"\n"+
                        "cpuRenderingSelected="+Gpu.cpuChosen(getContext())+"\n")
                        .getBytes("UTF-8"));
                writeGuestLogTail(out,new File(macHome,"gpu-probe.log"),32768);
                writeGuestLogTail(out,new File(macHome,"gpu-host.log"),65536);
                writeGuestLogTail(out,new File(macHome,"ikernel.log"),65536);
                return 0;
            case "guest-gpu-enable":
                if (engine.demo) throw new IOException("Guest GPU control is unavailable in simulation");
                Gpu.chooseCpu(getContext(),false);
                Gpu.DriverMode.TURNIP.save(getContext());
                out.write("CPU rendering disabled; Turnip selected for the next guest start.\n".getBytes("UTF-8"));
                return 0;
            case "guest-start":
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                if (!Kernel.hasFirmware(getContext())) throw new IOException("macOS firmware is not installed");
                guestControl.execute(() -> {
                    Kernel.State state=Kernel.boot(getContext().getApplicationContext());
                    android.util.Log.i("MacDroid","remote guest start completed: "+state);
                });
                out.write("macOS guest start requested\n".getBytes("UTF-8"));
                return 0;
            case "guest-restart":
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                if (!Kernel.hasFirmware(getContext())) throw new IOException("macOS firmware is not installed");
                guestControl.execute(() -> {
                    Context app=getContext().getApplicationContext();
                    Kernel.restart(app);
                    Kernel.boot(app);
                });
                out.write("macOS guest restart requested\n".getBytes("UTF-8"));
                return 0;
            case "guest-stop":
                if (engine.demo) throw new IOException("Guest control is unavailable in simulation");
                guestControl.execute(Kernel::shutdown);
                out.write("macOS guest stop requested\n".getBytes("UTF-8"));
                return 0;
            case "server-status":
                JSONObject server = new JSONObject();
                server.put("mode",serverMode() ? "xcode_server" : "mac_vm");
                server.put("network",NetworkBuildService.isRunning(getContext()));
                server.put("interactiveGuest",Kernel.panelAnswers(getContext()) ? "running" : "stopped");
                server.put("macOSRoot",new File(engine.root,"sbin/launchd").isFile());
                server.put("xcodebuild",new File(engine.root,BuildEngine.TOOL).isFile());
                server.put("activeBuilds",engine.activeTasks());
                out.write(server.toString().getBytes("UTF-8"));
                return 0;
            case "server-start":
                if (engine.demo) throw new IOException("Server control is unavailable in simulation");
                if (!Kernel.hasFirmware(getContext())) throw new IOException("macOS firmware is not installed");
                if (android.os.Build.VERSION.SDK_INT>=36 &&
                        getContext().checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")!=
                                android.content.pm.PackageManager.PERMISSION_GRANTED)
                    throw new IOException("Grant MacDroid Local network access once in the app before starting the server from the Mac");
                String pairing=startNetworkAndGetPairingInfo();
                out.write(("XcodeServer started; headless build workers start on demand\n"+pairing+"\n")
                        .getBytes("UTF-8"));
                return 0;
            case "server-stop":
                if (engine.demo) throw new IOException("Server control is unavailable in simulation");
                Context app=getContext().getApplicationContext();
                guestControl.execute(() -> {
                    real.cancelAll();
                    Kernel.shutdown();
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                            () -> NetworkBuildService.stop(app),2000);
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
                state.put("loader",engine.loader.isFile());
                state.put("macOS",new File(engine.root,"sbin/launchd").isFile());
                state.put("xcodebuild",new File(engine.root,BuildEngine.TOOL).isFile());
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
                Process tar = new ProcessBuilder("/system/bin/tar","-czf","-",".").directory(folder).start();
                try (InputStream input = tar.getInputStream()) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n=input.read(buf)) != -1) out.write(buf,0,n);
                    return tar.waitFor();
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

    @Override public String getType(Uri uri) { return "application/octet-stream"; }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String order) { return null; }
    @Override public Uri insert(Uri u,ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u,String s,String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u,ContentValues v,String s,String[] args) { throw new UnsupportedOperationException(); }
}
