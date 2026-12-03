package com.reelcollector;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private TextView status, count, list;
    private Button startBtn;
    private Switch autoSw;
    private boolean updating = false;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private Button btn(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText("Reel Collector");
        title.setTextSize(22);
        root.addView(title);

        status = new TextView(this);
        status.setPadding(0, dp(8), 0, dp(8));
        root.addView(status);

        startBtn = btn("", v -> toggleStart());
        root.addView(startBtn);

        autoSw = new Switch(this);
        autoSw.setText("ऑटो सेव — रील स्क्रॉल करते ही लिंक अपने आप सेव");
        autoSw.setPadding(0, dp(8), 0, dp(8));
        autoSw.setOnCheckedChangeListener((b, on) -> {
            if (!updating) Prefs.set(this, Prefs.AUTO, on);
        });
        root.addView(autoSw);

        root.addView(btn("1. Accessibility चालू करें", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        root.addView(btn("(बैकअप) Display over other apps चालू करें", v ->
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())))));

        count = new TextView(this);
        count.setTextSize(18);
        count.setPadding(0, dp(12), 0, dp(4));
        root.addView(count);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button dl = btn("TXT डाउनलोड", v -> exportTxt());
        Button cp = btn("सब कॉपी", v -> copyAll());
        Button cl = btn("मिटाएँ", v -> confirmClear());
        LinearLayout.LayoutParams w = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(dl, w); row.addView(cp, w); row.addView(cl, w);
        root.addView(row);

        ScrollView sv = new ScrollView(this);
        list = new TextView(this);
        list.setTextSize(12);
        list.setTextIsSelectable(true);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Prefs.set(this, Prefs.UI_OPEN, true);   // app खुला है -> लोगो छिपा रहेगा
        refresh();
    }

    @Override
    protected void onPause() {
        Prefs.set(this, Prefs.UI_OPEN, false);  // बाहर निकले -> लोगो वापस
        super.onPause();
    }

    private void toggleStart() {
        if (!serviceOn()) {
            Toast.makeText(this, "पहले Accessibility में Reel Collector चालू करो", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        Prefs.set(this, Prefs.STARTED, !Prefs.get(this, Prefs.STARTED));
        refresh();
    }

    private boolean serviceOn() {
        String e = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return e != null && e.contains(getPackageName() + "/");
    }

    private void refresh() {
        boolean started = Prefs.get(this, Prefs.STARTED);
        status.setText(!serviceOn()
                ? "✗ Accessibility बंद है — नीचे बटन से Reel Collector चालू करो।"
                : started
                ? "✓ चालू है — Instagram खोलो। लोगो ऊपर दिखेगा; दबाओ तो लिंक सेव।"
                : "Accessibility चालू है। लोगो दिखाने के लिए Start दबाओ।");
        startBtn.setText(started ? "■ Stop — लोगो बंद करें" : "▶ Start — लोगो चालू करें");
        updating = true;
        autoSw.setChecked(Prefs.get(this, Prefs.AUTO));
        updating = false;
        int n = LinkStore.all(this).size();
        count.setText("सेव किए लिंक: " + n);
        list.setText(LinkStore.joined(this));
    }

    private void copyAll() {
        String t = LinkStore.joined(this);
        if (t.isEmpty()) { Toast.makeText(this, "कोई लिंक नहीं है", Toast.LENGTH_SHORT).show(); return; }
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("reel links", t));
        Toast.makeText(this, "सारे लिंक कॉपी हो गए", Toast.LENGTH_SHORT).show();
    }

    private void exportTxt() {
        String t = LinkStore.joined(this);
        if (t.isEmpty()) { Toast.makeText(this, "कोई लिंक नहीं है", Toast.LENGTH_SHORT).show(); return; }
        String name = "reel_links_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt";
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            try (OutputStream os = getContentResolver().openOutputStream(u)) {
                os.write(t.getBytes(StandardCharsets.UTF_8));
            }
            Toast.makeText(this, "Downloads में सेव: " + name, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "डाउनलोड फेल: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setMessage("सारे सेव किए लिंक मिटा दें?")
                .setPositiveButton("हाँ, मिटाओ", (d, w) -> { LinkStore.clear(this); refresh(); })
                .setNegativeButton("नहीं", null)
                .show();
    }
}
