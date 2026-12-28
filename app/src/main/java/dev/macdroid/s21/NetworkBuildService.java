// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.security.KeyPairGeneratorSpec;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import javax.security.auth.x500.X500Principal;

/** TLS-pinned, bearer-authorized job API for a private LAN or owner-managed VPN. */
public final class NetworkBuildService extends Service {
    public static final String START="dev.macdroid.s21.NETWORK_START", STOP="dev.macdroid.s21.NETWORK_STOP";
    public static final int PORT=8765;
    private static final String CHANNEL="macdroid-network";
    private static volatile boolean active;
    private volatile SSLServerSocket listener;
    private volatile boolean stopping;
    private final ThreadPoolExecutor requests=new ThreadPoolExecutor(4,4,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8));
    private String token, fingerprint;

    public static void start(Context c) {
        Intent i=new Intent(c,NetworkBuildService.class).setAction(START);
        if (Build.VERSION.SDK_INT>=26) c.startForegroundService(i); else c.startService(i);
    }
    public static void stop(Context c) { c.startService(new Intent(c,NetworkBuildService.class).setAction(STOP)); }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"MacDroid network server",NotificationManager.IMPORTANCE_LOW));
        Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("MacDroid network server").setContentText("Authenticated XcodeServer access is active")
                .setOngoing(true).build();
        if (Build.VERSION.SDK_INT>=29) startForeground(23,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(23,n);
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if (intent!=null && STOP.equals(intent.getAction())) { close(); stopSelf(); return START_NOT_STICKY; }
        if (listener!=null) return START_STICKY;
        try {
            prepareIdentity();
            stopping=false;
            new Thread(this::serve,"MacDroid TLS server").start();
        } catch (Exception e) { android.util.Log.e("MacDroid","TLS server could not start",e); stopSelf(); }
        return START_STICKY;
    }

    private void prepareIdentity() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        final String alias="macdroid-network-tls";
        if (!ks.containsAlias(alias)) {
            Calendar from=Calendar.getInstance(),to=Calendar.getInstance(); to.add(Calendar.YEAR,10);
            KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
            gen.initialize(new KeyPairGeneratorSpec.Builder(this).setAlias(alias).setKeyType("RSA")
                    .setKeySize(2048).setSubject(new X500Principal("CN=MacDroid"))
                    .setSerialNumber(BigInteger.ONE).setStartDate(from.getTime()).setEndDate(to.getTime()).build());
            gen.generateKeyPair();
        }
        Certificate cert=ks.getCertificate(alias);
        fingerprint=hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        KeyManagerFactory kmf=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()); kmf.init(ks,null);
        SSLContext tls=SSLContext.getInstance("TLS"); tls.init(kmf.getKeyManagers(),null,new SecureRandom());
        SSLServerSocketFactory f=tls.getServerSocketFactory();
        listener=(SSLServerSocket)f.createServerSocket(); listener.setReuseAddress(true);
        listener.setEnabledProtocols(new String[]{"TLSv1.3","TLSv1.2"}); listener.bind(new InetSocketAddress(PORT),8);
        byte[] secret=new byte[32]; new SecureRandom().nextBytes(secret);
        token=Base64.encodeToString(secret,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);
        getSharedPreferences("macdroid_network",MODE_PRIVATE).edit().putString("token",token)
                .putString("pin",fingerprint).putBoolean("running",true).apply();
        active=true;
    }

    private void serve() {
        while (!stopping) try {
            SSLSocket s=(SSLSocket)listener.accept();
            try { requests.execute(() -> handle(s)); }
            catch (RejectedExecutionException full) { try { s.close(); } catch(IOException ignored) { } }
        }
        catch (IOException e) { if (!stopping) android.util.Log.w("MacDroid","network accept failed",e); }
    }
    private void handle(SSLSocket s) {
        try (SSLSocket socket=s) {
            socket.setSoTimeout(30000); socket.startHandshake();
            InputStream in=socket.getInputStream(); OutputStream out=socket.getOutputStream();
            String request=readLine(in); if (request==null) return;
            String[] parts=request.split(" "); if (parts.length!=3) { response(out,400,"Bad request"); return; }
            Map<String,String> headers=new HashMap<>();
            for (int count=0;count<64;count++) { String line=readLine(in); if (line==null||line.isEmpty()) break;
                int colon=line.indexOf(':'); if (colon>0) headers.put(line.substring(0,colon).trim().toLowerCase(Locale.ROOT),line.substring(colon+1).trim()); }
            if (!MessageDigest.isEqual(String.valueOf(headers.get("authorization")).getBytes(StandardCharsets.UTF_8),("Bearer "+token).getBytes(StandardCharsets.UTF_8))) { response(out,401,"Unauthorized"); return; }
            long length=Long.parseLong(headers.getOrDefault("content-length","0"));
            if ("GET".equals(parts[0]) && "/ios-stream".equals(parts[1])) {
                if (!Device.PHONE.installed(this)) { response(out,409,"iOS guest firmware is not installed"); return; }
                IosGuestControl.stream(out); return;
            }
            if ("POST".equals(parts[0]) && ("/mcp".equals(parts[1]) || "/mac-mcp".equals(parts[1]) || "/ios-mcp".equals(parts[1]))) {
                if (headers.containsKey("origin")) { response(out,403,"Browser origins are disabled"); return; }
                if (length<1 || length>8*1024*1024) { response(out,400,"Invalid MCP request size"); return; }
                boolean iosTarget="/ios-mcp".equals(parts[1]) || ("/mcp".equals(parts[1]) && Device.current(this).ios());
                if (iosTarget) {
                    if (!Device.PHONE.installed(this)) { response(out,409,"iOS guest firmware is not installed"); return; }
                    ByteArrayOutputStream body=new ByteArrayOutputStream();
                    IosGuestControl.mcp(this,readExactly(in,(int)length),body);
                    byte[] json=body.toByteArray();
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+json.length+
                            "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    out.write(json); out.flush(); return;
                }
                if (!Device.MAC.installed(this)) { response(out,409,"macOS guest firmware is not installed"); return; }
                if (!LocalMcpService.isRunning(this)) { response(out,503,"Approve privileged MCP setup in the macOS guest"); return; }
                LocalMcpService.relay(this,readExactly(in,(int)length),out);
                return;
            }
            if ("PUT".equals(parts[0]) && parts[1].startsWith("/xcode-xip/")) {
                BuildProvider.uploadXip(parts[1].substring(11),in,length); response(out,201,"Uploaded"); return;
            }
            if ("PUT".equals(parts[0]) && parts[1].startsWith("/ios-ipa/")) {
                BuildProvider.uploadIosIpa(this,parts[1].substring(9),in,length); response(out,201,"Uploaded"); return;
            }
            if ("PUT".equals(parts[0])&&(parts[1].startsWith("/upload/")||parts[1].startsWith("/demo-upload/"))) {
                boolean demo=parts[1].startsWith("/demo-upload/");
                BuildProvider.uploadNetwork(parts[1].substring(demo?13:8),in,length,demo); response(out,201,"Uploaded"); return;
            }
            if (!"POST".equals(parts[0])||!"/rpc".equals(parts[1])||length<1||length>65536) { response(out,404,"Not found"); return; }
            byte[] body=readExactly(in,(int)length); JSONObject req=new JSONObject(new String(body,StandardCharsets.UTF_8));
            if (req.optString("action").startsWith("mcp-") || "ios-open".equals(req.optString("action"))) {
                response(out,403,"This operation requires the app or authorized ADB"); return;
            }
            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            ChunkOutput chunks=new ChunkOutput(out); int rc;
            try { rc=BuildProvider.executeNetwork(req,chunks); }
            catch (Exception e) { chunks.write((e.toString()+"\n").getBytes(StandardCharsets.UTF_8)); rc=1; }
            chunks.write(("\nMACDROID_EXIT="+rc+"\n").getBytes(StandardCharsets.UTF_8)); chunks.finish();
        } catch (Exception e) { android.util.Log.w("MacDroid","network request failed",e); }
    }
    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b=new ByteArrayOutputStream(); int c;
        while ((c=in.read())!=-1&&c!='\n') { if (c!='\r') b.write(c); if (b.size()>8192) throw new IOException("HTTP header too large"); }
        return c==-1&&b.size()==0?null:b.toString("US-ASCII");
    }
    private static byte[] readExactly(InputStream in,int length) throws IOException {
        byte[] data=new byte[length]; int at=0; while (at<length) { int n=in.read(data,at,length-at); if (n<0) throw new EOFException(); at+=n; } return data;
    }
    private static void response(OutputStream out,int code,String text) throws IOException {
        byte[] body=text.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 "+code+" Response\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); out.write(body);
    }
    private static String hex(byte[] b) { StringBuilder s=new StringBuilder(); for (byte x:b) s.append(String.format(Locale.ROOT,"%02X",x)); return s.toString(); }
    private void close() {
        stopping=true;
        active=false;
        try { if (listener!=null) listener.close(); } catch(IOException ignored) { }
        listener=null;
        getSharedPreferences("macdroid_network",MODE_PRIVATE).edit().putBoolean("running",false).apply();
        stopForeground(STOP_FOREGROUND_REMOVE);
    }
    @Override public void onDestroy() { close(); requests.shutdownNow(); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }

    public static boolean isRunning(Context c) { return active && c.getSharedPreferences("macdroid_network",MODE_PRIVATE).getBoolean("running",false); }
    public static String pairingInfo(Context c) {
        android.content.SharedPreferences p=c.getSharedPreferences("macdroid_network",MODE_PRIVATE);
        StringBuilder text=new StringBuilder("MacDroid HTTPS job server · port ").append(PORT).append("\n");
        for (String host:addresses()) text.append("https://").append(host).append(':').append(PORT).append("\n");
        text.append("Bearer token: ").append(p.getString("token","starting"))
                .append("\nSHA-256 certificate pin: ").append(p.getString("pin","starting"));
        return text.toString();
    }
    private static ArrayList<String> addresses() {
        ArrayList<String> all=new ArrayList<>();
        try { for (NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))
            for (InetAddress a:Collections.list(n.getInetAddresses())) if (!a.isLoopbackAddress()&&!a.isLinkLocalAddress()) {
                String host=a.getHostAddress();
                if (a instanceof Inet6Address) host="["+host.replace("%","%25")+"]";
                all.add(host);
            } }
        catch(Exception ignored) { }
        return all;
    }
    private static final class ChunkOutput extends OutputStream {
        private final OutputStream out; ChunkOutput(OutputStream o){out=o;}
        public void write(int b)throws IOException{write(new byte[]{(byte)b});}
        public void write(byte[] b,int off,int len)throws IOException{ if(len==0)return; out.write(Integer.toHexString(len).getBytes(StandardCharsets.US_ASCII)); out.write("\r\n".getBytes(StandardCharsets.US_ASCII)); out.write(b,off,len); out.write("\r\n".getBytes(StandardCharsets.US_ASCII)); out.flush(); }
        void finish()throws IOException{out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));out.flush();}
    }
}
