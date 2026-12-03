package com.reelcollector;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ClipUtil {
    static final int SAVED = 1, DUP = 0, ERR = -1, STALE = -2, NOLINK = -3;
    private static final Pattern P = Pattern.compile("https?://(www\\.)?instagram\\.com/[^\\s]+");

    /** Clip older than this (ms, wall clock) is treated as an old copy, not the one we just triggered. */
    static volatile long since = 0;

    private ClipUtil() {}

    static final class Clip {
        final String text; final long ts;
        Clip(String t, long ts) { this.text = t; this.ts = ts; }
    }

    static final class R {
        final int code; final String msg;
        R(int c, String m) { code = c; msg = m; }
    }

    /** Clipboard content, or null when it can't be read (no focus) or is empty. */
    static Clip read(Context c) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return null;
            CharSequence s = cd.getItemAt(0).coerceToText(c);
            if (s == null || s.length() == 0) return null;
            long ts = cd.getDescription() != null ? cd.getDescription().getTimestamp() : 0;
            return new Clip(s.toString(), ts);
        } catch (Exception e) { return null; }
    }

    static R handle(Context c, Clip clip) {
        // old link still sitting in the clipboard -> the Copy link tap didn't really happen
        if (clip.ts > 0 && clip.ts < since) return new R(STALE, "Copy link नहीं दबा — फिर से टैप करो");
        Matcher m = P.matcher(clip.text);
        if (!m.find()) return new R(NOLINK, "क्लिपबोर्ड में Instagram लिंक नहीं मिला");
        String url = m.group();
        int q = url.indexOf('?');
        if (q > 0) url = url.substring(0, q);
        int r = LinkStore.add(c, url);
        int n = LinkStore.all(c).size();
        if (r == 1) return new R(SAVED, "✓ सेव हुआ (कुल " + n + ")");
        if (r == 0) return new R(DUP, "पहले से सेव है (कुल " + n + ")");
        return new R(ERR, "सेव नहीं हो पाया");
    }
}
