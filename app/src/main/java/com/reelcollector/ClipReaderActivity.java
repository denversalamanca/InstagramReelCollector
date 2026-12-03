package com.reelcollector;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

/** Fallback only: invisible activity so the clipboard can be read if the overlay trick fails. */
public class ClipReaderActivity extends Activity {
    private boolean done = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        overridePendingTransition(0, 0);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || done) return;
        done = true;
        ClipUtil.Clip t = ClipUtil.read(this);
        String msg = t == null ? "क्लिपबोर्ड नहीं पढ़ पाया" : ClipUtil.handle(this, t).msg;
        Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
        finish();
        overridePendingTransition(0, 0);
    }
}
