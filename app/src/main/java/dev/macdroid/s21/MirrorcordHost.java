// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.content.Context;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Allowlisted requests to the paired Mac helper through an ADB reverse port. */
final class MirrorcordHost {
    private static final String PREFS = "mirrorcord_host";
    static void pair(Context context, String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{40,64}"))
            throw new IllegalArgumentException("Invalid host pairing token");
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("token", token).commit();
    }

    static int execute(Context context, String action, OutputStream output) throws IOException {
        if (!"status".equals(action) && !"install".equals(action) && !"open".equals(action))
            throw new IOException("Mirrorcord action must be status, install or open");
        String token = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("token", null);
        if (token == null) throw new IOException("Start the MacDroid Mirrorcord host bridge on the Mac first");
        HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:18770/" + action).openConnection();
        connection.setRequestMethod("POST");
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(1800000);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        try {
            int status = connection.getResponseCode();
            if (status != 200) throw new IOException("Mac Mirrorcord helper returned HTTP " + status);
            try (java.io.InputStream input = connection.getInputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = input.read(buffer)) != -1) output.write(buffer, 0, n);
            }
            return 0;
        } finally { connection.disconnect(); }
    }
}
