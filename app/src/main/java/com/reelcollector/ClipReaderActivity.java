package com.reelcollector;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Invisible activity: only a focused app may read the clipboard on Android 10+. */
public class ClipReaderActivity extends Activity {
    private boolean done = false;
    private static final Pattern P = Pattern.compile("https?://(www\\.)?instagram\\.com/[^\\s]+");

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || done) return;
        done = true;
        String msg;
        String text = readClip();
        Matcher m = text == null ? null : P.matcher(text);
        if (m != null && m.find()) {
            String url = m.group();
            int q = url.indexOf('?');
            if (q > 0) url = url.substring(0, q);
            int r = LinkStore.add(this, url);
            int n = LinkStore.all(this).size();
            msg = r == 1 ? "✓ लिंक सेव हुआ (कुल " + n + ")" : r == 0 ? "यह लिंक पहले से सेव है (कुल " + n + ")" : "सेव नहीं हो पाया";
        } else {
            msg = "क्लिपबोर्ड में Instagram लिंक नहीं मिला";
        }
        Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
        finish();
        overridePendingTransition(0, 0);
    }

    private String readClip() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData cd = cm.getPrimaryClip();
        if (cd == null || cd.getItemCount() == 0) return null;
        CharSequence s = cd.getItemAt(0).coerceToText(this);
        return s == null ? null : s.toString();
    }
}
