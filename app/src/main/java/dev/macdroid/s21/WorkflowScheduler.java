// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.job.*;
import android.content.*;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Periodically checks public GitHub branches and runs changed workflows. */
public final class WorkflowScheduler extends JobService {
    private static final int JOB=9321;
    private volatile boolean stopped;
    private volatile String running="";
    static void schedule(Context c) {
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        boolean enabled=false;
        try {
            JSONArray list=WorkflowService.list(c);
            for(int i=0;i<list.length();i++) enabled |= list.getJSONObject(i).optBoolean("watchGitHub",false);
        } catch(Exception ignored) { }
        if (!enabled) { scheduler.cancel(JOB); return; }
        if (scheduler.getPendingJob(JOB)!=null) return;
        scheduler.schedule(new JobInfo.Builder(JOB,new ComponentName(c,WorkflowScheduler.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L)
                .setPersisted(true).build());
    }
    private String revision(JSONObject w) throws Exception {
        String repo=WorkflowService.repository(w), branch=w.optString("branch","main");
        URL url=new URL("https://api.github.com/repos/"+repo+"/branches/"+Uri.encode(branch));
        HttpURLConnection conn=(HttpURLConnection)url.openConnection();
        conn.setConnectTimeout(15000); conn.setReadTimeout(15000);
        conn.setRequestProperty("Accept","application/vnd.github+json");
        conn.setRequestProperty("User-Agent","MacDroid-Workflow");
        try {
            if(conn.getResponseCode()!=200) throw new IOException("GitHub branch lookup failed: HTTP "+conn.getResponseCode());
            try(InputStream in=conn.getInputStream()) {
                ByteArrayOutputStream data=new ByteArrayOutputStream(); byte[] b=new byte[4096]; int n;
                while((n=in.read(b))!=-1) { if(data.size()+n>1024*1024) throw new IOException("GitHub response too large"); data.write(b,0,n); }
                String sha=new JSONObject(data.toString("UTF-8")).getJSONObject("commit").getString("sha");
                if(!sha.matches("[a-f0-9]{40}")) throw new IOException("Invalid GitHub revision");
                return sha;
            }
        } finally { conn.disconnect(); }
    }
    @Override public boolean onStartJob(JobParameters params) {
        stopped=false;
        new Thread(()->{
            try {
                JSONArray list=WorkflowService.list(this);
                SharedPreferences prefs=getSharedPreferences("workflow_revisions",MODE_PRIVATE);
                for(int i=0;i<list.length() && !stopped;i++) {
                    JSONObject w=list.getJSONObject(i);
                    if(!w.optBoolean("watchGitHub",false)) continue;
                    String key=w.getString("id");
                    try {
                        String sha=revision(w);
                        prefs.edit().putString("poll_"+key,"Checked "+new java.util.Date()).apply();
                        String marker=w.optString("githubRepo")+"/"+w.optString("branch","main")+"/"+sha;
                        if(marker.equals(prefs.getString(key,""))) continue;
                        running=key;
                        if(!stopped && WorkflowService.scheduled(this,key,sha)) prefs.edit().putString(key,marker).apply();
                    } catch(Exception e) {
                        prefs.edit().putString("poll_"+key,"Check failed: "+e.getMessage()).apply();
                        android.util.Log.w("MacDroid","Scheduled workflow failed for "+key,e);
                    } finally { running=""; }
                }
            } catch(Exception e) { android.util.Log.w("MacDroid","Workflow polling failed",e); }
            if(!stopped) jobFinished(params,false);
        },"MacDroid GitHub polling").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        stopped=true;
        String key=running;
        if(!key.isEmpty()) try { WorkflowService.cancel(key); } catch(Exception ignored) { }
        return true;
    }
}
