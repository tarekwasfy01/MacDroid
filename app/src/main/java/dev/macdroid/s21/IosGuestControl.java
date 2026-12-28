// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Host-side, authenticated control adapter for the iOS guest's own root filesystem. */
final class IosGuestControl {
    private static final Object FRAME_LOCK = new Object();
    private static final Object CAPTURE_LOCK = new Object();
    private static volatile PanelLink panel;
    private static boolean captureRequested;
    private static byte[] capturedRgba;
    private static int capturedWidth, capturedHeight;
    private static final AtomicBoolean STREAMING = new AtomicBoolean();
    private static final String STREAM_BOUNDARY = "macdroidframe";

    private IosGuestControl() { }

    static void connected(PanelLink link) { if (link.iosGuest()) panel = link; }
    static void disconnected(PanelLink link) {
        synchronized (FRAME_LOCK) {
            if (panel != link) return;
            panel = null;
            captureRequested = false;
            FRAME_LOCK.notifyAll();
        }
    }

    /** Copy one panel frame only on demand; normal rendering allocates no extra frame buffers. */
    static void onFrame(PanelLink source, int width, int height, ByteBuffer pixels) {
        if (panel != source) return;
        synchronized (FRAME_LOCK) {
            if (!captureRequested || width < 1 || height < 1 || (long) width * height > 8_000_000L) return;
            ByteBuffer frame = pixels.duplicate();
            frame.rewind();
            byte[] copy = new byte[width * height * 4];
            frame.get(copy);
            capturedRgba = copy;
            capturedWidth = width;
            capturedHeight = height;
            captureRequested = false;
            FRAME_LOCK.notifyAll();
        }
    }

    static int status(Context context, OutputStream out) throws IOException {
        boolean installed=Device.PHONE.installed(context);
        boolean running=installed && Kernel.panelAnswers(context, Device.PHONE);
        boolean connected=running && panel != null && !panel.stopped();
        boolean iosSetup=Device.current(context) == Device.PHONE;
        FirmwareInstall.Status installation=FirmwareInstall.status;
        String installState=installed ? "installed" : "not-installed";
        String details="";
        if (iosSetup && DownloadService.installing()) {
            installState="extracting";
            details="\ninstallPercent=" + Math.min(99, installation.done * 100 / Math.max(1, FirmwareInstall.total()));
        } else if (iosSetup && installation.phase == FirmwareInstall.Phase.FAILED) {
            installState="failed";
            if (installation.error != null)
                details="\ninstallError=" + installation.error.replace('\n', ' ').replace('\r', ' ');
        }
        out.write(("guest=ios\nfirmwarePresent=" + installed
                + "\nrunning=" + running
                + "\npanelConnected=" + connected
                + "\ninstallState=" + installState + details
                + "\nrootPath=guest:/\ncontrol=ADB, authenticated HTTPS, MacDroid CLI and MCP\n")
                .getBytes(StandardCharsets.UTF_8));
        return 0;
    }

    /** Run a bounded command in a fresh ikernel process against the persistent iOS guest root. */
    static int exec(Context context, JSONObject request, OutputStream out) throws Exception {
        if (!Device.PHONE.installed(context)) throw new IOException("iOS guest is not installed");
        String command = request.optString("command", "");
        if (command.isEmpty() || command.length() > 32768) throw new IOException("Command must be 1–32768 characters");
        int timeout = request.optInt("timeout_seconds", 60);
        if (timeout < 1 || timeout > 1800) throw new IOException("timeout_seconds must be 1–1800");
        File home = Device.PHONE.home(context);
        File root = new File(home, "root");
        File loader = new File(context.getApplicationInfo().nativeLibraryDir, "libikernel.so");
        if (!loader.isFile()) throw new IOException("iOS guest runtime is unavailable");
        File scratch = Files.createTempDirectory(home.toPath(), "ios-control-").toFile();
        Process process = null;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            process = new ProcessBuilder(loader.getAbsolutePath(), "--root", root.getAbsolutePath(),
                    "--scratch", scratch.getAbsolutePath(), "--panel-port", "0", "/bin/sh", "-c", command)
                    .directory(home).redirectErrorStream(true).start();
            final Process running = process;
            Thread reader = new Thread(() -> {
                try (InputStream input = running.getInputStream()) {
                    byte[] buffer = new byte[8192];
                    for (int n; (n = input.read(buffer)) != -1;) synchronized (output) {
                        int room = 2 * 1024 * 1024 - output.size();
                        if (room > 0) output.write(buffer, 0, Math.min(n, room));
                    }
                } catch (IOException ignored) { }
            }, "MacDroid iOS guest command output");
            reader.setDaemon(true);
            reader.start();
            boolean finished = process.waitFor(timeout, TimeUnit.SECONDS);
            if (!finished) {
                process.destroy();
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly();
            }
            reader.join(3000);
            synchronized (output) { out.write(output.toByteArray()); }
            out.write(("\niosExitCode=" + (finished ? process.exitValue() : 124)
                    + (finished ? "\n" : " timeout=true\n")).getBytes(StandardCharsets.UTF_8));
            return finished ? process.exitValue() : 124;
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
            BuildEngine.remove(scratch);
        }
    }

    static int screenshot(OutputStream out) throws Exception {
        out.write(captureJpeg(8000));
        out.flush();
        return 0;
    }

    /** Deliver a guest frame to the paired Mac's loopback receiver over adb reverse. */
    static int desktopScreenshot(OutputStream out) throws Exception {
        byte[] frame = captureJpeg(12000);
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(new java.net.InetSocketAddress("127.0.0.1", 18769), 3000);
            socket.setSoTimeout(15000);
            java.io.DataOutputStream data = new java.io.DataOutputStream(socket.getOutputStream());
            data.writeInt(frame.length);
            data.write(frame);
            data.flush();
            String result = new java.io.BufferedReader(new java.io.InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
            if (result == null || !result.startsWith("saved=")) throw new IOException("Mac screenshot receiver failed");
            out.write((result + "\n").getBytes(StandardCharsets.UTF_8));
        }
        return 0;
    }

    /** One authenticated MJPEG stream over the already paired TLS service. */
    static void stream(OutputStream out) throws Exception {
        if (!STREAMING.compareAndSet(false, true)) throw new IOException("An iOS preview stream is already connected");
        try {
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=" + STREAM_BOUNDARY
                    + "\r\nCache-Control: no-store\r\nConnection: keep-alive\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            while (true) {
                byte[] jpeg = captureJpeg(5000);
                out.write(("--" + STREAM_BOUNDARY + "\r\nContent-Type: image/jpeg\r\nContent-Length: " + jpeg.length + "\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                out.write(jpeg);
                out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                out.flush();
                Thread.sleep(100); // cap JPEG work to 10 fps; the guest panel remains untouched
            }
        } finally {
            STREAMING.set(false);
        }
    }

    private static byte[] captureJpeg(long timeoutMillis) throws Exception {
        synchronized (CAPTURE_LOCK) {
            return capturePanelFrame(timeoutMillis);
        }
    }

    private static byte[] capturePanelFrame(long timeoutMillis) throws Exception {
        PanelLink link = panel;
        if (link == null || link.stopped() || !link.iosGuest()) throw new IOException("Select and open the iOS guest screen in MacDroid first");
        byte[] rgba;
        int width, height;
        // A separate read-only panel client receives the scanout even when
        // the visible panel uses the GPU's direct DisplayLink path.
        File path = link.captureSocketPath();
        if (path == null) throw new IOException("The iOS panel socket is unavailable");
        long deadline = SystemClock.elapsedRealtime() + timeoutMillis;
        try (HostSocket socket = HostSocket.connect(path)) {
            socket.setSoTimeout((int) Math.min(Integer.MAX_VALUE, Math.max(1, timeoutMillis)));
            java.io.DataInputStream in = new java.io.DataInputStream(socket.getInputStream());
            byte[] header = new byte[16];
            while (true) {
                if (panel != link || SystemClock.elapsedRealtime() >= deadline)
                    throw new IOException("The iOS panel disconnected or capture timed out");
                in.readFully(header);
                ByteBuffer h = ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                int magic = h.getInt(), a = h.getInt(), b = h.getInt();
                if (magic != 0x42464449) continue; // IDFB
                if (a < 1 || b < 1 || (long) a * b > 8_000_000L)
                    throw new IOException("Invalid iOS scanout dimensions");
                width = a;
                height = b;
                rgba = new byte[width * height * 4];
                in.readFully(rgba);
                break;
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try (ByteArrayOutputStream jpeg = new ByteArrayOutputStream()) {
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rgba));
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 82, jpeg)) throw new IOException("JPEG encoding failed");
            return jpeg.toByteArray();
        } finally { bitmap.recycle(); }
    }

    static void touch(JSONObject request) throws IOException {
        PanelLink link = panel;
        if (link == null || link.stopped() || !link.iosGuest())
            throw new IOException("The iOS panel is unavailable");
        float x = (float) request.optDouble("x", -1), y = (float) request.optDouble("y", -1);
        int phase = request.optInt("phase", -1);
        if (!Float.isFinite(x) || !Float.isFinite(y) || x < 0 || x > 1 || y < 0 || y > 1
                || phase < PanelLink.DOWN || phase > PanelLink.CANCEL)
            throw new IOException("Invalid touch event");
        link.touch(System.nanoTime(), 0, phase, x, y, false);
    }

    static int tap(JSONObject request, OutputStream out) throws IOException {
        PanelLink link = panel;
        if (link == null || link.stopped() || !link.iosGuest()) throw new IOException("Select and open the iOS guest screen in MacDroid first");
        float x = (float) request.optDouble("x", -1), y = (float) request.optDouble("y", -1);
        if (!Float.isFinite(x) || !Float.isFinite(y) || x < 0 || x > 1 || y < 0 || y > 1)
            throw new IOException("x and y must be normalized values from 0 to 1");
        long now = System.nanoTime();
        link.touch(now, 0, PanelLink.DOWN, x, y, false);
        SystemClock.sleep(45);
        link.touch(System.nanoTime(), 0, PanelLink.UP, x, y, false);
        out.write("tap=sent\n".getBytes(StandardCharsets.UTF_8));
        return 0;
    }

    static int key(JSONObject request, OutputStream out) throws IOException {
        PanelLink link = panel;
        if (link == null || link.stopped() || !link.iosGuest()) throw new IOException("Select and open the iOS guest screen in MacDroid first");
        int page = request.optInt("page", PanelLink.PAGE_KEYBOARD);
        int usage = request.optInt("usage", -1);
        if ((page != PanelLink.PAGE_KEYBOARD && page != PanelLink.PAGE_CONSUMER) || usage < 0 || usage > 65535)
            throw new IOException("Use a valid HID page (7 keyboard or 12 consumer) and usage value");
        if (page == PanelLink.PAGE_CONSUMER && (request.optBoolean("shift") || request.optBoolean("control")
                || request.optBoolean("alt") || request.optBoolean("command")))
            throw new IOException("Keyboard modifiers require HID page 7");
        int[] modifiers={0xE1,0xE0,0xE2,0xE3};
        String[] names={"shift","control","alt","command"};
        try {
            for (int i=0;i<modifiers.length;i++) if (request.optBoolean(names[i]))
                link.hidKey(PanelLink.PAGE_KEYBOARD,modifiers[i],true);
            link.hidKey(page, usage, true);
            link.hidKey(page, usage, false);
        } finally {
            for (int i=modifiers.length-1;i>=0;i--) if (request.optBoolean(names[i]))
                link.hidKey(PanelLink.PAGE_KEYBOARD,modifiers[i],false);
        }
        out.write("key=sent\n".getBytes(StandardCharsets.UTF_8));
        return 0;
    }

    static void mcp(Context context, byte[] body, OutputStream output) throws Exception {
        JSONObject request = new JSONObject(new String(body, StandardCharsets.UTF_8));
        String method = request.optString("method", "");
        JSONObject response = new JSONObject().put("jsonrpc", "2.0");
        if (request.has("id")) response.put("id", request.get("id"));
        if ("initialize".equals(method)) {
            response.put("result", new JSONObject().put("protocolVersion", "2024-11-05")
                    .put("capabilities", new JSONObject().put("tools", new JSONObject()))
                    .put("serverInfo", new JSONObject().put("name", "MacDroid iOS Guest Control").put("version", "1.0")));
        } else if ("notifications/initialized".equals(method)) {
            return;
        } else if ("tools/list".equals(method)) {
            JSONArray tools = new JSONArray();
            tools.put(tool("ios_status", "Read iOS guest install, run and panel status.", new JSONObject()));
            tools.put(tool("ios_install_staged_ipa", "Hand an IPA that was uploaded to the authenticated /ios-ipa/{transfer_id} route to the bundled installer.",
                    schema(new JSONObject().put("transfer_id", property("string", "32-character lowercase transfer ID from the IPA upload response")), "transfer_id")));
            tools.put(tool("ios_run_as_root", "Run a shell command as root in the iOS guest filesystem. This can change or delete guest data.",
                    schema(new JSONObject().put("command", property("string", "Guest shell command"))
                            .put("timeout_seconds", property("integer", "Timeout, 1–1800 seconds")), "command")));
            tools.put(tool("ios_screenshot", "Capture the current iOS guest panel as a JPEG image.", new JSONObject()));
            tools.put(tool("ios_store_screenshot", "Save an App Store screenshot to the Mac desktop receiver.", new JSONObject()));
            tools.put(tool("ios_tap", "Send a touch at normalized panel coordinates from 0 to 1.",
                    schema(new JSONObject().put("x", property("number", "Horizontal coordinate 0–1"))
                            .put("y", property("number", "Vertical coordinate 0–1")), "x", "y")));
            tools.put(tool("ios_key", "Send one HID keyboard or consumer usage to the iOS guest.",
                    schema(new JSONObject().put("page", property("integer", "7 keyboard or 12 consumer; defaults to 7"))
                            .put("usage", property("integer", "HID usage code"))
                            .put("shift", property("boolean", "Hold left Shift for this key"))
                            .put("control", property("boolean", "Hold left Control for this key"))
                            .put("alt", property("boolean", "Hold left Alt for this key"))
                            .put("command", property("boolean", "Hold left GUI/Command for this key")), "usage")));
            response.put("result", new JSONObject().put("tools", tools));
        } else if ("tools/call".equals(method)) {
            JSONObject params = request.optJSONObject("params");
            if (params == null) params = new JSONObject();
            String name = params.optString("name", "");
            JSONObject args = params.optJSONObject("arguments");
            if (args == null) args = new JSONObject();
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            int rc;
            if ("ios_status".equals(name)) rc = status(context, data);
            else if ("ios_install_staged_ipa".equals(name)) rc = BuildProvider.installIosIpa(context,args.optString("transfer_id",""),data);
            else if ("ios_run_as_root".equals(name)) rc = exec(context, args, data);
            else if ("ios_store_screenshot".equals(name)) rc = desktopScreenshot(data);
            else if ("ios_screenshot".equals(name)) {
                rc = screenshot(data);
                response.put("result", new JSONObject().put("content", new JSONArray().put(new JSONObject()
                        .put("type", "image").put("mimeType", "image/jpeg")
                        .put("data", android.util.Base64.encodeToString(data.toByteArray(), android.util.Base64.NO_WRAP))))
                        .put("isError", false));
                output.write(response.toString().getBytes(StandardCharsets.UTF_8));
                return;
            } else if ("ios_tap".equals(name)) rc = tap(args, data);
            else if ("ios_key".equals(name)) rc = key(args, data);
            else throw new IOException("Unknown iOS MCP tool");
            response.put("result", new JSONObject().put("content", new JSONArray().put(new JSONObject()
                    .put("type", "text").put("text", new String(data.toByteArray(), StandardCharsets.UTF_8))))
                    .put("isError", rc != 0));
        } else if (method.startsWith("notifications/")) return;
        else response.put("error", new JSONObject().put("code", -32601).put("message", "Method not found"));
        output.write(response.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static JSONObject tool(String name, String description, JSONObject input) throws Exception {
        return new JSONObject().put("name", name).put("description", description).put("inputSchema", input);
    }
    private static JSONObject property(String type, String description) throws Exception {
        return new JSONObject().put("type", type).put("description", description);
    }
    private static JSONObject schema(JSONObject props, String... required) throws Exception {
        JSONArray fields = new JSONArray();
        for (String value : required) fields.put(value);
        return new JSONObject().put("type", "object").put("properties", props).put("required", fields)
                .put("additionalProperties", false);
    }
}
