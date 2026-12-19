// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;

import android.os.StatFs;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.util.Locale;

public class HomeActivity extends Activity {
    private LinearLayout column;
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
    private void button(String text, boolean primary, View.OnClickListener click) {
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
    }
    private String gb(long n) { return String.format(Locale.US,"%.1f GB",n/1e9); }
    @Override protected void onResume() {
        super.onResume();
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
        if (!installed) {
            line(gb(free)+" free  ·  "+gb(needed)+(tryWithCurrentStorage ? " recommended peak" : " peak estimate"),16,LIGHT,14);
            ProgressBar bar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            bar.setProgress((int)Math.min(100,100*free/Math.max(1,needed)));
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
            column.addView(bar,-1,dp(24));
            line(missing>0 ? (tryWithCurrentStorage
                    ? "Trying with current storage. Downloads can resume; if installation runs out of space, free more and retry."
                    : "The installer estimates another "+gb(missing)+" may be needed at peak. You can free space or try with current storage.")
                    : "The setup assistant checks your device and guides you through installation.",16,GRAY,4);
        } else line("System files found",16,MINT,8);
        if (!installed && missing>0) button("Manage storage",true,v -> {
            try { startActivity(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); }
            catch (android.content.ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        });
        if (!installed && missing>0 && !tryWithCurrentStorage) button("Try with current storage",false,v -> {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Continue with limited storage?")
                    .setMessage("MacDroid will use the actual free space. Firmware downloads can resume after running out of space. If the install stage runs out of space, it must be retried after freeing more storage and will start that stage again.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Continue",(dialog,which) -> {
                        try {
                            storageOverride.createNewFile();
                            recreate();
                        } catch (java.io.IOException error) {
                            Toast.makeText(this,"Could not save the storage choice",Toast.LENGTH_LONG).show();
                        }
                    }).show();
        });
        button(installed ? "Start Mac" : "Open setup assistant",installed || missing==0 || tryWithCurrentStorage,
                v -> startActivity(new Intent(this,MainActivity.class)));
        line("XCODE SERVER",13,MINT,30).setLetterSpacing(.12f);
        boolean xcode = new File(home,"root/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild").isFile();
        line(xcode ? "Xcode found · Check with the CLI" : "Prepare Xcode in the Mac guest",20,LIGHT,5);
        line(mode.equals("xcode_server")
                ? "XcodeServer mode is selected. Control remote build jobs from your Mac over USB or wireless ADB."
                : "Select XcodeServer above when you want to control build jobs from your Mac over USB or wireless ADB.",15,GRAY,8);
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
        button("Refresh status",false,v -> recreate());
        line("MacDroid - XcodeServer 1.0.0\nGPL-3.0-or-later",12,GRAY,28);
    }
}
