package com.reelcollector;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String STARTED = "started";   // logo चालू (Start दबा है)
    static final String AUTO = "auto";         // स्क्रॉल पर ऑटो-सेव
    static final String UI_OPEN = "ui_open";   // हमारा अपना ऐप सामने खुला है (तब लोगो छिपा रहता है)
    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("rc_prefs", Context.MODE_PRIVATE);
    }
    static boolean get(Context c, String k) { return sp(c).getBoolean(k, false); }
    static void set(Context c, String k, boolean v) { sp(c).edit().putBoolean(k, v).apply(); }
}
