package com.reelcollector;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

public class ReelAccessibilityService extends AccessibilityService {
    private static final String IG = "com.instagram.android";
    private static final Set<String> SHARE_DESCS = new HashSet<>(Arrays.asList(
            "share", "send", "send post", "share post", "send reel", "शेयर करें", "भेजें"));

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private ImageView button;
    private WindowManager.LayoutParams lp;
    private boolean shown = false, busy = false;

    @Override
    protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        buildButton();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && IG.contentEquals(String.valueOf(root.getPackageName()))) showButton();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        CharSequence p = e.getPackageName();
        if (p == null) return;
        String pkg = p.toString();
        if (IG.equals(pkg)) { showButton(); return; }
        if (pkg.equals(getPackageName()) || pkg.equals("com.android.systemui")
                || pkg.contains("inputmethod") || pkg.contains("keyboard")) return;
        hideButton();
    }

    @Override public void onInterrupt() {}

    @Override
    public void onDestroy() {
        hideButton();
        super.onDestroy();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void buildButton() {
        button = new ImageView(this);
        button.setImageResource(R.drawable.ic_logo);
        int size = dp(56);
        lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = getResources().getDisplayMetrics().widthPixels - size - dp(12);
        lp.y = dp(140);

        button.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY; int startX, startY; boolean moved;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = lp.x; startY = lp.y;
                        downX = e.getRawX(); downY = e.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float mx = e.getRawX() - downX, my = e.getRawY() - downY;
                        if (Math.abs(mx) > dp(8) || Math.abs(my) > dp(8)) moved = true;
                        if (moved) {
                            lp.x = (int) (startX + mx);
                            lp.y = (int) (startY + my);
                            wm.updateViewLayout(button, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) onLogoTap();
                        return true;
                }
                return false;
            }
        });
    }

    private void showButton() {
        if (shown || button == null) return;
        try { wm.addView(button, lp); shown = true; } catch (Exception ignored) {}
    }

    private void hideButton() {
        if (!shown || button == null) return;
        try { wm.removeView(button); } catch (Exception ignored) {}
        shown = false;
    }

    private void toast(String s) { Toast.makeText(getApplicationContext(), s, Toast.LENGTH_SHORT).show(); }

    // ---- main action: tap on logo ----
    private void onLogoTap() {
        if (busy) return;
        busy = true;
        button.animate().alpha(0.4f).setDuration(120).withEndAction(() -> button.animate().alpha(1f).setDuration(200)).start();

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !IG.equals(String.valueOf(root.getPackageName()))) {
            toast("Instagram खुला नहीं है");
            busy = false;
            return;
        }
        AccessibilityNodeInfo copy = find(root, this::isCopyLink, 0);
        if (copy != null) { click(copy); finishCopy(); return; }

        AccessibilityNodeInfo share = find(root, this::isShare, 0);
        if (share == null) {
            toast("Share बटन नहीं मिला — रील स्क्रीन पर खोलकर दबाएँ");
            busy = false;
            return;
        }
        click(share);
        poll(0);
    }

    private void poll(int n) {
        h.postDelayed(() -> {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            AccessibilityNodeInfo copy = root == null ? null : find(root, this::isCopyLink, 0);
            if (copy != null) { click(copy); finishCopy(); }
            else if (n < 8) poll(n + 1);
            else { toast("Copy link बटन नहीं मिला"); busy = false; }
        }, 300);
    }

    private void finishCopy() {
        h.postDelayed(() -> {
            Intent i = new Intent(this, ClipReaderActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            try { startActivity(i); } catch (Exception e) { toast("लिंक पढ़ नहीं पाया"); }
            busy = false;
        }, 450);
    }

    // ---- node helpers ----
    private String lower(CharSequence c) { return c == null ? "" : c.toString().toLowerCase(); }

    private boolean isCopyLink(AccessibilityNodeInfo n) {
        String t = lower(n.getText()), d = lower(n.getContentDescription());
        return t.contains("copy link") || d.contains("copy link")
                || (t.contains("लिंक") && t.contains("कॉपी")) || (d.contains("लिंक") && d.contains("कॉपी"));
    }

    private boolean isShare(AccessibilityNodeInfo n) {
        if (!n.isVisibleToUser()) return false;
        String id = n.getViewIdResourceName();
        if (id != null && (id.endsWith("direct_share_button") || id.endsWith("share_button"))) return true;
        return SHARE_DESCS.contains(lower(n.getContentDescription()).trim());
    }

    private AccessibilityNodeInfo find(AccessibilityNodeInfo n, Predicate<AccessibilityNodeInfo> p, int depth) {
        if (n == null || depth > 40) return null;
        if (p.test(n)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = find(n.getChild(i), p, depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private void click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        (c != null ? c : n).performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
