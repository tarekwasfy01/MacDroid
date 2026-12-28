// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Base implementation for one guest-owned Android process. */
public class IosGuestRuntimeService extends Service {
    private static final String CHANNEL = "macdroid-guest-runtime";
    private static final String PREFS = "guest_runtime";
    private static final String START = "dev.macdroid.s21.GUEST_RUNTIME_START";
    private static final String SAFE = "dev.macdroid.s21.GUEST_RUNTIME_SAFE";
    private static final String STOP = "dev.macdroid.s21.GUEST_RUNTIME_STOP";
    private static final String RESTART = "dev.macdroid.s21.GUEST_RUNTIME_RESTART";
    private final ExecutorService operations = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "MacDroid guest runtime owner");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean explicitStop;

    protected Device runtimeDevice() { return Device.PHONE; }
    private String stateKey() { return runtimeDevice().model + "_state"; }
    private String gpuKey() { return runtimeDevice().model + "_gpu_required"; }

    static boolean dedicatedProcess() { return Device.runtimeOverride() != null; }

    static void start(Context context) { start(context, Device.PHONE); }
    static void stop(Context context) { stop(context, Device.PHONE); }
    static void restart(Context context) { restart(context, Device.PHONE); }
    static Kernel.State bootAndWait(Context context, boolean safe) {
        return bootAndWait(context, Device.PHONE, safe);
    }

    static void start(Context context, Device device) { request(context, device, START); }
    static void stop(Context context, Device device) { request(context, device, STOP); }
    static void restart(Context context, Device device) { request(context, device, RESTART); }

    static boolean stopAndWait(Context context, Device device) {
        saveRuntimeState(context, device, "stopping");
        stop(context, device);
        long deadline = android.os.SystemClock.elapsedRealtime() + 15_000;
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            String state = runtimeState(context, device);
            if ("stopped".equals(state)) return !Kernel.panelAnswers(context, device);
            if ("failed".equals(state)) return false;
            android.os.SystemClock.sleep(100);
        }
        return false;
    }

    static Kernel.State bootAndWait(Context context, Device device, boolean safe) {
        if (!device.installed(context)) return Kernel.State.NO_FIRMWARE;
        saveRuntimeState(context, device, "starting");
        request(context, device, safe ? SAFE : START);
        long deadline = android.os.SystemClock.elapsedRealtime() + 90_000;
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            String state = runtimeState(context, device);
            if ("running".equals(state)) return Kernel.State.RUNNING;
            if ("failed".equals(state)) return Kernel.State.FAILED;
            android.os.SystemClock.sleep(100);
        }
        return Kernel.panelAnswers(context, device) ? Kernel.State.RUNNING : Kernel.State.FAILED;
    }

    // SharedPreferences caches are process-local. Use a small atomic file for
    // lifecycle state shared by the UI and the two runtime services.
    private static java.io.File stateFile(Context context, Device device) {
        return new java.io.File(context.getFilesDir(), "runtime-" + device.model + ".state");
    }

    static String runtimeState(Context context, Device device) {
        try {
            return new String(java.nio.file.Files.readAllBytes(stateFile(context, device).toPath()),
                    java.nio.charset.StandardCharsets.US_ASCII);
        } catch (IOException ignored) { return "unknown"; }
    }

    private static void saveRuntimeState(Context context, Device device, String state) {
        java.io.File file = stateFile(context, device);
        java.nio.file.Path temporary = null;
        try {
            temporary = java.nio.file.Files.createTempFile(file.getParentFile().toPath(), "runtime-", ".tmp");
            java.nio.file.Files.write(temporary, state.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            java.nio.file.Files.move(temporary, file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException error) {
            android.util.Log.e("MacDroid", "Cannot save guest runtime state", error);
        } finally {
            if (temporary != null) try { java.nio.file.Files.deleteIfExists(temporary); }
            catch (IOException ignored) { }
        }
    }

    private static void request(Context context, Device device, String action) {
        Class<?> service = device == Device.MAC ? MacGuestRuntimeService.class : IosGuestRuntimeService.class;
        Intent intent = new Intent(context, service).setAction(action);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
        } catch (RuntimeException error) {
            android.util.Log.e("MacDroid", "Could not start the " + device.system + " guest owner", error);
            saveRuntimeState(context, device, "failed");
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        Device.useRuntime(runtimeDevice());
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                "MacDroid guest runtime", NotificationManager.IMPORTANCE_LOW));
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("MacDroid " + runtimeDevice().system + " guest")
                .setContentText("Keeping this guest available while the other guest runs")
                .setOngoing(true).build();
        int notificationId = runtimeDevice() == Device.MAC ? 29 : 30;
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(notificationId, notification);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? START : intent.getAction();
        operations.execute(() -> {
            if (STOP.equals(action)) {
                explicitStop = true;
                Kernel.switchTo(getApplicationContext(), runtimeDevice());
                saveState("stopped");
                stopSelfResult(startId);
                return;
            }
            explicitStop = false;
            try {
                if (RESTART.equals(action)) Kernel.restart(getApplicationContext());
                Kernel.State result = SAFE.equals(action)
                        ? Kernel.safeBoot(getApplicationContext())
                        : Kernel.boot(getApplicationContext());
                saveState(result == Kernel.State.RUNNING ? "running"
                        : result == Kernel.State.NO_FIRMWARE ? "not-installed" : "failed");
                if (result != Kernel.State.RUNNING) {
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelfResult(startId);
                }
            } catch (IOException | RuntimeException error) {
                android.util.Log.e("MacDroid", runtimeDevice().system + " guest startup failed", error);
                saveState("failed");
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelfResult(startId);
            }
        });
        return START_STICKY;
    }

    private void saveState(String state) {
        saveRuntimeState(this, runtimeDevice(), state);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(stateKey(), state)
                .putBoolean(gpuKey(), Kernel.gpuRequired()).apply();
    }

    @Override public void onDestroy() {
        if (!explicitStop && Kernel.started()) {
            try { Kernel.switchTo(getApplicationContext(), runtimeDevice()); }
            catch (RuntimeException error) { android.util.Log.e("MacDroid", "Could not stop guest after service loss", error); }
        }
        operations.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
