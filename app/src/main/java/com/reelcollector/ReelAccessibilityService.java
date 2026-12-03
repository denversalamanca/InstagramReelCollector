package com.reelcollector;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public class ReelAccessibilityService extends AccessibilityService {
    private static final String IG = "com.instagram.android";
    private static final Set<String> SHARE_DESCS = new HashSet<>(Arrays.asList(
            "share", "send", "send post", "share post", "send reel", "शेयर करें", "भेजें"));

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private android.content.ClipboardManager cm;
    private ImageView button;
    private WindowManager.LayoutParams lp;
    private boolean shown = false, busy = false, awaiting = false, autoRun = false;
    private long ignoreUntil = 0;

    private final Runnable fallback = () -> {
        if (awaiting) { awaiting = false; readNow(); }
    };
    private final Runnable autoTick = this::autoTick;

    // Instagram's "Copy link" fired -> read right away
    private final android.content.ClipboardManager.OnPrimaryClipChangedListener clipListener = () -> {
        if (awaiting) {
            awaiting = false;
            h.removeCallbacks(fallback);
            h.post(this::readNow);
        }
    };

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            (sp, key) -> h.post(this::syncButton);

    @Override
    protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.addPrimaryClipChangedListener(clipListener);
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(prefListener);
        buildButton();
        syncButton();
    }

    /** Logo is shown whenever Start is ON (and our own app isn't in front) — independent of window events, so no flicker. */
    private void syncButton() {
        boolean want = Prefs.get(this, Prefs.STARTED) && !Prefs.get(this, Prefs.UI_OPEN);
        if (want) showButton(); else hideButton();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        // only Instagram scroll events reach here (see accessibility_config.xml)
        if (e.getEventType() != AccessibilityEvent.TYPE_VIEW_SCROLLED) return;
        if (!Prefs.get(this, Prefs.AUTO) || !Prefs.get(this, Prefs.STARTED)) return;
        if (busy || System.currentTimeMillis() < ignoreUntil) return;
        // wait until the scrolling has settled on a reel, then capture it once
        h.removeCallbacks(autoTick);
        h.postDelayed(autoTick, 1200);
    }

    @Override public void onInterrupt() {}

    @Override
    public void onDestroy() {
        if (cm != null) cm.removePrimaryClipChangedListener(clipListener);
        Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(prefListener);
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

    // ---- manual: tap on logo ----
    private void onLogoTap() {
        if (busy) return;
        button.animate().alpha(0.4f).setDuration(80).withEndAction(() -> button.animate().alpha(1f).setDuration(150)).start();
        startFlow(false);
    }

    // ---- auto: a reel was scrolled and settled ----
    private void autoTick() {
        if (busy || !Prefs.get(this, Prefs.AUTO) || !Prefs.get(this, Prefs.STARTED)) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !IG.equals(String.valueOf(root.getPackageName()))) return;
        if (find(root, this::isCopyLink, 0) != null) return;      // share sheet already open
        List<AccessibilityNodeInfo> shares = new ArrayList<>();
        collect(root, this::isShare, shares, 0);
        if (shares.size() != 1) return;                            // reel screen has exactly one share button; feed has many
        startFlow(true);
    }

    // ---- common flow: Share -> Copy link -> read clipboard ----
    private void startFlow(boolean auto) {
        if (busy) return;
        busy = true;
        autoRun = auto;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !IG.equals(String.valueOf(root.getPackageName()))) {
            if (!auto) toast("Instagram खुला नहीं है");
            end();
            return;
        }
        AccessibilityNodeInfo copy = find(root, this::isCopyLink, 0);
        if (copy != null) { clickCopy(copy); return; }
        AccessibilityNodeInfo share = find(root, this::isShare, 0);
        if (share == null) {
            if (!auto) toast("Share बटन नहीं मिला — रील स्क्रीन पर खोलकर दबाएँ");
            end();
            return;
        }
        click(share);
        poll(0);
    }

    private void poll(int n) {
        h.postDelayed(() -> {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            AccessibilityNodeInfo copy = root == null ? null : find(root, this::isCopyLink, 0);
            if (copy != null) clickCopy(copy);
            else if (n < 25) poll(n + 1);
            else { toast("Copy link बटन नहीं मिला"); end(); }
        }, 100);
    }

    private void clickCopy(AccessibilityNodeInfo copy) {
        ClipUtil.since = System.currentTimeMillis() - 200;   // anything older than this is an old link
        awaiting = true;
        click(copy);
        h.postDelayed(fallback, 1500); // safety net if the clipboard-changed callback never comes
    }

    private void end() {
        busy = false;
        autoRun = false;
        ignoreUntil = System.currentTimeMillis() + 1500;     // our own sheet animation must not trigger auto again
    }

    // ---- read clipboard right after the copy ----
    private void readNow() {
        ClipUtil.Clip direct = ClipUtil.read(this);
        if (direct != null) { finishRead(direct); return; }

        // clipboard needs focus: a tiny focusable overlay gets it without leaving Instagram
        final View probe = new View(this);
        final boolean[] done = {false};
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;

        Runnable remove = () -> { try { wm.removeView(probe); } catch (Exception ignored) {} };
        probe.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (!hasFocus || done[0]) return;
            done[0] = true;
            ClipUtil.Clip t = ClipUtil.read(this);
            remove.run();
            if (t == null) launchFallback(); else finishRead(t);
        });
        try { wm.addView(probe, p); } catch (Exception e) { launchFallback(); return; }
        h.postDelayed(() -> {
            if (!done[0]) { done[0] = true; remove.run(); launchFallback(); }
        }, 400);
    }

    private void finishRead(ClipUtil.Clip clip) {
        ClipUtil.R r = ClipUtil.handle(this, clip);
        boolean quiet = autoRun && r.code == ClipUtil.DUP;
        if (!quiet) toast(r.msg);
        end();
        // if Instagram left the share sheet open after copying, close it
        h.postDelayed(() -> {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && IG.equals(String.valueOf(root.getPackageName()))
                    && find(root, this::isCopyLink, 0) != null) {
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
        }, 700);
    }

    private void launchFallback() {
        Intent i = new Intent(this, ClipReaderActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        try { startActivity(i); } catch (Exception e) { toast("लिंक पढ़ नहीं पाया"); }
        end();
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

    private void collect(AccessibilityNodeInfo n, Predicate<AccessibilityNodeInfo> p,
                         List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 40) return;
        if (p.test(n)) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), p, out, depth + 1);
    }

    private void click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo c = n;
        while (c != null && !c.isClickable()) c = c.getParent();
        (c != null ? c : n).performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
