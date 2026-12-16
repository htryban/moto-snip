package com.trydent.snip;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

final class Prefs {
    private Prefs() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("snip", Context.MODE_PRIVATE);
    }

    static boolean copyOnSave(Context c) { return p(c).getBoolean("copy_on_save", true); }

    static void setCopyOnSave(Context c, boolean v) { p(c).edit().putBoolean("copy_on_save", v).apply(); }

    /** Read by the hook in Moto Actions, so it lives in Settings.Global (written with root). */
    static boolean enabled(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Hook.SETTING, 1) != 0;
    }
}
