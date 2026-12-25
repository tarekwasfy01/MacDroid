// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.Activity;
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
    private void openXcodeInstaller() {
            if (!Device.MAC.installed(this)) {
                Toast.makeText(this,"Install and start the macOS guest first",Toast.LENGTH_LONG).show();
                return;
            }
            android.app.ProgressDialog progress=new android.app.ProgressDialog(this);
            progress.setIndeterminate(true);
            progress.setMessage("Preparing the checksum-verified Xcode installer…");
            progress.setCancelable(false);
            progress.show();
            new Thread(() -> {
                java.io.ByteArrayOutputStream result=new java.io.ByteArrayOutputStream();
                int code=1;
                try { code=BuildProvider.executeNetwork(new org.json.JSONObject().put("action","xcode-install"),result); }
                catch (Exception error) { try { result.write(error.getMessage().getBytes("UTF-8")); } catch (Exception ignored) { } }
                final int status=code;
                final String text=result.toString();
                runOnUiThread(() -> {
                    progress.dismiss();
                    java.util.regex.Matcher match=java.util.regex.Pattern.compile("terminalSession=([a-f0-9]{32})").matcher(text);
                    if (status==0 && match.find()) startActivity(new Intent(this,GuestTerminalActivity.class)
                            .putExtra("terminalSession",match.group(1)));
                    else new android.app.AlertDialog.Builder(this).setTitle("Xcode installer")
                            .setMessage(text.isEmpty() ? "Could not start the Xcode installer." : text)
                            .setPositiveButton("Close",null).show();
                });
            },"MacDroid Xcode installer").start();
    }
    private String gb(long n) { return String.format(Locale.US,"%.1f GB",n/1e9); }
    @Override protected void onResume() {
        super.onResume();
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
            recreate();
        });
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
                startActivity(new Intent(this,MainActivity.class));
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
        line("XCODE SERVER",13,MINT,30).setLetterSpacing(.12f);
        boolean xcode = new File(home,"root/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild").isFile();
        line(xcode ? "Xcode found · Server checks latest on start" : "Latest Xcode setup required",20,LIGHT,5);
        line(mode.equals("xcode_server")
                ? (xcode ? "XcodeServer mode is selected. Start the server to verify Xcode and trim unused simulator data."
                         : "XcodeServer mode is selected. MacDroid can fetch the official XIP and guide Apple's sign-in in its guest terminal.")
                : "Use server-start from your Mac to select XcodeServer and start headless remote builds, or choose it here.",15,GRAY,8);
        button("Install latest Xcode",false,v -> openXcodeInstaller());
        button("Open guest terminal",false,v -> {
            if (!installed) { Toast.makeText(this,"Install and start the macOS guest first",Toast.LENGTH_LONG).show(); return; }
            startActivity(new Intent(this,GuestTerminalActivity.class));
        });
        button("Xcode setup steps",false,v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Set up the XcodeServer")
                .setMessage("1. Choose Install latest Xcode. MacDroid stages the checksum-verified xcodes helper and starts Apple's official XIP install.\n\n"+
                        "2. Enter Apple Account and two-factor responses in the guest terminal when requested. MacDroid does not save them.\n\n"+
                        "3. Run server-start again after installation to verify Xcode and finish server setup.\n\n"+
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
        line("MacDroid - XcodeServer 1.0.0\nGPL-3.0-or-later",12,GRAY,28);
        progressHandler.removeCallbacks(progressPoll);
        progressHandler.post(progressPoll);
        ReleaseChecker.check(this,false,this::showReleaseResult);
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

    private void startFirmwareDownload() {
        if (DownloadService.running()) {
            Toast.makeText(this,"A firmware download or installation is already running",Toast.LENGTH_SHORT).show();
            refreshTransferProgress();
            return;
        }
        try {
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
                    .setMessage("Starts an authenticated HTTPS job endpoint on this phone. Connect from the same LAN or an owner-managed VPN. Do not expose the port directly to the public internet.")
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
    }

    private void showNetworkAccessInfo(boolean justStarted) {
        if (!NetworkBuildService.isRunning(this)) {
            Toast.makeText(this,"Network server did not start. Check the app log.",Toast.LENGTH_LONG).show();
            return;
        }
        String info=NetworkBuildService.pairingInfo(this);
        String guide="MacDroid network access for Codex / Mac CLI\n\n"+info+
                "\n\nSet MACDROID_TOKEN and MACDROID_CERT_PIN from the values above, then run:\n"+
                "./tools/cli/macdroid --server https://<phone-ip>:8765 server-status\n"+
                "./tools/cli/macdroid --server https://<phone-ip>:8765 server-start\n\n"+
                "Use server-start/status/stop for the headless XcodeServer lifecycle; server-start selects XcodeServer automatically. Build workers start on demand; use guest-start only when you want the interactive Mac VM. Guest controls are guest-status, guest-start, guest-restart, and guest-stop. Use the same options for upload, schemes, resolve, build, archive, export, cancel, cancel-all, jobs, clean, log, and download. Keep the token private. Remote access from another network requires the phone and Mac to share a private VPN such as WireGuard or Tailscale.";
        new android.app.AlertDialog.Builder(this).setTitle(justStarted?"Network server is ready":"Network access")
                .setMessage(info+"\n\nUse a listed address on the same LAN or VPN. `server-start` selects XcodeServer mode. The bearer token grants build access; share it only with a trusted Mac/Codex session.")
                .setNeutralButton("Share Codex guide",(dialog,which) -> {
                    Intent share=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,guide);
                    startActivity(Intent.createChooser(share,"Share MacDroid connection guide"));
                })
                .setNegativeButton("Stop server",(dialog,which) -> NetworkBuildService.stop(this))
                .setPositiveButton("Done",null).show();
    }

    private void refreshTransferProgress() {
        if (transferBar == null || transferText == null) return;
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
