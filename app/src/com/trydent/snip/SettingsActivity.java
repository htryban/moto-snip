package com.trydent.snip;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;

/** Opened from LSPosed's module list (or the launcher): turn Snip on/off and pick clipboard behaviour. */
public class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        float dp = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * dp);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(pad, pad, pad, pad);

        Switch on = new Switch(this);
        on.setText(R.string.pref_enabled);
        on.setTextSize(17);
        on.setChecked(Prefs.enabled(this));
        on.setOnCheckedChangeListener((b, v) -> new Thread(() -> {
            String err = null;
            try {
                Root.run("settings put global " + Hook.SETTING + " " + (v ? 1 : 0));
            } catch (IOException e) {
                err = e.getMessage();
            }
            String e2 = err;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (e2 != null || Prefs.enabled(this) != v) {
                    Toast.makeText(this, R.string.need_root, Toast.LENGTH_LONG).show();
                    b.setChecked(Prefs.enabled(this));
                }
            });
        }).start());
        l.addView(on);
        l.addView(note(R.string.pref_enabled_sum, dp));

        Switch copy = new Switch(this);
        copy.setText(R.string.pref_copy);
        copy.setTextSize(17);
        copy.setChecked(Prefs.copyOnSave(this));
        copy.setOnCheckedChangeListener((b, v) -> Prefs.setCopyOnSave(this, v));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (16 * dp);
        l.addView(copy, lp);
        l.addView(note(R.string.pref_copy_sum, dp));

        l.addView(note(R.string.help, dp), lp);
        ScrollView sv = new ScrollView(this);
        sv.setFitsSystemWindows(true);
        sv.addView(l);
        setContentView(sv);
    }

    private TextView note(int text, float dp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setAlpha(0.7f);
        t.setPadding(0, (int) (4 * dp), 0, 0);
        return t;
    }
}
