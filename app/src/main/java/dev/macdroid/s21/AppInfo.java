// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;

final class AppInfo {
    static String currentVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException missing) {
            return "unknown";
        }
    }

    static void open(Context context, String url) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (android.content.ActivityNotFoundException missing) {
            Toast.makeText(context,url,Toast.LENGTH_LONG).show();
        }
    }
}
