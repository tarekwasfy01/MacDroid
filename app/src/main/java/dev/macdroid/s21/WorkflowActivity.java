// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Phone controls for saved Xcode workflows and SMB sources. */
public final class WorkflowActivity extends Activity {
    private LinearLayout body;
    private EditText id,project,mount,url,scheme,configuration,result,derived,deployment,repo,branch,export;
    private Spinner sdk,action;
    private CheckBox signing,watch;
    private TextView status;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh=new Runnable() {
        public void run() { if (status!=null) status.setText(WorkflowService.status()); handler.postDelayed(this,1500); }
    };
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll=new ScrollView(this); body=new LinearLayout(this); body.setOrientation(1);
        int pad=(int)(16*getResources().getDisplayMetrics().density); body.setPadding(pad,pad,pad,pad);
        scroll.addView(body); setContentView(scroll);
        label("Xcode workflows",24);
        label("Build projects from an SMB share or an existing guest path.",15);
        status=label(WorkflowService.status(),15);
        button("Saved workflows",v->saved());
        id=field("Workflow ID","ios-release");
        project=field("Guest project or workspace path","/Volumes/ProjectShare/MyApp/MyApp.xcworkspace");
        mount=field("SMB mount path (optional for local projects)","/Volumes/ProjectShare");
        url=field("SMB URL (optional, no password)","smb://builder@192.168.1.20/ProjectShare");
        scheme=field("Xcode scheme","MyApp");
        sdk=choice("SDK",new String[]{"iphoneos","macosx"});
        action=choice("Action",new String[]{"build","archive"});
        configuration=field("Configuration","Release");
        deployment=field("Deployment target (optional)","");
        result=field("Result folder","/Users/darwin/MacDroid/WorkflowResults");
        derived=field("DerivedData folder on guest disk","/Users/darwin/MacDroid/WorkflowDerivedData");
        signing=new CheckBox(this); signing.setText("Allow signing using guest identities"); body.addView(signing);
        export=field("ExportOptions.plist guest path (optional, signed archives)","");
        label("Optional GitHub source and polling",18);
        repo=field("Public GitHub repository","owner/repository");
        branch=field("GitHub branch","main");
        watch=new CheckBox(this); watch.setText("Build when the public branch changes"); body.addView(watch);
        label("For GitHub, leave SMB fields empty and use /Users/darwin/MacDroid/Repositories/WORKFLOW_ID/… as the project path. Android checks approximately every 15 minutes.",14);
        button("Save workflow",v->save());
        button("Run saved workflow",v->{ try { WorkflowService.start(this,id.getText().toString().trim()); toast("Workflow started"); } catch(Exception e) { error(e); } });
        button("View log",v->log());
        button("View run history",v->{ try {
            String key=value(id);
            String poll=getSharedPreferences("workflow_revisions",MODE_PRIVATE).getString("poll_"+key,"No GitHub check yet.");
            new AlertDialog.Builder(this).setTitle("Run history").setMessage(poll+"\n\n"+WorkflowService.history(this,key).toString(2))
                    .setPositiveButton("Close",null).show();
        } catch(Exception e) { error(e); } });
        button("Cancel running workflow",v->{ try { WorkflowService.cancel(id.getText().toString().trim()); toast("Cancellation requested"); } catch(Exception e) { error(e); } });
        button("Delete saved workflow",v->new AlertDialog.Builder(this).setMessage("Delete this saved workflow definition?")
                .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                    try { WorkflowService.delete(this,id.getText().toString().trim()); toast("Deleted"); } catch(Exception e) { error(e); }
                }).show());
        button("Share workflow JSON",v->{ try {
            JSONObject w=definition(); Intent share=new Intent(Intent.ACTION_SEND).setType("application/json")
                    .putExtra(Intent.EXTRA_TEXT,w.toString(2)); startActivity(Intent.createChooser(share,"Share workflow"));
        } catch(Exception e) { error(e); } });
        button("Import workflow JSON",v->{
            EditText input=new EditText(this); input.setMinLines(6); input.setGravity(48);
            new AlertDialog.Builder(this).setTitle("Paste workflow JSON").setView(input)
                    .setNegativeButton("Cancel",null).setPositiveButton("Load",(d,w)->{
                        try { populate(WorkflowService.validate(new JSONObject(input.getText().toString()))); } catch(Exception e) { error(e); }
                    }).show();
        });
        button("Back",v->finish());
    }
    @Override protected void onResume() { super.onResume(); handler.post(refresh); }
    @Override protected void onPause() { handler.removeCallbacks(refresh); super.onPause(); }
    private TextView label(String s,int size) { TextView t=new TextView(this); t.setText(s); t.setTextSize(size); body.addView(t); return t; }
    private EditText field(String title,String hint) {
        label(title,14); EditText t=new EditText(this); t.setSingleLine(true); t.setHint(hint); body.addView(t); return t;
    }
    private Spinner choice(String title,String[] values) {
        label(title,14); Spinner s=new Spinner(this); s.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values)); body.addView(s); return s;
    }
    private void button(String title,View.OnClickListener click) { Button b=new Button(this); b.setText(title); b.setOnClickListener(click); body.addView(b); }
    private String value(EditText e) { return e.getText().toString().trim(); }
    private String or(EditText e,String fallback) { String s=value(e); return s.isEmpty()?fallback:s; }
    private JSONObject definition() throws Exception {
        JSONObject w=new JSONObject().put("version",1).put("id",value(id)).put("project",value(project))
                .put("mount",value(mount)).put("shareURL",value(url)).put("scheme",value(scheme))
                .put("sdk",sdk.getSelectedItem()).put("action",action.getSelectedItem())
                .put("configuration",or(configuration,"Release")).put("deployment",value(deployment))
                .put("resultRoot",or(result,"/Users/darwin/MacDroid/WorkflowResults"))
                .put("derivedData",or(derived,"/Users/darwin/MacDroid/WorkflowDerivedData"))
                .put("githubRepo",value(repo)).put("branch",or(branch,"main")).put("watchGitHub",watch.isChecked())
                .put("exportOptions",value(export))
                .put("allowSigning",signing.isChecked());
        return WorkflowService.validate(w);
    }
    private void populate(JSONObject w) {
        id.setText(w.optString("id")); project.setText(w.optString("project")); mount.setText(w.optString("mount"));
        url.setText(w.optString("shareURL")); scheme.setText(w.optString("scheme"));
        sdk.setSelection(w.optString("sdk").equals("macosx")?1:0);
        action.setSelection(w.optString("action").equals("archive")?1:0);
        configuration.setText(w.optString("configuration","Release")); deployment.setText(w.optString("deployment"));
        result.setText(w.optString("resultRoot")); derived.setText(w.optString("derivedData")); signing.setChecked(w.optBoolean("allowSigning"));
        repo.setText(w.optString("githubRepo")); branch.setText(w.optString("branch","main")); watch.setChecked(w.optBoolean("watchGitHub"));
        export.setText(w.optString("exportOptions"));
    }
    private void save() { try { WorkflowService.save(this,definition()); toast("Workflow saved"); } catch(Exception e) { error(e); } }
    private void saved() {
        try {
            JSONArray list=WorkflowService.list(this); String[] names=new String[list.length()];
            for(int i=0;i<names.length;i++) names[i]=list.getJSONObject(i).getString("id");
            if(names.length==0) { toast("No saved workflows"); return; }
            new AlertDialog.Builder(this).setTitle("Saved workflows").setItems(names,(d,i)->{
                try { populate(WorkflowService.load(this,names[i])); } catch(Exception e) { error(e); }
            }).setNegativeButton("Close",null).show();
        } catch(Exception e) { error(e); }
    }
    private void log() { try {
        String s=WorkflowService.log(this,value(id));
        new AlertDialog.Builder(this).setTitle("Workflow log").setMessage(s.isEmpty()?"No log yet.":s)
                .setPositiveButton("Close",null).show();
    } catch(Exception e) { error(e); } }
    private void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    private void error(Exception e) { new AlertDialog.Builder(this).setTitle("Workflow error").setMessage(String.valueOf(e.getMessage())).setPositiveButton("Close",null).show(); }
}
