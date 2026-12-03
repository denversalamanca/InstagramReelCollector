package com.reelcollector;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ClipUtil {
    static final String SENTINEL = "reelcollector-wait-";
    private static final Pattern P = Pattern.compile("https?://(www\\.)?instagram\\.com/[^\\s]+");
    private ClipUtil() {}

    /** Clipboard text, or null when the clipboard can't be read (no focus) or is empty. */
    static String read(Context c) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return null;
            CharSequence s = cd.getItemAt(0).coerceToText(c);
            return s == null ? null : s.toString();
        } catch (Exception e) { return null; }
    }

    static String handle(Context c, String text) {
        if (text.startsWith(SENTINEL)) return "Copy link नहीं दबा — फिर से टैप करो";
        Matcher m = P.matcher(text);
        if (!m.find()) return "क्लिपबोर्ड में Instagram लिंक नहीं मिला";
        String url = m.group();
        int q = url.indexOf('?');
        if (q > 0) url = url.substring(0, q);
        int r = LinkStore.add(c, url);
        int n = LinkStore.all(c).size();
        return r == 1 ? "✓ सेव हुआ (कुल " + n + ")" : r == 0 ? "पहले से सेव है (कुल " + n + ")" : "सेव नहीं हो पाया";
    }
}
