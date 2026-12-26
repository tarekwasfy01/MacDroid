// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Downloads the matching public Apple Metal asset on Android for the guest. */
final class MetalAssets {
    static volatile long downloaded, total;
    private static final String BUILD="27C47";
    private MetalAssets() { }

    private static byte[] readSmall(InputStream input,int limit) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192]; int n;
        while ((n=input.read(buffer))!=-1) {
            if (out.size()+n>limit) throw new IOException("Apple catalog response is too large");
            out.write(buffer,0,n);
        }
        return out.toByteArray();
    }

    private static JSONObject catalog() throws Exception {
        JSONObject body=new JSONObject();
        body.put("AssetType","com.apple.MobileAsset.MetalToolchain");
        body.put("AssetAudience","02d8e57e-dd1c-4090-aa50-b4ed2aef0062");
        body.put("ClientVersion","2"); body.put("RequestedBuild",BUILD);
        body.put("CertIssuanceDay",new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(new Date()));
        body.put("ProductVersion","26.6"); body.put("BuildVersion","25G83");
        body.put("DeviceName","Mac"); body.put("HWModelStr","Mac14,2"); body.put("ProductType","Mac14,2");
        HttpURLConnection c=(HttpURLConnection)new URL("https://gdmf.apple.com/v2/assets").openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(40000); c.setInstanceFollowRedirects(false);
        c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type","application/json");
        try {
            try (OutputStream out=c.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            if (c.getResponseCode()!=200) throw new IOException("Apple Metal catalog returned HTTP "+c.getResponseCode());
            String token;
            try (InputStream in=c.getInputStream()) { token=new String(readSmall(in,4*1024*1024),StandardCharsets.US_ASCII); }
            String[] parts=token.split("\\.");
            if (parts.length!=3) throw new IOException("Invalid Apple Metal catalog");
            JSONObject payload=new JSONObject(new String(Base64.decode(parts[1],Base64.URL_SAFE|Base64.NO_WRAP),StandardCharsets.UTF_8));
            JSONArray assets=payload.getJSONArray("Assets");
            for (int i=0;i<assets.length();i++) {
                JSONObject a=assets.getJSONObject(i);
                if (BUILD.equals(a.optString("Build")) && "com.apple.MobileAsset.MetalToolchain".equals(a.optString("AssetType"))) return a;
            }
            throw new IOException("Apple has no Metal component for "+BUILD);
        } finally { c.disconnect(); }
    }

    private static String hex(byte[] bytes) {
        StringBuilder text=new StringBuilder();
        for (byte b:bytes) text.append(String.format(Locale.ROOT,"%02x",b&255));
        return text.toString();
    }
    private static byte[] digest(File file) throws Exception {
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        try (InputStream in=new FileInputStream(file)) {
            byte[] buf=new byte[1024*1024]; int n;
            while ((n=in.read(buf))!=-1) hash.update(buf,0,n);
        }
        return hash.digest();
    }

    static void prepare(BuildEngine engine) throws Exception {
        File version=new File(engine.root,"Applications/Xcode.app/Contents/version.plist");
        if (!version.isFile() || version.length()>65536) return;
        String build=new String(Files.readAllBytes(version.toPath()),StandardCharsets.ISO_8859_1);
        if (!build.contains(BUILD)) return;
        File compiler=new File(engine.root,"Users/darwin/Library/Developer/Toolchains/Metal.xctoolchain/usr/metal/32023/bin/metal");
        if (compiler.isFile()) return;
        File dir=new File(engine.root,GuestBuildWorker.DIRECTORY.substring(1));
        File archive=new File(dir,"metal-27C47.aar"), keyFile=new File(dir,"metal-27C47.key");
        JSONObject asset=catalog();
        byte[] expected=Base64.decode(asset.getString("_Measurement-SHA256"),Base64.DEFAULT);
        String key=asset.getString("ArchiveDecryptionKey");
        if (expected.length!=32 || Base64.decode(key,Base64.DEFAULT).length!=32)
            throw new IOException("Invalid Apple Metal component metadata");
        URI url=new URI(asset.getString("__BaseURL")).resolve(asset.getString("__RelativePath"));
        if (!"https".equals(url.getScheme()) || !"updates.cdn-apple.com".equals(url.getHost()))
            throw new IOException("Unexpected Apple Metal download address");
        if (!archive.isFile() || !MessageDigest.isEqual(expected,digest(archive))) {
            File part=new File(dir,"metal-27C47.aar.part");
            if (part.isFile() && MessageDigest.isEqual(expected,digest(part))) {
                Files.move(part.toPath(),archive.toPath(),StandardCopyOption.REPLACE_EXISTING);
            } else {
            HttpURLConnection c=(HttpURLConnection)url.toURL().openConnection();
            c.setConnectTimeout(30000); c.setReadTimeout(60000); c.setInstanceFollowRedirects(false);
            long offset=part.isFile() ? part.length() : 0;
            if (offset>0) c.setRequestProperty("Range","bytes="+offset+"-");
            try {
                int code=c.getResponseCode();
                if (code!=200 && code!=206) throw new IOException("Apple Metal download returned HTTP "+code);
                if (code==200) offset=0;
                else if (offset==0 || (c.getHeaderField("Content-Range")==null || !c.getHeaderField("Content-Range").startsWith("bytes "+offset+"-")))
                    throw new IOException("Invalid Apple Metal download range");
                long length=c.getContentLengthLong();
                total=length<0 ? -1 : offset+length; downloaded=offset;
                if (total>4L*1024*1024*1024) throw new IOException("Apple Metal asset exceeds size limit");
                try (InputStream in=c.getInputStream(); OutputStream out=new FileOutputStream(part,offset>0)) {
                    byte[] buf=new byte[1024*1024]; int n;
                    while ((n=in.read(buf))!=-1) {
                        downloaded+=n;
                        if (downloaded>4L*1024*1024*1024) throw new IOException("Apple Metal asset exceeds size limit");
                        out.write(buf,0,n);
                    }
                }
                if (!MessageDigest.isEqual(expected,digest(part))) {
                    part.delete(); throw new IOException("Apple Metal checksum mismatch");
                }
                Files.move(part.toPath(),archive.toPath(),StandardCopyOption.REPLACE_EXISTING);
            } finally { c.disconnect(); downloaded=0; total=0; }
            }
        }
        Files.write(keyFile.toPath(),("base64:"+key).getBytes(StandardCharsets.US_ASCII));
        android.system.Os.chmod(keyFile.getAbsolutePath(),0600);
        File scratch=Files.createTempDirectory(engine.files.toPath(),"metal-owner-").toFile();
        try {
            for (String file:new String[]{"metal-27C47.aar","metal-27C47.key"})
                GuestBuildWorker.ownWorkspace(engine,scratch,GuestBuildWorker.DIRECTORY+file,false);
        } finally { BuildEngine.remove(scratch); }
    }
}
