// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;

/** Interactive, line-oriented controller for a persistent macOS guest PTY. */
public final class GuestTerminalActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView output;
    private EditText input;
    private ScrollView scroll;
    private String session="";
    private long offset;
    private boolean closed;
    private boolean requestPending;
    private boolean pendingStop;
    private final ArrayDeque<String> outgoing=new ArrayDeque<>();

    private int dp(int value) { return Math.round(value*getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xff0e1929);
        page.setPadding(dp(18),dp(26),dp(18),dp(18));
        TextView title=new TextView(this);
        title.setText("MacDroid guest terminal"); title.setTextColor(0xfff1f5fb); title.setTextSize(22);
        page.addView(title);
        TextView note=new TextView(this);
        note.setText("Commands and Apple verification responses go directly to the macOS PTY. Input is not saved by MacDroid.");
        note.setTextColor(0xffabbccc); note.setTextSize(13);
        LinearLayout.LayoutParams noteParams=new LinearLayout.LayoutParams(-1,-2); noteParams.topMargin=dp(8); page.addView(note,noteParams);
        scroll=new ScrollView(this);
        output=new TextView(this); output.setTextColor(Color.WHITE); output.setTextSize(13);
        output.setTypeface(android.graphics.Typeface.MONOSPACE); output.setTextIsSelectable(true);
        output.setPadding(dp(10),dp(10),dp(10),dp(10)); scroll.addView(output);
        LinearLayout.LayoutParams scrollParams=new LinearLayout.LayoutParams(-1,0,1); scrollParams.topMargin=dp(12); page.addView(scroll,scrollParams);
        input=new EditText(this);
        input.setSingleLine(true); input.setTextColor(Color.WHITE); input.setHintTextColor(0xffabbccc);
        input.setHint("Command, password, or verification code");
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams inputParams=new LinearLayout.LayoutParams(-1,-2); inputParams.topMargin=dp(10); page.addView(input,inputParams);
        LinearLayout actions=new LinearLayout(this); actions.setGravity(Gravity.CENTER_VERTICAL);
        Button send=new Button(this); send.setText("Send line"); send.setOnClickListener(v -> sendLine()); actions.addView(send,new LinearLayout.LayoutParams(0,-2,1));
        Button stop=new Button(this); stop.setText("Stop terminal"); stop.setOnClickListener(v -> stopSession()); actions.addView(stop,new LinearLayout.LayoutParams(0,-2,1));
        page.addView(actions);
        setContentView(page);
        session=state!=null ? state.getString("terminalSession") : getIntent().getStringExtra("terminalSession");
        if (session==null || session.isEmpty()) startSession(); else poll();
    }

    private void startSession() {
        request(makeRequest("terminal-start",null,null,null),result -> {
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("terminalSession=([a-f0-9]{32})").matcher(result);
            if (!m.find()) { append(result); return; }
            session=m.group(1); append("Terminal session started: "+session+"\n"); poll();
        });
    }

    private void sendLine() {
        if (session.isEmpty()) { append("No terminal session is active.\n"); return; }
        String text=input.getText().toString();
        if (text.isEmpty()) return;
        input.setText("");
        outgoing.add(text+"\n");
        drainInput();
    }

    private void drainInput() {
        if (closed || requestPending || outgoing.isEmpty() || session.isEmpty()) return;
        String text=outgoing.remove();
        request(makeRequest("terminal-write",session,text,null),result -> {
            if (!result.contains("inputAccepted=true")) append(result);
            if (pendingStop) stopSession(); else if (!outgoing.isEmpty()) drainInput(); else poll();
        });
    }

    private void poll() {
        if (closed || session.isEmpty() || requestPending) return;
        request(makeRequest("terminal-read",session,null,offset),result -> {
            int newline=result.indexOf('\n');
            String header=newline<0?result:result.substring(0,newline);
            java.util.regex.Matcher match=java.util.regex.Pattern.compile("offset=([0-9]+) running=(true|false)").matcher(header);
            if (match.find()) {
                offset=Long.parseLong(match.group(1));
                if (newline>=0 && newline+1<result.length()) append(result.substring(newline+1));
                if ("false".equals(match.group(2))) {
                    append("\nGuest terminal exited. Return to MacDroid and choose Install latest Xcode to retry.\n");
                    session="";
                }
            } else append(result);
            if (pendingStop) stopSession();
            else if (!outgoing.isEmpty()) drainInput();
            else if (!closed && session!=null && !session.isEmpty()) handler.postDelayed(this::poll,800);
        });
    }

    private void stopSession() {
        if (requestPending) { pendingStop=true; return; }
        pendingStop=false;
        if (session.isEmpty()) { finish(); return; }
        request(makeRequest("terminal-stop",session,null,null),result -> {
            append(result); session=""; closed=true; finish();
        });
    }

    private interface Reply { void done(String text); }
    private JSONObject makeRequest(String action,String id,String text,Long at) {
        JSONObject request=new JSONObject();
        try {
            request.put("action",action);
            if (id!=null) request.put("id",id);
            if (text!=null) request.put("input",text);
            if (at!=null) request.put("offset",at);
        } catch (org.json.JSONException error) { throw new IllegalStateException(error); }
        return request;
    }
    private void request(JSONObject request,Reply reply) {
        if (requestPending) return;
        requestPending=true;
        new Thread(() -> {
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            try { BuildProvider.executeNetwork(request,data); }
            catch (Exception error) { try { data.write(String.valueOf(error.getMessage()).getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { } }
            String text=data.toString();
            runOnUiThread(() -> { requestPending=false; reply.done(text); });
        },"MacDroid guest terminal RPC").start();
    }

    private void append(String text) {
        if (text==null || text.isEmpty()) return;
        String value=output.getText().toString()+text;
        if (value.length()>180000) value=value.substring(value.length()-140000);
        output.setText(value);
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("terminalSession",session);
    }

    @Override protected void onDestroy() {
        closed=true;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
