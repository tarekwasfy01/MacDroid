# Copyright (c) 2026 Tarek Wasfy
from pathlib import Path
import shutil
import sys
import re
import os
import tarfile
repo_root = Path(sys.argv[1]).resolve()
app = Path('app')
src = app/'src/dev/idroid/panel'
authored = repo_root/'app/src/main/java/dev/macdroid/s21'
runtime = app/'libs/runtime'
runtime.mkdir(parents=True,exist_ok=True)
xz = repo_root/'upstream/xz-java/xz-1.10.jar'
import hashlib
assert hashlib.sha256(xz.read_bytes()).hexdigest() == '95c63c1a55b22dd6453890a419cc1a640f790bbf7d8ae82db1e30aefefb08888'
shutil.copy(xz,runtime)
shutil.copy(authored/'HomeActivity.java',src)
shutil.copy(authored/'MacDroidPanelControl.java',src)
shutil.copy(authored/'IosGuestRuntimeService.java',src)
shutil.copy(authored/'MacGuestRuntimeService.java',src)
license_asset = app/'assets/third_party_licenses/xcodes-MIT.txt'
license_asset.parent.mkdir(parents=True, exist_ok=True)
shutil.copy(repo_root/'THIRD_PARTY_LICENSES/xcodes-MIT.txt',license_asset)
shutil.copy(repo_root/'app/assets/xcodes-patched-arm64.zip',app/'assets/xcodes-patched-arm64.zip')
shutil.copy(repo_root/'build/local-mcp/workspace-mcp-darwin-arm64',app/'assets/workspace-mcp-darwin-arm64')
for name in ['start-desktop-mcp.sh', 'dev.macdroid.desktop-mcp.plist']:
    shutil.copy(repo_root/'tools/remote-desktop'/name,app/'assets')
remote_desktop = app/'assets/remote-desktop'
remote_desktop.mkdir(exist_ok=True)
for name in ['guest.sh', 'input.swift']:
    shutil.copy(repo_root/'tools/remote-desktop'/name,remote_desktop)
shutil.copy(repo_root/'build/guest-worker/guest-worker-darwin-arm64',app/'assets/guest-worker-darwin-arm64')
shutil.copy(repo_root/'tools/guest-worker/install-metal.py',app/'assets/install-metal.py')
shutil.copy(repo_root/'build/deps/7zip/7zz',app/'assets/7zz')
shutil.copy(repo_root/'THIRD_PARTY_LICENSES/7zip-License.txt',app/'assets/third_party_licenses/7zip-License.txt')
shutil.copy(repo_root/'upstream/local-workspace-mcp/LICENSE',app/'assets/third_party_licenses/local-workspace-mcp-MIT.txt')
diagnostics = app/'assets/diagnostics'
diagnostics.mkdir(parents=True,exist_ok=True)
shutil.copy(repo_root/'tools/guest-probes/fsevents.c',diagnostics)
shutil.copy(repo_root/'tools/guest-probes/check-fsevents.sh',diagnostics/'check.sh')

def change(path, old, new):
    data = path.read_text()
    assert old in data,old
    path.write_text(data.replace(old,new))
# Keep the Android iOS panel in the Android user's chosen rotation mode. In
# particular, Android's rotation lock must win over the guest's "unlocked"
# flag; FULL_SENSOR ignores that lock and made a portrait Poco show landscape.
orientation_state = src/'OrientationLockSyncState.java'
change(orientation_state,
       '''        if (!effectiveLocked) {
            return androidLocked ? MODE_UNLOCKED_OVERRIDE : MODE_FOLLOW_ANDROID;
        }''',
       '''        if (!effectiveLocked) {
            return MODE_FOLLOW_ANDROID;
        }''')
change(src/'PanelLink.java','socket = s;\n                    output = out;',
       'socket = s;\n                    output = out;\n                    MacDroidPanelControl.connected(this);')
change(src/'PanelLink.java','socket = null;\n                    output = null;',
       'MacDroidPanelControl.disconnected(this);\n                    IosGuestControl.disconnected(this);\n                    socket = null;\n                    output = null;')
# The upstream native relay has one shared socket. Reserve it for the Mac.
# iOS keeps GPU rendering and presents scanout from its own panel socket.
change(src/'PanelLink.java',
       'if (DisplayLink.LOADED) packet(NO_PICTURES)',
       'if (panelDevice == Device.MAC && DisplayLink.LOADED) packet(NO_PICTURES)')
change(src/'Gpu.java',
       'if (a.probe != Probe.SERVICES) Collections.addAll(cmd, "--display", libs + "/libidroidrelay.so");',
       'if (device == Device.MAC && a.probe != Probe.SERVICES) Collections.addAll(cmd, "--display", libs + "/libidroidrelay.so");')
change(src/'PanelView.java', '    private final boolean mac;',
       '    private final boolean mac;\n    boolean usesNativeDisplay() { return mac; }')
change(src/'DisplayLink.java', '''        if (!LOADED || (surface == null && owner != view)) return;
        owner = surface == null ? null : view;''', '''        if (!LOADED || !view.usesNativeDisplay() || (surface == null && owner != view)) return;
        owner = surface == null ? null : view;''')
change(src/'PanelView.java', 'hostSize = DisplayLink.frameSize();',
       'hostSize = mac ? DisplayLink.frameSize() : 0;')
change(src/'DisplayLink.java',
       'return LOADED ? frameSizeNative() : 0;',
       'return owner == null ? 0 : frameSizeNative();')
change(src/'DisplayLink.java',
       'return LOADED ? frameCount() : 0;',
       'return owner == null ? 0 : frameCount();')
change(src/'Device.java','d = PHONE;', 'd = MAC;')
# Preserve saved enum names while raising the effective local display caps.
change(src/'Device.java', '''        W1920(1920),
        W1600(1600),
        W1440(1440),
        W1280(1280);''', '''        W1920(2240),
        W1600(1920),
        W1440(1600),
        W1280(1440);''')
change(src/'Device.java', '''    private static volatile Device current;

    private static File choice(Context c) {''', '''    private static volatile Device current;
    private static volatile Device runtimeOverride;

    static void useRuntime(Device device) {
        runtimeOverride = device;
        current = device;
    }

    static Device runtimeOverride() { return runtimeOverride; }

    private static File choice(Context c) {''')
change(src/'Device.java', '''    static Device current(Context c) {
        Device d = current;''', '''    static Device current(Context c) {
        Device runtime = runtimeOverride;
        if (runtime != null) return runtime;
        if (c instanceof MainActivity) {
            Device panel = ((MainActivity) c).panelDevice();
            if (panel != null) return panel;
        }
        // Other Android processes can change the persisted selection.
        Device d = null;''')
change(src/'Device.java',
       'if (d == PHONE) Files.deleteIfExists(choice(c).toPath());\n            else Files.write',
       'Files.write')
change(src/'Device.java', '''Files.write(choice(c).toPath(), d.model.getBytes(StandardCharsets.UTF_8));''',
       '''java.nio.file.Path temporary = Files.createTempFile(c.getFilesDir().toPath(), "device-", ".tmp");
            try {
                Files.write(temporary, d.model.getBytes(StandardCharsets.UTF_8));
                Files.move(temporary, choice(c).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(temporary); }''')
change(src/'Device.java', '''    static void select(Context c, Device d) {
        try {''', '''    static void select(Context c, Device d) {
        if (runtimeOverride != null) return;
        try {''')
device_source = (src/'Device.java').read_text()
device_source, device_lists = re.subn(
    r'return new Device\[\] \{[^}]+\};',
    'return new Device[] {MAC, PHONE};',
    device_source,
    count=1,
)
assert device_lists == 1, 'Could not restrict the guest picker to macOS and iOS'
(src/'Device.java').write_text(device_source)

# Scope runtime cleanup to the selected guest's root and GPU working directory.
# This is the first prerequisite for a second runtime process: switching or
# recovering one guest must never signal the other guest's ikernel/GPU workers.
change(src/'Kernel.java', '''            killAll();  // what is left of a boot that no longer serves the panel''',
       '''            killAll(home(c));  // only stale workers belonging to this guest root''')
change(src/'Kernel.java', '''        killAll();
        stats = null;''', '''        killAll(home(c));
        stats = null;''')
change(src/'Kernel.java', '''        shutdown();
    }

    /**
     * Does a system serve the panel link?''', '''        shutdown();
        killAll(null);  // explicit application-wide shutdown still ends every guest
    }

    /**
     * Does a system serve the panel link?''')
change(src/'Kernel.java', '''    private static void killAll() {
        closeVideo();''', '''    private static void killAll(File home) {
        closeVideo();''')
change(src/'Kernel.java', '''            ++mine;
            try {
                String exe = exePath(Os.readlink("/proc/" + pid + "/exe"));''', '''            ++mine;
            try {
                String exe = exePath(Os.readlink("/proc/" + pid + "/exe"));
                if (home != null && !belongsToGuest(pid, exe, home)) continue;''')
# A null root is reserved for the explicit shutdown-all path above. Loader
# ownership is recorded by --root; GPU helpers inherit files/<guest>/gpu as cwd.
change(src/'Kernel.java', '''    /** Strips Linux's unlinked-binary suffix so upgraded-APK orphans still match by basename. */''', '''    private static boolean belongsToGuest(int pid, String exe, File home) {
        String root = new File(home, "root").getAbsolutePath();
        if (exe.endsWith("/libikernel.so")) {
            try {
                String command = new String(java.nio.file.Files.readAllBytes(
                        new File("/proc/" + pid + "/cmdline").toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                String[] args = command.split("\\\\u0000", -1);
                for (int i = 0; i + 1 < args.length; i++)
                    if ("--root".equals(args[i])) return root.equals(args[i + 1]);
            } catch (IOException ignored) { }
            return false;
        }
        boolean gpu = false;
        if (exe.endsWith("/" + Gpu.HOST)) gpu = true;
        else for (String program : Gpu.PROGRAMS) if (exe.endsWith("/" + program)) { gpu = true; break; }
        if (!gpu) return false;
        try {
            String cwd = Os.readlink("/proc/" + pid + "/cwd");
            return new File(cwd).getCanonicalFile().equals(new File(home, "gpu").getCanonicalFile());
        } catch (ErrnoException | IOException ignored) { return false; }
    }

    /** Strips Linux's unlinked-binary suffix so upgraded-APK orphans still match by basename. */''')
# Each runtime service pins Device.current() to its own guest and owns only that root.
change(src/'Kernel.java', '''    static boolean panelAnswers(Context c) {
        File path = PanelLink.socketPath(c);''', '''    static boolean panelAnswers(Context c) { return panelAnswers(c, Device.current(c)); }

    static boolean panelAnswers(Context c, Device device) {
        File path = new File(device.home(c), "panel.sock");''')
change(src/'Kernel.java', '''    private static Process process;  // the first ikernel process (launchd), if this app process started it''', '''    private static Process process;  // launchd owned by this Android process
    private static volatile Device ownedDevice;
    private static volatile Context processContext;''')
change(src/'Kernel.java', '''    static boolean gpuRequired() {
        return gpuRequired;
    }''', '''    static boolean gpuRequired() {
        if (!IosGuestRuntimeService.dedicatedProcess() && processContext != null)
            return processContext.getSharedPreferences("guest_runtime", Context.MODE_PRIVATE)
                    .getBoolean(Device.current(processContext).model + "_gpu_required", false);
        return gpuRequired;
    }''')
change(src/'Kernel.java', '''    static synchronized State boot(Context c) {
        if (shuttingDown) return State.FAILED;
        return boot(c, false);''', '''    static synchronized State boot(Context c) {
        processContext = c.getApplicationContext();
        if (shuttingDown) return State.FAILED;
        if (!IosGuestRuntimeService.dedicatedProcess())
            return IosGuestRuntimeService.bootAndWait(c, Device.current(c), false);
        return boot(c, false);''')
change(src/'Kernel.java', '''    static synchronized boolean needsSetup(Context c) {
        if (shuttingDown) return false;''', '''    static synchronized boolean needsSetup(Context c) {
        if (!IosGuestRuntimeService.dedicatedProcess()) return Setup.needed(c);
        if (shuttingDown) return false;''')
change(src/'Kernel.java', '''    static synchronized State safeBoot(Context c) throws IOException {
        if (shuttingDown) return State.FAILED;''', '''    static synchronized State safeBoot(Context c) throws IOException {
        processContext = c.getApplicationContext();
        if (shuttingDown) return State.FAILED;
        if (!IosGuestRuntimeService.dedicatedProcess()) {
            State state = IosGuestRuntimeService.bootAndWait(c, Device.PHONE, true);
            if (state != State.RUNNING) throw new IOException(c.getString(R.string.safe_setup));
            return state;
        }''')
change(src/'Kernel.java', '''        if (process != null && process.isAlive()) {
            if (Device.current(c).wifiBridge()) WifiLink.start(c);''', '''        if (process != null && process.isAlive()) {
            if (ownedDevice == null) ownedDevice = Device.current(c);
            if (Device.current(c).wifiBridge()) WifiLink.start(c);''')
change(src/'Kernel.java', '''        if (process == null && panelAnswers(c)) {
            Device current = Device.current(c);''', '''        if (process == null && panelAnswers(c)) {
            Device current = Device.current(c);
            ownedDevice = current;''')
change(src/'Kernel.java', '''            process = new ProcessBuilder(cmd)
                    .directory(home)
                    .redirectErrorStream(true)
                    .redirectOutput(new File(home, "ikernel.log"))
                    .start();''', '''            process = new ProcessBuilder(cmd)
                    .directory(home)
                    .redirectErrorStream(true)
                    .redirectOutput(new File(home, "ikernel.log"))
                    .start();
            ownedDevice = device;''')
# Process supervision must remain guest-scoped as well. A reattached Mac kernel
# cannot use the iOS guest's oldest PID as its liveness signal, and one guest's
# child count must not hide phantom-process trimming of the other.
change(src/'Kernel.java', '''watchReattached(c.getApplicationContext(), new File(home(c), "ikernel.reboot"), reattachBoot);''',
       '''watchReattached(c.getApplicationContext(), new File(home(c), "ikernel.reboot"), reattachBoot, current);''')
change(src/'Kernel.java', '''private static long[] findInitialIkernelIdentity() {''',
       '''private static long[] findInitialIkernelIdentity(File home) {''')
change(src/'Kernel.java', '''if (!exePath(Os.readlink(f + "/exe")).endsWith("/libikernel.so")) continue;''',
       '''String exe = exePath(Os.readlink(f + "/exe"));
                if (!exe.endsWith("/libikernel.so") || !belongsToGuest(pid, exe, home)) continue;''')
change(src/'Kernel.java', '''private static boolean initialIkernelAlive(int pid, long startTime) {''',
       '''private static boolean initialIkernelAlive(int pid, long startTime, File home) {''')
change(src/'Kernel.java', '''return exePath(Os.readlink("/proc/" + pid + "/exe")).endsWith("/libikernel.so");''',
       '''String exe = exePath(Os.readlink("/proc/" + pid + "/exe"));
            return exe.endsWith("/libikernel.so") && belongsToGuest(pid, exe, home);''')
change(src/'Kernel.java', '''private static void watchReattached(Context app, File marker, int boot) {
        final long[] identity = findInitialIkernelIdentity();''',
       '''private static void watchReattached(Context app, File marker, int boot, Device device) {
        File guestHome = device.home(app);
        final long[] identity = findInitialIkernelIdentity(guestHome);''')
change(src/'Kernel.java', '''if (initialIkernelAlive((int) identity[0], identity[1])) continue;''',
       '''if (initialIkernelAlive((int) identity[0], identity[1], guestHome)) continue;''')
change(src/'Kernel.java', '''loss.ended(panelAnswers(app), android.os.SystemClock.elapsedRealtime(), marker)''',
       '''loss.ended(panelAnswers(app, device), android.os.SystemClock.elapsedRealtime(), marker)''')
change(src/'Kernel.java', '''int surviving = countOwnProcesses();''', '''int surviving = countOwnProcesses(home(c));''')
change(src/'Kernel.java', '''private static int countOwnProcesses() {''', '''private static int countOwnProcesses(File home) {''')
change(src/'Kernel.java', '''if (isManagedProgram(exe)) ++count;''',
       '''if (isManagedProgram(exe) && belongsToGuest(pid, exe, home)) ++count;''')
change(src/'Kernel.java', '''if (Os.stat(f.getPath()).st_uid == android.os.Process.myUid()
                            && exePath(Os.readlink(f + "/exe")).endsWith("/libikernel.so")) {
                        alive = true;
                        break;
                    }''',
       '''if (Os.stat(f.getPath()).st_uid == android.os.Process.myUid()) {
                        String exe = exePath(Os.readlink(f + "/exe"));
                        if (exe.endsWith("/libikernel.so") && belongsToGuest(
                                Integer.parseInt(f.getName()), exe, home(c))) {
                            alive = true;
                            break;
                        }
                    }''')
change(src/'Kernel.java', '''    static synchronized void switchTo(Context c, Device d) {
        synchronized (bootLock)''', '''    static synchronized void switchTo(Context c, Device d) {
        if (!IosGuestRuntimeService.dedicatedProcess()) {
            Device previous = Device.current(c);
            Device.select(c, d);
            if (previous == d) IosGuestRuntimeService.restart(c, d);
            else if (d.installed(c)) IosGuestRuntimeService.start(c, d);
            return; // the other guest remains alive under its own Android process
        }
        synchronized (bootLock)''')
change(src/'Kernel.java', '''    static synchronized void offline(Context c) throws IOException {
        switchTo(c, Device.PHONE);''', '''    static synchronized void offline(Context c) throws IOException {
        if (!IosGuestRuntimeService.dedicatedProcess()) {
            if (!IosGuestRuntimeService.stopAndWait(c, Device.PHONE))
                throw new IOException("Could not stop the iOS guest");
            return;
        }
        switchTo(c, Device.PHONE);''')
change(src/'Kernel.java', '''        AndroidFolder.stop(d);
        if (d == Device.current(c)) {''', '''        AndroidFolder.stop(d);
        if (!IosGuestRuntimeService.dedicatedProcess()) {
            if (d.installed(c) && !IosGuestRuntimeService.stopAndWait(c, d)) return false;
        } else if (d == Device.current(c)) {''')
change(src/'Kernel.java', '''        process = null;
        activeMacPanelSpec = null;
        saveMacPanelSpec(c, null);''', '''        process = null;
        ownedDevice = null;
        activeMacPanelSpec = null;
        saveMacPanelSpec(c, null);''')
change(src/'Kernel.java', '''    static synchronized void shutdown() {
        BackgroundService.stop();''', '''    static synchronized void shutdown() {
        Context c = processContext;
        if (!IosGuestRuntimeService.dedicatedProcess()) {
            if (c != null) IosGuestRuntimeService.stop(c, Device.current(c));
            return;
        }
        BackgroundService.stop();''')
change(src/'Kernel.java', '''        TorchLink.turnOff();
        killAll(home(c));
        stats = null;
        process = null;''', '''        TorchLink.turnOff();
        Device target = ownedDevice != null ? ownedDevice : Device.current(c);
        killAll(target.home(c));
        stats = null;
        process = null;
        ownedDevice = null;''')
change(src/'Kernel.java', '''    static synchronized void restart(Context c) {
        synchronized (bootLock)''', '''    static synchronized void restart(Context c) {
        if (!IosGuestRuntimeService.dedicatedProcess()) {
            IosGuestRuntimeService.restart(c, Device.current(c));
            return;
        }
        synchronized (bootLock)''')
change(src/'Kernel.java', '''    static synchronized void restartPhone(Context c) {
        if (Device.current(c) != Device.PHONE || !hasFirmware(c)) return;''', '''    static synchronized void restartPhone(Context c) {
        if (Device.current(c) != Device.PHONE || !hasFirmware(c)) return;
        if (!IosGuestRuntimeService.dedicatedProcess()) { IosGuestRuntimeService.restart(c, Device.PHONE); return; }''')
change(src/'Kernel.java', '''    static boolean started() {
        return process != null;
    }''', '''    static boolean started() {
        if (!IosGuestRuntimeService.dedicatedProcess())
            return processContext != null && panelAnswers(processContext);
        return process != null;
    }''')
change(src/'Kernel.java', '''    static boolean ended() {
        Process p = process;''', '''    static boolean ended() {
        if (!IosGuestRuntimeService.dedicatedProcess()) return false;
        Process p = process;''')
change(src/'Kernel.java', '''    static synchronized void shutdownAll() {
        shuttingDown = true;''', '''    static synchronized void shutdownAll(Context c) {
        if (!IosGuestRuntimeService.dedicatedProcess()) {
            IosGuestRuntimeService.stop(c, Device.PHONE);
            IosGuestRuntimeService.stop(c, Device.MAC);
        }
        shuttingDown = true;''')
change(src/'SettingsActivity.java', 'Kernel.shutdownAll();', 'Kernel.shutdownAll(this);')
# A local IPSW is read from its descriptor. Partial online downloads do not
# prevent choosing it, and the explicit storage override applies to this route.
change(src/'SetupActivity.java', '''if (!DownloadService.running() && !FirmwareDownload.downloaded(this)
                && FirmwareDownload.have(this) == 0 && Setup.storageOkLocal(this)) {''',
       '''if (!DownloadService.running() && !DownloadService.installing()
                && !Kernel.hasFirmware(this) && (Device.current(this) == Device.PHONE ||
                (!FirmwareDownload.downloaded(this) && FirmwareDownload.have(this) == 0 && Setup.storageOkLocal(this)))) {''')
change(src/'SetupActivity.java', '''                && !FirmwareDownload.downloaded(this) && FirmwareDownload.have(this) == 0
                && Setup.storageOkLocal(this)) {
            DownloadService.startLocal(this, data.getData());''',
       '''                && !DownloadService.installing()
                && (Device.current(this) == Device.PHONE ||
                (!FirmwareDownload.downloaded(this) && FirmwareDownload.have(this) == 0 && Setup.storageOkLocal(this)))) {
            if (Device.current(this) == Device.PHONE && !Setup.storageOkLocal(this)) {
                new android.app.AlertDialog.Builder(this).setTitle("Install iOS with current storage?")
                        .setMessage("MacDroid will read the selected IPSW directly. The extracted iOS system still needs free internal storage.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Install", (dialog, which) -> {
                            if (!DownloadService.running() && !DownloadService.installing() && !Kernel.hasFirmware(this))
                                DownloadService.startLocal(this, data.getData());
                            main.postDelayed(this::render, 100);
                        }).show();
                return;
            }
            DownloadService.startLocal(this, data.getData());''')
# Let the user explicitly continue when the iOS installer’s conservative
# install-space estimate is larger than Android’s current free space. The
# existing upstream marker is checked again by download and extraction stages;
# this changes no free-space reporting and lets real ENOSPC failures surface.
change(src/'SetupActivity.java', '''        boolean storage = Setup.storageOk(this), storageLocal = Setup.storageOkLocal(this);
        ok &= storageLocal;
        String free = Setup.bytes(Setup.freeStorage(this));
        item(R.string.device_storage, Kernel.hasFirmware(this) ? getString(R.string.device_storage_installed, free)
                : storage ? getString(R.string.device_storage_ok, free)
                : storageLocal ? getString(R.string.device_storage_local, free, Setup.bytes(Setup.storageNeeded(this)))
                : getString(R.string.device_storage_low, free, Setup.bytes(Setup.storageNeededLocal(this))),
                storage ? GREEN : storageLocal ? AMBER : RED);
        offerCleanup();''', '''        boolean storageOverride = new java.io.File(Kernel.home(this), "setup-ignore-space").isFile();
        boolean storage = Setup.storageOk(this), storageLocal = Setup.storageOkLocal(this);
        ok &= storageLocal;
        String free = Setup.bytes(Setup.freeStorage(this));
        String storageText = storageOverride && !Kernel.hasFirmware(this)
                ? "Using current storage: " + free + " free; installer estimates "
                        + Setup.bytes(Setup.storageNeededLocal(this)) + " for installation."
                : Kernel.hasFirmware(this) ? getString(R.string.device_storage_installed, free)
                : storage ? getString(R.string.device_storage_ok, free)
                : storageLocal ? getString(R.string.device_storage_local, free, Setup.bytes(Setup.storageNeeded(this)))
                : getString(R.string.device_storage_low, free, Setup.bytes(Setup.storageNeededLocal(this)));
        item(R.string.device_storage, storageText, storageOverride ? AMBER : storage ? GREEN : storageLocal ? AMBER : RED);
        offerCleanup();
        if (!storageLocal && missing == null && kernel) {
            button(body, "Continue with current storage", v -> new android.app.AlertDialog.Builder(this)
                    .setTitle("Continue with current storage?")
                    .setMessage("The installer estimates " + Setup.bytes(Setup.storageNeededLocal(this))
                            + " free for installation, but Android currently reports " + free + ". "
                            + "The download can pause and resume if storage fills. Installation may fail and need more space; "
                            + "free space will not be fabricated or reserved. Continue anyway?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Continue", (dialog, which) -> {
                        try {
                            new java.io.File(Kernel.home(this), "setup-ignore-space").createNewFile();
                            render();
                        } catch (java.io.IOException error) {
                            android.widget.Toast.makeText(this, "Could not save this choice", android.widget.Toast.LENGTH_LONG).show();
                        }
                    }).show());
        }''')
manifest = app/'AndroidManifest.xml'
change(manifest,'<application', '<application android:networkSecurityConfig="@xml/macdroid_network_security"')
network=app/'res/xml/macdroid_network_security.xml'
network.write_text('''<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="false" />
    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="false">127.0.0.1</domain>
    </domain-config>
</network-security-config>
''')
change(manifest,'android:label="iDroid"','android:label="MacDroid - XcodeServer"')
change(manifest,'@mipmap/ic_launcher','@drawable/macdroid')
for suffix in ['logs','files','privilege','settings','shizuku']:
    change(manifest,'dev.idroid.panel.'+suffix,'dev.macdroid.s21.'+suffix)
for name in ['LogProvider','IosFiles','PrivilegeBinderProvider']:
    change(src/(name+'.java'),'AUTHORITY = "dev.idroid.panel.', 'AUTHORITY = "dev.macdroid.s21.')
change(app/'res/xml/shortcuts.xml','targetPackage="dev.idroid.panel"','targetPackage="dev.macdroid.s21"')
data=manifest.read_text()
start=data.index('            <intent-filter>')
end=data.index('        </activity>',start)
launcher=data[start:end]
data=data[:start]+data[end:]
manifest.write_text(data.replace('        <activity\n            android:name=".MainActivity"', '''        <activity android:name=".HomeActivity" android:exported="true" android:theme="@style/Theme.Idroid">
'''+launcher+'''        </activity>
        <activity
            android:name=".MainActivity"'''))
shutil.copy(repo_root/'tools/android/macdroid.xml',app/'res/drawable')
adaptive = app/'res/drawable-v26'
adaptive.mkdir(exist_ok=True)
(adaptive/'launcher_macdroid.xml').write_text("""<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@android:color/black"/>
    <foreground android:drawable="@drawable/macdroid"/>
</adaptive-icon>""")
change(manifest,'@drawable/macdroid','@drawable/launcher_macdroid')
for name in ['BuildProvider.java','BuildEngine.java','DemoTools.java','GuestTerminalActivity.java','XipExpander.java','CpioExtractor.java','LocalMcpService.java','GuestRestartGuard.java','GuestDiagnostics.java','GuestBuildWorker.java','MetalAssets.java','MirrorcordHost.java']:
    shutil.copy(authored/name,src)
shutil.copy(authored/'IosGuestControl.java',src)
change(src/'IosFiles.java','private static final String FILES = "files", MOBILE = "mobile";',
       'private static final String FILES = "files", MOBILE = "mobile", SYSTEM = "system";')
change(src/'IosFiles.java','''        if (FILES.equals(kind)) return localStorage(getContext(), d);
        if (MOBILE.equals(kind)) return mobile(getContext(), d);''', '''        if (FILES.equals(kind)) return localStorage(getContext(), d);
        if (MOBILE.equals(kind)) return mobile(getContext(), d);
        if (SYSTEM.equals(kind)) return new File(d.home(getContext()), "root");''')
change(src/'IosFiles.java','''            File files = localStorage(ctx, d);
            if (files != null) addRoot(c, d, FILES, R.string.files_root_files, R.string.files_root_files_summary, files);
            addRoot(c, d, MOBILE, R.string.files_root_mobile, R.string.files_root_mobile_summary, mobile(ctx, d));''', '''            File system = new File(d.home(ctx), "root");
            addRoot(c, d, SYSTEM, R.string.files_root_system, R.string.files_root_system_summary, system);
            File files = localStorage(ctx, d);
            if (files != null) addRoot(c, d, FILES, R.string.files_root_files, R.string.files_root_files_summary, files);
            addRoot(c, d, MOBILE, R.string.files_root_mobile, R.string.files_root_mobile_summary, mobile(ctx, d));''')
change(src/'IosFiles.java','''                Device d = iosDevice(root);
                name = (d != null ? d : Device.PHONE).words(text.getString(
                        root.endsWith("." + FILES) ? R.string.files_root_files : R.string.files_root_mobile)).toString();''', '''                Device d = iosDevice(root);
                int label = root.endsWith("." + FILES) ? R.string.files_root_files
                        : root.endsWith("." + SYSTEM) ? R.string.files_root_system : R.string.files_root_mobile;
                name = (d != null ? d : Device.PHONE).words(text.getString(label)).toString();''')
files_strings=app/'res/values/files.xml'
change(files_strings,'    <string name="files_root_files">On My iPhone</string>', '''    <string name="files_root_system">iOS system root · changes can prevent startup</string>
    <string name="files_root_system_summary">Full iOS guest filesystem; root level access</string>
    <string name="files_root_files">On My iPhone</string>''')
change(src/'Kernel.java', '''        boolean restart = end == End.RESTART;
        Log.i(TAG, "iOS ended itself: " + (restart ? "restart" : "shut down"));''', '''        boolean restart = end == End.RESTART;
        if (restart && !GuestRestartGuard.allow(android.os.SystemClock.elapsedRealtime())) {
            restart = false;
            Log.e(TAG, "Guest automatic restart stopped after repeated rapid restarts");
        }
        Log.i(TAG, "iOS ended itself: " + (restart ? "restart" : "shut down"));''')
shutil.copy(authored/'NetworkBuildService.java',src)
shutil.copy(authored/'WorkflowService.java',src)
shutil.copy(authored/'WorkflowActivity.java',src)
shutil.copy(authored/'WorkflowScheduler.java',src)
# Copyright (c) 2026 Tarek Wasfy
# If macOS cannot start its GPU host, preserve the normal boot by recording
# the explicitly slower CPU path. Do not override a developer GPU request.
change(src/'Kernel.java', '''        boolean cpuDisplay = gpu.isEmpty() || gpu.contains("--gpu-only");
        if (cpuDisplay && !safe && program.isEmpty() && !Gpu.cpuAllowed(c, home)
                && !BootStats.requestsGpu(withProgram(extra))) {''', '''        boolean cpuDisplay = gpu.isEmpty() || gpu.contains("--gpu-only");
        if (device == Device.MAC && cpuDisplay && !safe && program.isEmpty()
                && !Gpu.cpuAllowed(c, home) && !BootStats.requestsGpu(withProgram(extra))) {
            Gpu.chooseCpu(c, true);
            Log.w(TAG, "macOS GPU unavailable; enabling CPU rendering fallback");
        }
        if (cpuDisplay && !safe && program.isEmpty() && !Gpu.cpuAllowed(c, home)
                && !BootStats.requestsGpu(withProgram(extra))) {''')
change(src/'DownloadService.java', '''                        if (!cancelled) installing.run();''', '''                        if (!cancelled && installing.run()) Setup.markDone(this);''')
change(manifest,'<application','<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"/>\n    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED"/>\n    <application')
change(manifest,'</application>', '''    <provider android:name=".BuildProvider" android:authorities="dev.macdroid.s21.build"
            android:exported="true" android:grantUriPermissions="false" android:permission="android.permission.DUMP"/>
    <activity android:name=".GuestTerminalActivity" android:exported="false" android:screenOrientation="unspecified" />
    <service android:name=".NetworkBuildService" android:exported="false" android:foregroundServiceType="connectedDevice"/>
    <service android:name=".WorkflowService" android:exported="false" android:foregroundServiceType="connectedDevice"/>
    <service android:name=".IosGuestRuntimeService" android:exported="false" android:process=":ios_guest" android:foregroundServiceType="connectedDevice"/>
    <service android:name=".MacGuestRuntimeService" android:exported="false" android:process=":mac_guest" android:foregroundServiceType="connectedDevice"/>
    <service android:name=".WorkflowScheduler" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="true"/>
    <activity android:name=".WorkflowActivity" android:exported="false"/>
    </application>''')
for pref in ['KEY','GUEST_KEY']:
    change(src/'AppLanguage.java','getString('+pref+', "")','getString('+pref+', "en-US")')

# Route an explicitly requested remote screenshot and input through the same
# panel link that draws the iOS guest. Frames are copied only for a screenshot.
change(src/'PanelLink.java', '''    PanelLink(Listener listener, android.content.Context context, Gamepad gamepad) {''', '''    private final Device panelDevice;
    boolean iosGuest() { return panelDevice == Device.PHONE; }
    Device guestDevice() { return panelDevice; }
    synchronized File captureSocketPath() { return path; }

    PanelLink(Listener listener, android.content.Context context, Gamepad gamepad, Device device) {''')
change(src/'PanelLink.java', '''        this.context = context;''',
       '''        this.context = context;
        this.panelDevice = device;''')
change(src/'MainActivity.java', '    private boolean mac;', '''    private boolean mac;
    private Device panelGuest;
    Device panelDevice() { return panelGuest; }

    static void openGuest(android.app.Activity activity, Device target) {
        try {
            requestGuestPanel(activity, target);
        } catch (java.io.IOException error) {
            android.widget.Toast.makeText(activity, error.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    static void requestGuestPanel(android.content.Context context, Device target) throws java.io.IOException {
        android.content.Context app = context.getApplicationContext();
        if (!target.installed(app)) throw new java.io.IOException("Install " + target.system + " first");
        if (DownloadService.running() || DownloadService.installing())
            throw new java.io.IOException("Wait for firmware setup to finish before switching guests");
        Device.select(app, target);
        android.content.Intent intent = new android.content.Intent(context, MainActivity.class)
                .putExtra("macdroid.guest", target == Device.MAC ? "macos" : "ios")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (!(context instanceof android.app.Activity)) intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }''')
change(src/'MainActivity.java', '''    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);''', '''    protected void onCreate(Bundle savedInstanceState) {
        String requestedGuest = getIntent().getStringExtra("macdroid.guest");
        panelGuest = "macos".equals(requestedGuest) ? Device.MAC
                : "ios".equals(requestedGuest) ? Device.PHONE : Device.current(getApplicationContext());
        super.onCreate(savedInstanceState);''')
change(src/'MainActivity.java', '''        Device device = Device.current(this);
        tv = device == Device.TV;''', '''        Device device = panelGuest;
        tv = device == Device.TV;''')
change(src/'MainActivity.java', 'new PanelLink(panel, this, gamepad)',
       'new PanelLink(panel, this, gamepad, panelGuest)')
change(src/'PanelLink.java', '''        inputReady = true;''', '''        inputReady = true;
        IosGuestControl.connected(this);''')
change(src/'PanelLink.java', '''        if (!listener.onFrame(width, height, pixels)) releaseFrameBuffer();''', '''        IosGuestControl.onFrame(this, width, height, pixels);
        if (!listener.onFrame(width, height, pixels)) releaseFrameBuffer();''')
change(src/'PanelLink.java', '''            running = false;
            inputReady = false;''', '''            running = false;
            IosGuestControl.disconnected(this);
            inputReady = false;''')

# Mouse buttons must reach the guest even when the keyboard overlay has focus.
# Floating controls share the keyboard button's size and appearance.
change(src/'MainActivity.java', '''        setContentView(root);''', '''        if (device == Device.MAC || device == Device.PHONE) {
            float density = getResources().getDisplayMetrics().density;
            android.widget.TextView switchVm = new android.widget.TextView(this);
            switchVm.setText(mac ? "Start iOS VM" : "Start macOS VM");
            switchVm.setTextSize(13);
            switchVm.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            switchVm.setTextColor(0xfff5f5f7);
            switchVm.setGravity(android.view.Gravity.CENTER);
            android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
            pill.setColor(0x991c1c1e);
            pill.setCornerRadius(20 * density);
            switchVm.setBackground(pill);
            switchVm.setContentDescription("Open " + (mac ? "iOS" : "macOS") + " VM");
            android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
                    Math.round(128 * density), Math.round(40 * density),
                    android.view.Gravity.BOTTOM | android.view.Gravity.END);
            params.rightMargin = Math.round(14 * density);
            params.bottomMargin = Math.round(62 * density);
            root.addView(switchVm, params);
            switchVm.setOnClickListener(v -> {
                Device target = mac ? Device.PHONE : Device.MAC;
                if (!target.installed(this)) {
                    android.widget.Toast.makeText(this, "Install " + target.system + " first", android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                openGuest(this, target);
            });
            if (!mac) {
                android.widget.ImageView shot = new android.widget.ImageView(this);
                shot.setImageResource(android.R.drawable.ic_menu_camera);
                shot.setColorFilter(0xfff5f5f7);
                int inset = Math.round(9 * density);
                shot.setPadding(inset, inset, inset, inset);
                shot.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                android.graphics.drawable.GradientDrawable shotPill = new android.graphics.drawable.GradientDrawable();
                shotPill.setColor(0x991c1c1e);
                shotPill.setCornerRadius(20 * density);
                shot.setBackground(shotPill);
                shot.setContentDescription("Save iOS App Store screenshot to Mac Desktop");
                android.widget.FrameLayout.LayoutParams shotParams = new android.widget.FrameLayout.LayoutParams(
                        Math.round(44 * density), Math.round(40 * density),
                        android.view.Gravity.BOTTOM | android.view.Gravity.END);
                shotParams.rightMargin = Math.round(14 * density);
                shotParams.bottomMargin = Math.round(110 * density);
                root.addView(shot, shotParams);
                shot.setOnClickListener(v -> {
                    shot.setEnabled(false);
                    new Thread(() -> {
                        String message = "Saved to Mac Desktop";
                        try { IosGuestControl.desktopScreenshot(new java.io.ByteArrayOutputStream()); }
                        catch (Exception error) { message = "Screenshot failed: " + error.getMessage(); }
                        final String result = message;
                        runOnUiThread(() -> {
                            shot.setEnabled(true);
                            android.widget.Toast.makeText(this, result, android.widget.Toast.LENGTH_LONG).show();
                        });
                    }).start();
                });
            }
        }
        setContentView(root);''')
# Match each guest's native geometry independently of Android's rotation lock.
change(src/'MainActivity.java', '''? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE''',
       '''? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE''')
change(src/'MainActivity.java', '''            applyRequestedOrientation(orientationLock.initialRequestedOrientation());''',
       '''            applyRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);''')
change(src/'MainActivity.java', '''    private void applyRequestedOrientation(int orientation) {''',
       '''    private void applyRequestedOrientation(int orientation) {
        if (!mac && Device.current(this) == Device.PHONE)
            orientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;''')
# Use the existing iOS 2x display profile to reduce rendered pixels.
change(src/'Kernel.java', '''int quality = prefs.getInt(PhoneDisplay.SCALE, 3);''',
       '''int quality = 2;  // MacDroid performance profile''')
change(src/'Kernel.java', '''int points = prefs.getInt(PhoneDisplay.WIDTH, 390);''',
       '''int points = 360;  // Balanced iOS canvas for improved text readability''')
change(src/'Gpu.java', '''        if (allowed >= 10) Collections.addAll(o, "--refresh", String.valueOf(Math.round(allowed)));''',
       '''        if (device == Device.PHONE) allowed = Math.min(allowed, 30f);
        if (allowed >= 10) Collections.addAll(o, "--refresh", String.valueOf(Math.round(allowed)));''')
change(src/'MainActivity.java', '''        super.onNewIntent(intent);
        if (ACTION_MAC_RESTARTED.equals(intent.getAction()))''', '''        super.onNewIntent(intent);
        String requestedGuest = intent.getStringExtra("macdroid.guest");
        Device requested = "macos".equals(requestedGuest) ? Device.MAC
                : "ios".equals(requestedGuest) ? Device.PHONE : panelGuest;
        if (requested != panelGuest) {
            // recreate() can relaunch with the ActivityRecord's original intent.
            // Start a new instance with the requested guest explicitly instead.
            android.content.Intent fresh = new android.content.Intent(intent);
            fresh.setFlags(0);
            finish();
            startActivity(fresh);
            return;
        }
        if (ACTION_MAC_RESTARTED.equals(intent.getAction()))''')
#
# A panel's asynchronous boot must keep the device captured in onCreate.
# Reading the global selection after a switch can attach an iOS view to
# macOS (or vice versa) while the previous activity is still starting.
change(src/'MainActivity.java', '''        final PanelLink startLink = link;''', '''        final PanelLink startLink = link;
        if (startLink == null) return;
        final Device device = startLink.guestDevice();
        if (startLink.stopped()) return;''')
change(src/'MainActivity.java', '''            synchronized (Kernel.class) {
                if (Kernel.needsSetup(app))''', '''            synchronized (Kernel.class) {
                if (startLink.stopped()) return;
                if (!device.installed(app))''')
change(src/'MainActivity.java', 'Kernel.State state = Kernel.boot(app);',
       'Kernel.State state = IosGuestRuntimeService.bootAndWait(app, device, false);')
change(src/'MainActivity.java', '''            startLink.start(PanelLink.socketPath(app));
            startSound.start(app, AudioLink.socketPath(app));''', '''            if (startLink.stopped()) return;
            startLink.start(new java.io.File(device.home(app), "panel.sock"));
            android.util.Log.i("MacDroid", "Attaching " + device.system + " panel");
            startSound.start(app, new java.io.File(device.home(app), "audio.sock"));''')
change(src/'MainActivity.java', '''    private void backWithoutGesture() {
        if (macControls''', '''    private long macSecondaryButtonAt = -1000;
    private boolean macSecondaryButtonHeld;

    private void backWithoutGesture() {
        if (mac && (macSecondaryButtonHeld
                || android.os.SystemClock.uptimeMillis() - macSecondaryButtonAt < 400)) return;
        if (macControls''')
change(src/'MainActivity.java', '''                && (e.isFromSource(InputDevice.SOURCE_MOUSE) || e.isFromSource(InputDevice.SOURCE_TOUCHPAD))) {
            return true;
        }''', '''                && (e.isFromSource(InputDevice.SOURCE_MOUSE) || e.isFromSource(InputDevice.SOURCE_TOUCHPAD)
                    || e.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) || e.getScanCode() == 273)) {
            return true;
        }''')
change(src/'MainActivity.java', '''    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {''', '''    private boolean routeMacSecondaryButton(android.view.MotionEvent e) {
        if (!mac || panel == null || !PanelView.isMouseEvent(e)) return false;
        int action = e.getActionMasked();
        int secondary = android.view.MotionEvent.BUTTON_SECONDARY;
        boolean secondaryEvent = ((e.getButtonState() | e.getActionButton()) & secondary) != 0;
        if (!secondaryEvent && !macSecondaryButtonHeld) return false;
        if (secondaryEvent) {
            macSecondaryButtonAt = android.os.SystemClock.uptimeMillis();
            if (action == android.view.MotionEvent.ACTION_BUTTON_RELEASE
                    || action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                macSecondaryButtonHeld = false;
            } else {
                macSecondaryButtonHeld = true;
            }
        } else if (action == android.view.MotionEvent.ACTION_UP
                || action == android.view.MotionEvent.ACTION_CANCEL) {
            macSecondaryButtonAt = android.os.SystemClock.uptimeMillis();
            macSecondaryButtonHeld = false;
        }
        return panel.handleMouseEvent(e, panel.getWidth(), panel.getHeight(), false);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (routeMacSecondaryButton(e)) return true;''')
change(src/'MainActivity.java', '''    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {''',
       '''    public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) {
        if (routeMacSecondaryButton(e)) return true;''')
change(src/'MainActivity.java', '''    private void backUnseen() {
        if (tv''', '''    private void backUnseen() {
        if (mac && (macSecondaryButtonHeld
                || android.os.SystemClock.uptimeMillis() - macSecondaryButtonAt < 400)) return;
        if (tv''')
change(src/'PanelView.java', '''        if ((s & MotionEvent.BUTTON_SECONDARY) != 0) mask |= 2;''',
       '''        if (e.getActionButton() == MotionEvent.BUTTON_SECONDARY) {
            if (e.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS) s |= MotionEvent.BUTTON_SECONDARY;
            if (e.getActionMasked() == MotionEvent.ACTION_BUTTON_RELEASE) s &= ~MotionEvent.BUTTON_SECONDARY;
        }
        if ((s & MotionEvent.BUTTON_SECONDARY) != 0) mask |= 2;''')

# Keep Android's IME detached from the Mac panel unless the keyboard button opens it.
change(src/'MainActivity.java', '''        } else {
            // Physical keys must reach dispatchKeyEvent before an Android IME.''', '''        } else if (device == Device.PHONE) {
            // Reuse the HID keyboard overlay for the iOS panel. Keep the IME closed
            // until the user explicitly opens it with the keyboard button.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            android.widget.FrameLayout iosRoot = new android.widget.FrameLayout(this);
            iosRoot.addView(Build.VERSION.SDK_INT >= 30 ? aboveNavigationBar(panel) : panel);
            macControls = newMacControls();
            iosRoot.addView(macControls);
            content = iosRoot;
        } else {
            // Physical keys must reach dispatchKeyEvent before an Android IME.''')
change(src/'MainActivity.java', '''        else if (mac) {
            content = withMacControls(panel);''', '''        else if (mac) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            content = withMacControls(panel);''')
change(src/'MainActivity.java', '''        boolean wasKeyboard = macControls.isKeyboardOpen();
        boolean wasBar''', '''        boolean wasBar''')
change(src/'MainActivity.java', '''        if (wasKeyboard) macControls.setKeyboardOpen(true);
        else if (wasBar) macControls.setBarOpen(true);''', '''        if (wasBar) macControls.setBarOpen(true);''')
change(src/'MainActivity.java', '''    protected void onPause() {
        resumed = false;''', '''    protected void onPause() {
        if (macControls != null && macControls.isKeyboardOpen()) macControls.closeBar();
        resumed = false;''')
change(src/'MacControls.java', '''        if (open) {
            inputSink.setFocusable(true);''', '''        android.view.Window window = ((android.app.Activity) getContext()).getWindow();
        int imeBlock = android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        if (open) {
            window.clearFlags(imeBlock);
            inputSink.setFocusable(true);''')
change(src/'MacControls.java', '''            if (imm != null) imm.showSoftInput(inputSink, InputMethodManager.SHOW_IMPLICIT);''',
       '''            if (imm != null) inputSink.post(() -> {
                if (keyboardOpen && inputSink.hasFocus())
                    imm.showSoftInput(inputSink, InputMethodManager.SHOW_IMPLICIT);
            });''')
change(src/'MacControls.java', '''            inputSink.setFocusableInTouchMode(false);
            scheduleBlackout();''', '''            inputSink.setFocusableInTouchMode(false);
            window.addFlags(imeBlock);
            scheduleBlackout();''')
change(src/'MacControls.java', '''            if (keyboardOpen) restartInput();
            else setKeyboardOpen(true);''', '''            if (keyboardOpen) restartInput();''')

# MacDroid owns its release lifecycle. Keep only the version lookup and external
# license viewer used by the upstream Settings page.
for name in ['MainActivity.java', 'SetupActivity.java']:
    path = src/name
    path.write_text(re.sub(r'^ +UpdateCheck\.onLaunch.*\n','',path.read_text(),flags=re.M))
for name in ['UpdateSite.java','UpdateFeed.java','UpdateCheck.java']:
    (src/name).unlink()
shutil.copy(authored/'AppInfo.java',src)
shutil.copy(authored/'ReleaseChecker.java',src)
change(src/'ExitReport.java','UpdateCheck.currentVersion','AppInfo.currentVersion')
change(src/'ExitReport.java','"iDroid "', '"MacDroid "')
change(src/'FirmwareDownload.java','members iDroid needs','members MacDroid needs')
change(src/'SetupActivity.java', '''            progress.setProgress(permille);
            progressText.setText(on ? installStep(this) + " · " + permille / 10 + " %" : "");''',
       '''            progress.setIndeterminate(on && i.done == 0);
            progress.setProgress(permille);
            progressText.setText(!on ? "" : i.done == 0 ? installStep(this)
                    : installStep(this) + " · " + permille / 10 + " %");''')
change(src/'SetupActivity.java', '''        FirmwareDownload.Status s = FirmwareDownload.status;
        boolean running = DownloadService.running();
        long done = running ? s.done : FirmwareDownload.have(this);
        progress.setProgress''', '''        FirmwareDownload.Status s = FirmwareDownload.status;
        boolean running = DownloadService.running();
        long done = running ? s.done : FirmwareDownload.have(this);
        progress.setIndeterminate(false);
        progress.setProgress''')
# The downloads are ordered for the IPSW, not the install. Resolve each role
# from the same pinned fwprep source used by the Android build.
archive = Path(os.environ.get("UPSTREAM_ARCHIVE") or repo_root/'upstream/iDroid/iDroid-v0.12.0.tar.gz')
with tarfile.open(archive, "r:gz") as source:
    install_go = next(member for member in source if member.name.endswith("/tools/fwprep/install.go"))
    install_source = source.extractfile(install_go).read().decode("utf-8")
phone_source = (src/'Device.java').read_text().split('PHONE(', 1)[1].split('WATCH(', 1)[0]
def phone_image(role):
    match = re.search(r'^\s*' + role + r'\s*=\s*"([0-9-]+\.dmg(?:\.aea)?)"\s*$', install_source, re.M)
    if not match or '"' + match[1] + '"' not in phone_source:
        raise ValueError(f"Cannot match iOS firmware image role {role}")
    return match[1]

system_image = phone_image("systemImage")
os_cryptex = phone_image("cryptexImage")
app_cryptex = phone_image("appCryptexImage")
assert len({system_image, os_cryptex, app_cryptex}) == 3
change(src/'FirmwareInstall.java', '''                    if (w[0].equals("step") && w.length > 1) {''',
       '''                    if (w[0].equals("step") && w.length > 1) {
                        // fwprep has closed the system image before announcing cryptex.
                        // At cache, both cryptex images have also been extracted and closed.
                        // Only consume app-owned downloads. Local user-selected IPSWs are untouched.
                        if (local == null && device == Device.PHONE) {
                            if ("cryptex".equals(w[1]))
                                FirmwareDownload.deleteMember(context, "@SYSTEM@");
                            if ("cache".equals(w[1])) {
                                FirmwareDownload.deleteMember(context, "@OS_CRYPTEX@");
                                FirmwareDownload.deleteMember(context, "@APP_CRYPTEX@");
                            }
                        }'''.replace("@SYSTEM@", system_image)
                            .replace("@OS_CRYPTEX@", os_cryptex)
                            .replace("@APP_CRYPTEX@", app_cryptex))
settings = src/'SettingsActivity.java'
data = settings.read_text()
def omit(start, end):
    global data
    a = data.index(start)
    b = data.index(end,a)
    data = data[:a]+data[b:]

omit('    static final String SITE =','    static final String SOURCE =')
omit('        indexSetting(R.string.settings_update,','        indexSetting(R.string.settings_licenses,')
omit('            Button releasesBtn =','            releasesBtn.setLayoutParams(relLp);')
omit('        updateDetail = row(', '        paragraph(getString(R.string.about_body))')
omit('        row(g, getString(R.string.about_site)', '        row(g, getString(R.string.settings_licenses)')
omit('    private void checkUpdate()', '    /** Read only when opened.')
for start, end in [
    ('        if (page == Page.ABOUT) {', '        if (page == Page.SUPPORT) {'),
    ('    // The channel and outcome of the latest update check,', '    // The originating device model and outcome'),
    ('    private static void clearUpdateResult()', '    private static void clearLogsResult()'),
]:
    if start in data:
        omit(start, end)
omit('    private void feedback()', '    /** This device and app,')
data = re.sub(r'        indexSetting\(R.string.settings_feedback,.*?\);\n','',data,flags=re.S)
data = re.sub(r'^.*(?:static final String SOURCE =|releasesBtn.setLayoutParams|R.string.settings_feedback|R.string.settings_beta|R.string.about_trademark).*\n','',data,flags=re.M)
data = data.replace('updateDetail, logsDetail','logsDetail').replace('updateDetail = logsDetail','logsDetail')
data = data.replace('boolean checking, collecting','boolean collecting')
data = data.replace('UpdateCheck.', 'AppInfo.').replace('"iDroid"','"MacDroid"').replace('iDroid/', 'MacDroid/').replace('- iDroid:', '- MacDroid:')
data = data.replace('R.drawable.ic_ui_home_update','R.drawable.ic_ui_info')
data = data.replace('        LinearLayout g = group(null);\n        paragraph(getString(R.string.about_body));\n        g = group(null);',
                    '        paragraph(getString(R.string.about_body));\n        LinearLayout g = group(null);')
settings.write_text(data)
desktop = src/'MacDesktop.java'
desktop.write_text(re.sub(r'^.*SCRCPY_RELEASES_URL.*\n','',desktop.read_text(),flags=re.M))

# Use the English Android interface consistently, including the inherited setup flow.
for folder in (app/'res').glob('values-*'):
    if folder.name.startswith('values-b+') or re.fullmatch(r'values-[a-z]{2}(-r[A-Z]{2})?',folder.name):
        shutil.rmtree(folder)
for path in (app/'res').glob('values*/*.xml'):
    text = path.read_text().replace('iDroid','MacDroid')
    text = re.sub(r'    <string name="(?:settings_update|settings_beta\w*|about_(?:site|source|releases|trademark)|update_\w+|settings_feedback\w*|feedback_\w+|mac_desktop_setup_releases)">.*?</string>\n','',text,flags=re.S)
    for key, value in {
        'settings_cat_about':'About MacDroid',
        'welcome_body':'Set up an Apple operating system guest on your Android device.',
        'about_body':'MacDroid - XcodeServer turns an Android device into a remote Xcode build host controlled from your Mac over authorized ADB.',
        'about_firmware':'Apple software is supplied separately and subject to its own license. MacDroid is independent of Apple and Google.'
    }.items():
        text = re.sub('(<string name="'+key+'">).*?(</string>)',r'\g<1>'+value+r'\g<2>',text,flags=re.S)
    path.write_text(text)
change(settings,'R.string.update_later','android.R.string.cancel')
change(src/'IosFiles.java','R.mipmap.ic_launcher','R.drawable.launcher_macdroid')
change(app/'res/values/strings.xml','Feedback and diagnostics','Diagnostics')
change(src/'DownloadService.java','iDroid:download','MacDroid:download')
change(app/'res/values/mac_desktop.xml',
       'If your Linux distribution ships an older scrcpy (&lt; 3.3), download the latest release from GitHub.',
       'Use scrcpy 3.3 or later on Linux.')
change(app/'res/values/strings.xml',' (github.com/Sileo and apt.procurs.us)','')
(app/'res/values/update.xml').unlink()
