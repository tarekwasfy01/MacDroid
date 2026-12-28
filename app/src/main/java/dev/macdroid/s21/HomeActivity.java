// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import android.os.StatFs;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.util.Locale;

public class HomeActivity extends Activity {
    private boolean awaitingAppleDownload;
    @Override protected void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        if (state!=null) awaitingAppleDownload=state.getBoolean("awaitingAppleDownload",false);
    }

    @Override protected void onSaveInstanceState(android.os.Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("awaitingAppleDownload",awaitingAppleDownload);
    }
    private boolean setupDialogScheduled;
    private void offerSetupAfterInstall() {
        android.content.SharedPreferences prefs=getSharedPreferences("macdroid",MODE_PRIVATE);
        if (setupDialogScheduled || !prefs.getBoolean("pending_xcode_setup",false)
                || !Device.MAC.installed(this) || DownloadService.running() || DownloadService.installing()) return;
        setupDialogScheduled=true;
        prefs.edit().remove("pending_xcode_setup").apply();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (!isFinishing() && !isDestroyed()) showXcodeSetup();
        });
    }
    private void chooseXipOnDevice() {
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("*/*");
        try { startActivityForResult(picker,2710); }
        catch (android.content.ActivityNotFoundException e) {
            new android.app.AlertDialog.Builder(this).setMessage("No document picker is available.")
                    .setPositiveButton("Close",null).show();
        }
    }

    private void signInWithApple() {
        awaitingAppleDownload=true;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(
                    "https://developer.apple.com/download/all/?q=Xcode%2027.3")));
        } catch (android.content.ActivityNotFoundException e) {
            awaitingAppleDownload=false;
            Toast.makeText(this,"No browser is available.",Toast.LENGTH_LONG).show();
        }
    }

    private void retryDownloadedXip() {
        runXcodeSetupAction("xcode-expand-local","Expanding the downloaded XIP on this device. Keep MacDroid open…");
    }

    private void runXcodeSetupAction(String action,String detail) {
        android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.setMessage(detail);
        progress.show();
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
            int code=1;
            try {
                code=BuildProvider.executeNetwork(new org.json.JSONObject().put("action",action),result);
            }
            catch (Exception error) { try { result.write(String.valueOf(error.getMessage()).getBytes("UTF-8")); } catch (Exception ignored) { } }
            final int status=code;
            final String message=result.toString();
            runOnUiThread(() -> {
                progress.dismiss();
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                java.util.regex.Matcher match=java.util.regex.Pattern.compile("terminalSession=([a-f0-9]{32})").matcher(message);
                if (status==0 && match.find()) startActivity(new Intent(this,GuestTerminalActivity.class)
                        .putExtra("terminalSession",match.group(1)));
                else new android.app.AlertDialog.Builder(this).setTitle("Xcode setup failed")
                        .setMessage(message.isEmpty() ? "Could not start Xcode setup." : message)
                        .setPositiveButton("Close",null).show();
            });
        },"MacDroid local XIP expansion").start();
    }

    private void showXcodeSetup() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Choose how to install Xcode 27.3")
                .setItems(new String[]{"Download from Apple", "Sign in with Apple and download", "Choose Xcode XIP on device", "Retry downloaded XIP on device"},
                        (dialog,which) -> {
                    if (which==0) openXcodeInstaller();
                    else if (which==2) chooseXipOnDevice();
                    else if (which==3) retryDownloadedXip();
                    else signInWithApple();
                }).setNegativeButton("Later",null).show();
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (Device.current(this).ios()) InstallActivity.picked(this,requestCode,resultCode,data);
        if (requestCode!=2710 || resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        android.net.Uri uri=data.getData();
        android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
        progress.setTitle("Import Xcode");
        progress.setMessage("Reading the selected XIP…");
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setCancelable(false);
        progress.show();
        new Thread(() -> {
            String session=null, error=null;
            try (android.content.res.AssetFileDescriptor fd=getContentResolver().openAssetFileDescriptor(uri,"r")) {
                if (fd==null || fd.getLength()<1) throw new java.io.IOException("The document provider did not supply a file size.");
                long length=fd.getLength();
                java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
                try (java.io.InputStream input=new java.security.DigestInputStream(fd.createInputStream(),digest)) {
                    java.io.InputStream counted=new java.io.FilterInputStream(input) {
                        long count; int last=-1;
                        @Override public int read(byte[] b,int off,int len) throws java.io.IOException {
                            int n=super.read(b,off,len);
                            if (n>0) {
                                count+=n;
                                int percent=(int)(100.0*count/length);
                                if (percent!=last) { last=percent; runOnUiThread(() -> progress.setProgress(percent)); }
                            }
                            return n;
                        }
                    };
                    String id=java.util.UUID.randomUUID().toString().replace("-","");
                    BuildProvider.uploadXip(id,counted,length);
                    StringBuilder hash=new StringBuilder();
                    for (byte b:digest.digest()) hash.append(String.format(Locale.ROOT,"%02x",b & 255));
                    org.json.JSONObject request=new org.json.JSONObject().put("action","xcode-import")
                            .put("id",id).put("sha256",hash.toString());
                    java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
                    int code=BuildProvider.executeNetwork(request,result);
                    java.util.regex.Matcher match=java.util.regex.Pattern.compile("terminalSession=([a-f0-9]{32})")
                            .matcher(result.toString("UTF-8"));
                    if (code!=0 || !match.find()) throw new java.io.IOException("Could not start XIP installation.");
                    session=match.group(1);
                }
            } catch (Exception e) { error=e.getMessage(); }
            final String resultSession=session, resultError=error;
            runOnUiThread(() -> {
                progress.dismiss();
                if (resultSession!=null) startActivity(new Intent(this,GuestTerminalActivity.class)
                        .putExtra("terminalSession",resultSession));
                else new android.app.AlertDialog.Builder(this).setTitle("XIP import failed")
                        .setMessage(resultError==null ? "Import failed." : resultError).setPositiveButton("Close",null).show();
            });
        },"MacDroid XIP import").start();
    }
    private static final int REQUEST_NETWORK_ACCESS=7301;
    private LinearLayout column;
    private ProgressBar transferBar, transferSpinner;
    private TextView transferText, transferDetail, installAction;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private final Runnable progressPoll = new Runnable() {
        @Override public void run() {
            refreshTransferProgress();
            progressHandler.postDelayed(this,1000);
        }
    };
    private static final int LIGHT = 0xfff1f5fb, GRAY = 0xffabbccc, MINT = 0xff74e4c0;
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView line(String title, int size, int color, int gap) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0,dp(gap),0,0);
        t.setLineSpacing(dp(2),1);
        column.addView(t);
        return t;
    }
    private TextView button(String text, boolean primary, View.OnClickListener click) {
        TextView b = line(text,16,primary ? 0xff0a2423 : LIGHT,0);
        b.setGravity(android.view.Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(15));
        bg.setColor(primary ? MINT : 0xff23354a);
        b.setBackground(bg);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,dp(54));
        p.topMargin = dp(14);
        b.setLayoutParams(p);
        b.setOnClickListener(click);
        return b;
    }
    private void showScreenStreamingSettings() {
        android.content.SharedPreferences prefs=getSharedPreferences("macdroid",MODE_PRIVATE);
        String current=prefs.getString("screen_profile","sharp");
        String[] names={"Fast · H.264 · 1024 px · 30 fps", "High quality · H.264 · 1920 px · 30 fps", "HEVC · H.265 · up to 1600 px · 60 fps"};
        String[] values={"fast","sharp","hevc"};
        int selected=0;
        for (int i=0;i<values.length;i++) if (values[i].equals(current)) selected=i;
        new android.app.AlertDialog.Builder(this).setTitle("Display streaming")
                .setSingleChoiceItems(names,selected,(dialog,which) -> {
                    prefs.edit().putString("screen_profile",values[which]).apply();
                    Toast.makeText(this,"Display profile saved. Use the MacDroid screen command to apply it.",Toast.LENGTH_LONG).show();
                    dialog.dismiss();
                    recreate();
                })
                .setMessage("The profile is used by tools/cli/macdroid screen. USB ADB carries the encoded stream; the app keeps its normal guest display. HEVC uses the phone's hardware encoder when available.")
                .setNegativeButton("Close",null).show();
    }
    private void openXcodeInstaller() {
            if (!Device.MAC.installed(this)) {
                Toast.makeText(this,"Install and start the macOS guest first",Toast.LENGTH_LONG).show();
                return;
            }
            android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setIndeterminate(true);
        progress.setMessage("Connecting to Apple for Xcode 27.3…");
            progress.setCancelable(false);
            progress.show();
        Handler downloadHandler=new Handler(Looper.getMainLooper());
        Runnable poll=new Runnable() {
            @Override public void run() {
                if (!progress.isShowing()) return;
                long[] state=BuildProvider.xipProgress();
                if (state[1]>0) {
                    progress.setIndeterminate(false);
                    progress.setProgress((int)Math.min(100,100.0*state[0]/state[1]));
                }
                if (state[0]>0) progress.setMessage("Downloading Xcode 27.3 · "+gb(state[0]));
                downloadHandler.postDelayed(this,800);
            }
        };
        downloadHandler.post(poll);
            new Thread(() -> {
                java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
                int code=1;
                try { code=BuildProvider.executeNetwork(new org.json.JSONObject().put("action","xcode-install"),result); }
                catch (Exception error) { try { result.write(error.getMessage().getBytes("UTF-8")); } catch (Exception ignored) { } }
                final int status=code;
                final String text=result.toString();
                runOnUiThread(() -> {
                    downloadHandler.removeCallbacks(poll);
                    progress.dismiss();
                    java.util.regex.Matcher match=java.util.regex.Pattern.compile("terminalSession=([a-f0-9]{32})").matcher(text);
                    if (status==0 && match.find()) startActivity(new Intent(this,GuestTerminalActivity.class)
                            .putExtra("terminalSession",match.group(1)));
                    else new android.app.AlertDialog.Builder(this).setTitle("Xcode installer")
                            .setMessage(text.isEmpty() ? "Could not start the Xcode installer." : text)
                            .setPositiveButton("Apple sign in",(d,w) -> signInWithApple())
                            .setNegativeButton("Choose XIP",(d,w) -> chooseXipOnDevice())
                            .setNeutralButton("Close",null).show();
                });
            },"MacDroid Xcode installer").start();
    }
    private String gb(long n) { return String.format(Locale.US,"%.1f GB",n/1e9); }
    @Override protected void onResume() {
        super.onResume();
        offerSetupAfterInstall();
        if (awaitingAppleDownload) {
            awaitingAppleDownload=false;
            new android.app.AlertDialog.Builder(this).setTitle("Import downloaded Xcode")
                    .setMessage("After downloading the XIP from Apple, select it from your device.")
                    .setPositiveButton("Choose XIP", (d,w) -> chooseXipOnDevice())
                    .setNegativeButton("Later",null).show();
        }
        if (getIntent().getBooleanExtra("show_xcode_setup",false)) {
            getIntent().removeExtra("show_xcode_setup");
            new Handler(Looper.getMainLooper()).post(this::showXcodeSetup);
        }
        if (getIntent().getBooleanExtra("open_xcode_installer",false)) {
            getIntent().removeExtra("open_xcode_installer");
            new Handler(Looper.getMainLooper()).post(this::openXcodeInstaller);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff0e1929);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(24),dp(48),dp(24),dp(46));
        scroll.addView(column);
        setContentView(scroll);
        if (Device.current(this).ios()) {
            line("MacDroid",28,LIGHT,0);
            line("iOS "+Device.current(this).version,24,LIGHT,14);
            button("Open iOS",true,v -> switchGuest(Device.PHONE));
            if (Device.current(this).installed(this))
                button("Install IPA",false,v -> InstallActivity.pick(this));
            line("IOS REMOTE CONTROL",13,MINT,28).setLetterSpacing(.12f);
            line("Control the guest root through MacDroid CLI and MCP over authorized ADB or paired HTTPS. Screen frames and input use the iOS guest panel link.",15,GRAY,5);
            button("Display streaming · "+getSharedPreferences("macdroid",MODE_PRIVATE).getString("screen_profile","fast"),false,v -> showScreenStreamingSettings());
            button("iOS control status",false,v -> localMcpAction("ios-status"));
            button("Mirrorcord on Mac",false,v -> new android.app.AlertDialog.Builder(this)
                    .setTitle("Mirrorcord on Mac")
                    .setItems(new String[]{"Check installation","Install","Open"},(dialog,which) -> {
                        String operation=new String[]{"status","install","open"}[which];
                        new Thread(() -> {
                            java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
                            try { MirrorcordHost.execute(getApplicationContext(),operation,result); }
                            catch (Exception error) {
                                try { result.write(error.toString().getBytes("UTF-8")); }
                                catch (java.io.IOException ignored) { }
                            }
                            String message=result.toString();
                            runOnUiThread(() -> new android.app.AlertDialog.Builder(this)
                                    .setTitle("Mirrorcord on Mac").setMessage(message)
                                    .setPositiveButton("Close",null).show());
                        },"Mirrorcord host request").start();
                    }).setNegativeButton("Close",null).show());
            button("Network access",false,v -> showNetworkAccess());
            button("iOS control commands",false,v -> new android.app.AlertDialog.Builder(this)
                    .setTitle("Control iOS from your Mac")
                    .setMessage("With authorized ADB, use tools/cli/macdroid ios-status, ios-install ./build/MyApp.ipa, ios-exec \"id\", and ios-screenshot > ios-screen.jpg. Run tools/cli/macdroid-mcp --serial DEVICE to expose iOS status, IPA install, root shell, screenshot, touch, and keyboard tools to an MCP client. The Mac iOS window supports click and keyboard input while it is focused. Start Network access to use the paired HTTPS MCP route from your LAN or private VPN. The guest root is separate from Android root.")
                    .setPositiveButton("Got it",null).show());
            button("Start macOS VM",false,v -> switchGuest(Device.MAC));
            // Keep the Mac and XcodeServer controls available when iOS was
            // selected last. The selected display must not hide a launch target.
        }
        File home = Device.MAC.home(this);
        boolean installed = Device.MAC.installed(this);
        File storageOverride = new File(home,"setup-ignore-space");
        boolean tryWithCurrentStorage = storageOverride.isFile();
        long free = new StatFs(home.getPath()).getAvailableBytes();
        long needed = Setup.storageNeeded(this);
        long missing = Math.max(0,needed-free);
        TextView brand = line("MacDroid - XcodeServer",28,LIGHT,0);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.graphics.drawable.Drawable logo = getDrawable(R.drawable.launcher_macdroid);
        logo.setBounds(0,0,dp(60),dp(60));
        brand.setCompoundDrawables(logo,null,null,null);
        brand.setCompoundDrawablePadding(dp(14));
        line(Build.MODEL+"   /   Android "+Build.VERSION.RELEASE,15,GRAY,3);
        android.content.SharedPreferences prefs = getSharedPreferences("macdroid",MODE_PRIVATE);
        String mode = prefs.getString("mode","mac_vm");
        line("CHOOSE YOUR MODE",13,MINT,24).setLetterSpacing(.12f);
        line("Use the Mac guest on your phone, or select XcodeServer to accept build jobs from your Mac.",15,GRAY,5);
        button(mode.equals("mac_vm") ? "Mac VM · Selected" : "Use Mac VM",mode.equals("mac_vm"),v -> {
            prefs.edit().putString("mode","mac_vm").apply();
            recreate();
        });
        button(mode.equals("xcode_server") ? "XcodeServer · Selected" : "Use XcodeServer",mode.equals("xcode_server"),v -> {
            prefs.edit().putString("mode","xcode_server").apply();
            getIntent().putExtra("show_xcode_setup",true);
            recreate();
        });
        button("Display streaming · "+prefs.getString("screen_profile","sharp"),false,v -> showScreenStreamingSettings());
        line("MAC GUEST",13,MINT,30).setLetterSpacing(.12f);
        line("macOS "+Device.MAC.version,25,LIGHT,5);
        addTransferProgress();
        if (!installed) {
            line(gb(free)+" free  ·  "+gb(needed)+(tryWithCurrentStorage ? " recommended peak" : " peak estimate"),16,LIGHT,14);
            ProgressBar bar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            bar.setProgress((int)Math.min(100,100*free/Math.max(1,needed)));
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
            column.addView(bar,-1,dp(24));
            line(missing>0 ? (tryWithCurrentStorage
                    ? "Trying with current storage. Downloads can resume; if installation runs out of space, free more and retry."
                    : "The installer estimates another "+gb(missing)+" may be needed at peak. You can free space or try with current storage.")
                    : "Ready to download the firmware and install the macOS guest.",16,GRAY,4);
        } else {
            line("System files found",16,MINT,8);
            line("First macOS login: darwin / darwin",14,GRAY,2);
            line(Gpu.cpuChosen(this)
                    ? "CPU fallback is enabled; hardware acceleration will still be tried first."
                    : "Graphics: hardware acceleration when available; CPU fallback is enabled if the Mac guest GPU cannot start.",
                    14,GRAY,5);
        }
        String installLabel = installed ? "Start Mac"
                : missing>0 && !tryWithCurrentStorage ? "Try with current storage & install" : "Install macOS";
        installAction=button(installLabel,true,v -> {
            if (Device.MAC.installed(this)) {
                switchGuest(Device.MAC);
            } else if (missing>0 && !storageOverride.isFile()) {
                new android.app.AlertDialog.Builder(this)
                        .setTitle("Try with current storage?")
                        .setMessage("MacDroid uses the real free space. The firmware download can resume after storage runs out. If installation runs out of space, free more and retry; the install phase starts again from the beginning.")
                        .setNegativeButton("Cancel",null)
                        .setPositiveButton("Try and install",(dialog,which) -> {
                            try {
                                storageOverride.createNewFile();
                                startFirmwareDownload();
                            } catch (java.io.IOException error) {
                                Toast.makeText(this,"Could not save the storage choice",Toast.LENGTH_LONG).show();
                            }
                        }).show();
            } else {
                startFirmwareDownload();
            }
        });
        button("Set up or open iOS",false,v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Switch to iOS?")
                .setMessage("MacDroid starts the iOS guest in its own Android process so the macOS and Xcode guest can remain active. Both guests share the Poco’s memory and GPU resources.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Switch",(dialog,which) -> switchGuest(Device.PHONE)).show());
        line("XCODE SERVER",13,MINT,30).setLetterSpacing(.12f);
        boolean xcode = new File(home,"root/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild").isFile();
        line(xcode ? "Xcode found · Server checks latest on start" : "Latest Xcode setup required",20,LIGHT,5);
        line(mode.equals("xcode_server")
                ? (xcode ? "XcodeServer mode is selected. Start the server to verify Xcode and trim unused simulator data."
                         : "XcodeServer mode is selected. MacDroid can fetch the official XIP and guide Apple's sign-in in its guest terminal.")
                : "Use server-start from your Mac to select XcodeServer and start headless remote builds, or choose it here.",15,GRAY,8);
        button("Start XcodeServer",true,v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Start XcodeServer?")
                .setMessage("Starts authenticated network access and Local MCP with guest file and shell control. When the latest Xcode is verified, setup removes unused CoreSimulator runtime data. Simulator builds will be unavailable. Use a private LAN or VPN.")
                .setNegativeButton("Cancel",null).setPositiveButton("Start",(d,w) -> {
                    if (Build.VERSION.SDK_INT>=36 && checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                        requestPermissions(new String[]{"android.permission.ACCESS_LOCAL_NETWORK"},REQUEST_SERVER_START);
                    else {
                        openMacPanel();
                        runServerAction("server-start");
                    }
                }).show());
        button("Stop XcodeServer",false,v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Stop XcodeServer?")
                .setMessage("Stops active builds, the Mac guest and network access.")
                .setNegativeButton("Cancel",null).setPositiveButton("Stop",(d,w) -> runServerAction("server-stop")).show());
        button("Set up Xcode 27.3",false,v -> showXcodeSetup());
        if (xcode) button("Complete Xcode setup",false,v ->
                runXcodeSetupAction("xcode-complete-setup","Preparing Xcode in the guest…"));
        button("Import an existing Xcode XIP",false,v -> {
            chooseXipOnDevice();
        });
        button("Download Xcode from Apple link",false,v -> {
            EditText link=new EditText(this);
            link.setHint("Authorized Apple HTTPS XIP link");
            link.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            new android.app.AlertDialog.Builder(this).setTitle("Apple XIP download").setView(link)
                    .setMessage("Use an authorized Apple download URL. The Poco downloads it directly.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Download",(dialog,which) -> {
                String url=link.getText().toString().trim(); link.setText("");
                if (url.isEmpty()) return;
                android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
                progress.setIndeterminate(true); progress.setMessage("Downloading Xcode on the Poco…");
                progress.setCancelable(false); progress.show();
                new Thread(() -> {
                    java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
                    int code=1;
                    try {
                        org.json.JSONObject request=new org.json.JSONObject();
                        request.put("action","xcode-fetch");
                        request.put("id",java.util.UUID.randomUUID().toString().replace("-",""));
                        request.put("url",url);
                        code=BuildProvider.executeNetwork(request,result);
                    } catch (Exception ignored) { }
                    final int status=code;
                    runOnUiThread(() -> {
                        progress.dismiss();
                        String message=result.toString();
                        java.util.regex.Matcher m=java.util.regex.Pattern.compile("terminalSession=([a-f0-9]{32})").matcher(message);
                        if (status==0 && m.find()) startActivity(new Intent(this,GuestTerminalActivity.class)
                                .putExtra("terminalSession",m.group(1)));
                        else new android.app.AlertDialog.Builder(this).setTitle("Apple download")
                                .setMessage(message.isEmpty() ? "Download failed." : message).setPositiveButton("Close",null).show();
                    });
                },"MacDroid Apple download").start();
            }).show();
        });

        button("Open guest terminal",false,v -> {
            if (!installed) { Toast.makeText(this,"Install and start the macOS guest first",Toast.LENGTH_LONG).show(); return; }
            startActivity(new Intent(this,GuestTerminalActivity.class));
        });
        button("Xcode setup steps",false,v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Set up the XcodeServer")
                .setMessage("1. Choose Set up Xcode 27.3. Download from Apple, sign in on Apple's website, or choose an XIP already on this device.\n\n"+
                        "2. After Apple sign-in, download the XIP and select it in MacDroid. Apple handles your password and two-factor authentication in the browser.\n\n"+
                        "3. Watch the installation in the guest terminal. Run server-start after installation to verify Xcode and finish server setup.\n\n"+
                        "Xcode 27 requires macOS Tahoe 26.6 or later and Apple silicon. The guest must pass Apple's compatibility checks; MacDroid does not spoof them.")
                .setPositiveButton("Got it",null).show());
        File jobs = new File(getFilesDir(),"inbox");
        String[] list = jobs.list((dir,name) -> name.matches("[a-f0-9]{32}"));
        line("Uploaded projects   "+(list == null ? 0 : list.length),15,LIGHT,14);
        File demos = new File(getFilesDir(),"simulation/inbox");
        String[] reports = demos.list((dir,name) -> name.matches("[a-f0-9]{32}"));
        if (reports != null && reports.length > 0) {
            line("Simulation projects   "+reports.length,15,GRAY,8);
        }
        button("ADB settings",false,v -> {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }
            catch (android.content.ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });
        button("Network access",false,v -> showNetworkAccess());
        button("Xcode workflows & SMB",false,v -> startActivity(new Intent(this,WorkflowActivity.class)));
        button("Check Xcode & FSEvents",false,v -> runFseventsCheck());
        button("Local MCP server",false,v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Local MCP server")
                .setMessage("Start the authenticated loopback MCP server in macOS. Full mode allows file changes and shell commands with the guest user's permissions. No tunnel is used.")
                .setPositiveButton("Start full access",(d,w) -> localMcpAction("mcp-start"))
                .setNegativeButton("Stop",(d,w) -> localMcpAction("mcp-stop"))
                .setNeutralButton("Status",(d,w) -> localMcpAction("mcp-status")).show());
        button("Refresh status",false,v -> recreate());
        button("Check for updates",false,v -> {
            Toast.makeText(this,"Checking GitHub releases…",Toast.LENGTH_SHORT).show();
            ReleaseChecker.check(this,true,this::showReleaseResult);
        });
        button("Third-party licenses",false,v -> {
            try (java.io.InputStream input=getAssets().open("third_party_licenses/xcodes-MIT.txt")) {
                java.io.ByteArrayOutputStream license=new java.io.ByteArrayOutputStream();
                byte[] buffer=new byte[2048]; int count;
                while ((count=input.read(buffer))!=-1) license.write(buffer,0,count);
                new android.app.AlertDialog.Builder(this).setTitle("xcodes · MIT License")
                        .setMessage(license.toString("UTF-8")).setPositiveButton("Close",null).show();
            } catch (java.io.IOException error) {
                Toast.makeText(this,"License notice is unavailable",Toast.LENGTH_LONG).show();
            }
        });
        line("MacDroid - XcodeServer "+AppInfo.currentVersion(this)+"\nGPL-3.0-or-later",12,GRAY,28);
        progressHandler.removeCallbacks(progressPoll);
        progressHandler.post(progressPoll);
        ReleaseChecker.check(this,false,this::showReleaseResult);
    }

    private static final int REQUEST_SERVER_START=2711;

    private void openMacPanel() {
        MainActivity.openGuest(this, Device.MAC);
    }

    private void runServerAction(String action) {
        android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.setMessage(action.equals("server-start") ? "Starting XcodeServer…" : "Stopping XcodeServer…");
        progress.show();
        android.os.Handler progressHandler=new android.os.Handler(getMainLooper());
        Runnable update=new Runnable() {
            public void run() {
                if (!progress.isShowing()) return;
                long total=MetalAssets.total, downloaded=MetalAssets.downloaded;
                if (total>0) progress.setMessage("Downloading Apple Metal toolchain… "+(downloaded*100/total)+"%");
                else if (downloaded>0) progress.setMessage("Downloading Apple Metal toolchain…");
                progressHandler.postDelayed(this,500);
            }
        };
        progressHandler.post(update);
        new Thread(() -> {
            java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
            int code=1;
            try { code=BuildProvider.executeNetwork(new org.json.JSONObject().put("action",action),result); }
            catch (Exception error) {
                try { result.write(String.valueOf(error.getMessage()).getBytes("UTF-8")); }
                catch (java.io.IOException ignored) { }
            }
            final int status=code;
            final String message=result.toString();
            runOnUiThread(() -> {
                progress.dismiss();
                if (isFinishing() || isDestroyed()) return;
                java.util.regex.Matcher terminal=java.util.regex.Pattern.compile("terminalSession=([a-f0-9]{32})").matcher(message);
                if (status==0 && terminal.find()) {
                    startActivity(new Intent(this,GuestTerminalActivity.class).putExtra("terminalSession",terminal.group(1)));
                    return;
                }
                new android.app.AlertDialog.Builder(this).setTitle("XcodeServer")
                        .setMessage("Exit: "+status+"\n\n"+message+"\nKeep pairing credentials private.")
                        .setPositiveButton("Close",null).show();
            });
        },"MacDroid XcodeServer control").start();
    }

    private void runFseventsCheck() {
        android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
        progress.setIndeterminate(true);
        progress.setCancelable(false);
        progress.setMessage("Checking the Xcode worker and FSEvents…");
        progress.show();
        new Thread(() -> {
            java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
            int code=1;
            try {
                code=BuildProvider.executeNetwork(new org.json.JSONObject().put("action","fsevents-check"),result);
            } catch (Exception error) {
                try { result.write(String.valueOf(error.getMessage()).getBytes("UTF-8")); }
                catch (java.io.IOException ignored) { }
            }
            final int status=code;
            final String message=result.toString();
            runOnUiThread(() -> {
                progress.dismiss();
                if (isFinishing() || isDestroyed()) return;
                new android.app.AlertDialog.Builder(this).setTitle("Xcode & FSEvents")
                        .setMessage("Worker exit: "+status+"\n\n"+message)
                        .setPositiveButton("Close",null).show();
            });
        },"MacDroid FSEvents check").start();
    }

    private void localMcpAction(String action) {
        new Thread(() -> {
            java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
            try {
                BuildProvider.executeNetwork(new org.json.JSONObject().put("action",action),result);
            } catch (Exception e) {
                result.reset();
                try { result.write("Local MCP operation failed.".getBytes("UTF-8")); } catch (java.io.IOException ignored) { }
            }
            String message=result.toString();
            runOnUiThread(() -> new android.app.AlertDialog.Builder(this).setTitle("Local MCP server")
                    .setMessage(message+"\nUse the MacDroid CLI over ADB to connect locally.")
                    .setPositiveButton("Close",null).show());
        },"MacDroid local MCP control").start();
    }

    private void showReleaseResult(String version,String releaseUrl,String error) {
        if (error!=null) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("GitHub update check unavailable")
                    .setMessage(error+". Open the releases page in your signed-in browser to check manually.")
                    .setNegativeButton("Close",null)
                    .setPositiveButton("Open GitHub",(dialog,which) -> AppInfo.open(this,"https://github.com/tarekwasfy01/MacDroid/releases"))
                    .show();
        } else if (version==null) {
            Toast.makeText(this,"MacDroid is up to date",Toast.LENGTH_SHORT).show();
        } else {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("MacDroid "+version+" is available")
                    .setMessage("Open the GitHub release page to review and download the update. Android will ask you to confirm installation. Updating MacDroid in place keeps its app data, including the installed macOS guest, when the release uses the same signing key.")
                    .setNegativeButton("Later",null)
                    .setPositiveButton("View release",(dialog,which) -> AppInfo.open(this,releaseUrl))
                    .show();
        }
    }

    private void addTransferProgress() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        transferSpinner = new ProgressBar(this,null,android.R.attr.progressBarStyleSmall);
        row.addView(transferSpinner,new LinearLayout.LayoutParams(dp(24),dp(24)));
        transferText = new TextView(this);
        transferText.setTextColor(LIGHT);
        transferText.setTextSize(15);
        transferText.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(0,-2,1);
        title.leftMargin = dp(12);
        row.addView(transferText,title);
        column.addView(row);
        transferBar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        transferBar.setMax(1000);
        transferBar.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        LinearLayout.LayoutParams barLayout = new LinearLayout.LayoutParams(-1,dp(22));
        barLayout.topMargin = dp(8);
        column.addView(transferBar,barLayout);
        transferDetail = line("",14,GRAY,3);
        refreshTransferProgress();
    }

    private boolean switchingGuest;

    private void switchGuest(Device target) {
        if (switchingGuest || DownloadService.running() || DownloadService.installing()) {
            Toast.makeText(this,"Wait for firmware setup to finish before switching guests",Toast.LENGTH_LONG).show();
            return;
        }
        if (target.installed(getApplicationContext())) {
            MainActivity.openGuest(this, target);
            return;
        }
        switchingGuest=true;
        Context app=getApplicationContext();
        new Thread(() -> {
            try {
                Device.select(app,target);
                if (target.installed(app)) IosGuestRuntimeService.start(app,target);
            } finally {
                runOnUiThread(() -> {
                    switchingGuest=false;
                    if (isFinishing() || isDestroyed()) return;
                    // Launch a fresh panel for the requested guest even if an old
                    // panel is still on the task stack. Its layout is chosen in onCreate.
                    if (Device.current(app) != target) {
                        Toast.makeText(this,"Could not save guest selection",Toast.LENGTH_LONG).show();
                        recreate();
                        return;
                    }
                    recreate();
                    if (target.installed(app)) {
                        Intent panel = new Intent(this,MainActivity.class);
                        panel.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        startActivity(panel);
                    }
                });
            }
        },"MacDroid guest selection").start();
    }

    private void startFirmwareDownload() {
        if (DownloadService.running()) {
            Toast.makeText(this,"A firmware download or installation is already running",Toast.LENGTH_SHORT).show();
            refreshTransferProgress();
            return;
        }
        try {
            android.content.SharedPreferences prefs=getSharedPreferences("macdroid",MODE_PRIVATE);
            if ("xcode_server".equals(prefs.getString("mode","mac_vm")))
                prefs.edit().putBoolean("pending_xcode_setup",true).apply();
            DownloadService.start(this);
            if (installAction != null) installAction.setEnabled(false);
        } catch (RuntimeException error) {
            if (installAction != null) installAction.setEnabled(true);
            Toast.makeText(this,"Could not start the firmware download: "+error.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    private void showNetworkAccess() {
        if (!NetworkBuildService.isRunning(this)) {
            new android.app.AlertDialog.Builder(this).setTitle("Start MacDroid network server?")
                    .setMessage(Device.current(this).ios()
                            ? "Starts certificate-pinned HTTPS access to the selected iOS guest. Paired clients can run guest-root commands, request screenshots, send panel input, and use the iOS MCP tools. Use a trusted LAN or private VPN; keep the bearer token secret."
                            : "Starts authenticated HTTPS access on this phone. Paired clients can use the guest terminal and, while Local MCP is running, its full file and command access. Use a private LAN or VPN.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Start server",(dialog,which) -> {
                        if (Build.VERSION.SDK_INT>=36 && checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                            requestPermissions(new String[]{"android.permission.ACCESS_LOCAL_NETWORK"},REQUEST_NETWORK_ACCESS);
                        else startNetworkServer();
                    }).show();
        } else showNetworkAccessInfo(false);
    }

    private void startNetworkServer() {
        try {
            NetworkBuildService.start(this);
            progressHandler.postDelayed(() -> showNetworkAccessInfo(true),1500);
        } catch (RuntimeException error) {
            Toast.makeText(this,"Could not start network access: "+error.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if (requestCode==REQUEST_NETWORK_ACCESS) {
            if (grantResults.length>0 && grantResults[0]==android.content.pm.PackageManager.PERMISSION_GRANTED) startNetworkServer();
            else Toast.makeText(this,"Local network permission is required for Network access",Toast.LENGTH_LONG).show();
        }
        if (requestCode==REQUEST_SERVER_START) {
            if (grantResults.length>0 && grantResults[0]==android.content.pm.PackageManager.PERMISSION_GRANTED) {
                openMacPanel();
                runServerAction("server-start");
            } else Toast.makeText(this,"Local network permission is required for XcodeServer",Toast.LENGTH_LONG).show();
        }
    }

    private void showNetworkAccessInfo(boolean justStarted) {
        if (!NetworkBuildService.isRunning(this)) {
            Toast.makeText(this,"Network server did not start. Check the app log.",Toast.LENGTH_LONG).show();
            return;
        }
        String info=NetworkBuildService.pairingInfo(this);
        String guide=Device.current(this).ios()
                ? "MacDroid iOS guest control for Codex / Mac CLI\n\n"+info+
                    "\n\nUse the pinned CLI/MCP transport:\n"+
                    "./tools/cli/macdroid --server https://<phone-ip>:8765 ios-status\n"+
                    "./tools/cli/macdroid --server https://<phone-ip>:8765 ios-install ./build/MyApp.ipa\n"+
                    "./tools/cli/macdroid --server https://<phone-ip>:8765 ios-exec 'id'\n"+
                    "./tools/cli/macdroid --server https://<phone-ip>:8765 ios-screenshot > ios-screen.jpg\n"+
                    "./tools/cli/macdroid-mcp --server https://<phone-ip>:8765\n\n"+
                    "The token grants root-level control of the iOS guest filesystem and processes. It does not grant Android root. Keep the token private and use a trusted LAN or private VPN."
                : "MacDroid network access for Codex / Mac CLI\n\n"+info+
                "\n\nSet MACDROID_TOKEN and MACDROID_CERT_PIN from the values above, then run:\n"+
                "./tools/cli/macdroid --server https://<phone-ip>:8765 server-status\n"+
                "./tools/cli/macdroid --server https://<phone-ip>:8765 server-start\n\n"+
                "Use server-start/status/stop for the headless XcodeServer lifecycle; server-start selects XcodeServer automatically. Build workers start on demand; use guest-start only when you want the interactive Mac VM. Guest controls are guest-status, guest-start, guest-restart, and guest-stop. Use the same options for upload, schemes, resolve, build, archive, export, cancel, cancel-all, jobs, clean, log, and download. Keep the token private. Remote access from another network requires the phone and Mac to share a private VPN such as WireGuard or Tailscale.";
        new android.app.AlertDialog.Builder(this).setTitle(justStarted?"Network server is ready":"Network access")
                .setMessage(info+"\n\nUse a listed address on the same LAN or VPN. The bearer token authorizes builds, terminal access and any active MCP tools. Keep it private.")
                .setNeutralButton("Share Codex guide",(dialog,which) -> {
                    Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,guide);
                    startActivity(Intent.createChooser(share,"Share MacDroid connection guide"));
                })
                .setNegativeButton("Stop server",(dialog,which) -> NetworkBuildService.stop(this))
                .setPositiveButton("Done",null).show();
    }

    private void refreshTransferProgress() {
        if (transferBar == null || transferText == null) return;
        offerSetupAfterInstall();
        boolean installed = Device.MAC.installed(this);
        if (installed && installAction != null) installAction.setText("Start Mac");
        boolean downloading = DownloadService.running();
        boolean installing = DownloadService.installing();
        if (installAction != null) installAction.setEnabled(!downloading && !installing);
        FirmwareDownload.Status download = FirmwareDownload.status;
        FirmwareInstall.Status install = FirmwareInstall.status;
        if (!downloading && !installing && (download.phase == FirmwareDownload.Phase.CONNECTING
                || download.phase == FirmwareDownload.Phase.DOWNLOADING
                || download.phase == FirmwareDownload.Phase.WAITING)) {
            download.phase = FirmwareDownload.downloaded(this)
                    ? FirmwareDownload.Phase.DONE : FirmwareDownload.Phase.PAUSED;
        }
        long total = Math.max(1,FirmwareDownload.total(this));
        long done = downloading ? download.done : FirmwareDownload.have(this);
        boolean installFailed = install.phase == FirmwareInstall.Phase.FAILED;
        boolean failed = download.phase == FirmwareDownload.Phase.FAILED || installFailed;
        boolean visible = downloading || installing || done > 0 || failed
                || download.phase == FirmwareDownload.Phase.PAUSED;
        transferBar.setVisibility(visible ? View.VISIBLE : View.GONE);
        transferText.setVisibility(visible ? View.VISIBLE : View.GONE);
        transferDetail.setVisibility(visible ? View.VISIBLE : View.GONE);
        transferSpinner.setVisibility(downloading || installing ? View.VISIBLE : View.GONE);
        if (!visible) return;
        int permille;
        String title;
        String detail = "";
        if (installing) {
            permille = (int)Math.min(1000,install.done * 1000 / Math.max(1,FirmwareInstall.total()));
            title = "Installing macOS · "+(permille / 10)+"%";
            detail = FirmwareInstall.progressDetail(this);
        } else {
            permille = (int)Math.min(1000,done * 1000 / total);
            title = "Firmware download · "+(permille / 10)+"%  ("+Setup.bytes(done)+" / "+Setup.bytes(total)+")";
            switch (download.phase) {
                case CONNECTING: detail = "Connecting to Apple's firmware server…"; break;
                case DOWNLOADING: detail = download.speed > 0
                        ? Setup.bytes((long)download.speed)+"/s · about "+Setup.duration(this,(long)((total-done)/download.speed))+" left"
                        : "Downloading firmware…"; break;
                case WAITING: detail = "Connection interrupted · retrying in "+download.retryIn+"s"; break;
                case VERIFYING: detail = "Verifying downloaded firmware…"; break;
                case PAUSED: detail = "Download paused · progress is saved"; break;
                case FAILED: detail = download.noSpace
                        ? "Storage is full · free space, then resume the download"
                        : "Download failed · "+String.valueOf(download.error); break;
                default: detail = installFailed
                        ? "Install stopped · free space, then retry. The install phase restarts from the beginning."
                        : "Firmware is ready for installation."; break;
            }
        }
        if (installed && !downloading && !installing) {
            transferBar.setVisibility(View.GONE);
            transferText.setVisibility(View.GONE);
            transferDetail.setVisibility(View.GONE);
            transferSpinner.setVisibility(View.GONE);
            return;
        }
        transferBar.setProgress(permille);
        transferText.setText(title);
        transferDetail.setText(detail);
        transferDetail.setTextColor(failed ? 0xffffb1a8 : GRAY);
    }

    @Override protected void onPause() {
        progressHandler.removeCallbacks(progressPoll);
        super.onPause();
    }
}
