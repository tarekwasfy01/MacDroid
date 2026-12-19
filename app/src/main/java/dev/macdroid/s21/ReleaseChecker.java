// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ReleaseChecker {
    interface Listener { void result(String version,String releaseUrl,String error); }
    private static final String API="https://api.github.com/repos/tarekwasfy01/MacDroid/releases/latest";
    private static final long AUTO_INTERVAL=6*60*60*1000L;
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final Handler main=new Handler(Looper.getMainLooper());

    static void check(Activity activity,boolean manual,Listener listener) {
        android.content.SharedPreferences prefs=activity.getSharedPreferences("macdroid_updates",Context.MODE_PRIVATE);
        long last=prefs.getLong("last_check",0);
        if (!manual && System.currentTimeMillis()-last<AUTO_INTERVAL) return;
        if (!manual) prefs.edit().putLong("last_check",System.currentTimeMillis()).apply();
        worker.execute(() -> {
            HttpURLConnection c=null;
            String version=null,url=null,error=null;
            try {
                c=(HttpURLConnection)new URL(API).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("Accept","application/vnd.github+json");
                c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
                c.setRequestProperty("User-Agent","MacDroid-Android-Update-Check");
                if (c.getResponseCode()!=200) throw new java.io.IOException(c.getResponseCode()==404
                        ? "The repository is private or has no published release"
                        : "GitHub returned HTTP "+c.getResponseCode());
                try (InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                    byte[] b=new byte[4096]; int n;
                    while ((n=in.read(b))!=-1) {
                        if (out.size()+n>1024*1024) throw new java.io.IOException("Release response too large");
                        out.write(b,0,n);
                    }
                    JSONObject release=new JSONObject(out.toString("UTF-8"));
                    version=release.optString("tag_name","").replaceFirst("^[vV]","");
                    url=release.optString("html_url","");
                    if (version.isEmpty() || url.isEmpty()) throw new java.io.IOException("GitHub release metadata is incomplete");
                }
                prefs.edit().putLong("last_check",System.currentTimeMillis()).apply();
                if (!newer(version,AppInfo.currentVersion(activity))) version=null;
            } catch (Exception e) {
                error=e.getMessage()==null ? e.getClass().getSimpleName() : e.getMessage();
            } finally { if (c!=null) c.disconnect(); }
            final String v=version,u=url,e=error;
            if (!manual && e==null && v==null) return;
            if (!manual && e!=null) return;
            if (!activity.isFinishing()) main.post(() -> listener.result(v,u,e));
        });
    }

    private static boolean newer(String latest,String installed) {
        String[] a=latest.split("[.-]",4), b=installed.replaceFirst("-.*$","").split("[.-]",4);
        for (int i=0;i<3;i++) {
            try {
                int x=i<a.length?Integer.parseInt(a[i]):0;
                int y=i<b.length?Integer.parseInt(b[i]):0;
                if (x!=y) return x>y;
            } catch (NumberFormatException ignored) { return false; }
        }
        return false;
    }
}
