package com.trydent.snip;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Freezes the screen (root screencap) and lets the user crop it before saving, copying or sharing. */
public class SnipActivity extends Activity implements SnipView.Listener {
    static final String TAG = "Snip";
    private static final Pattern UNIQUE_ID = Pattern.compile("uniqueId \"local:(\\d+)\"");

    private final Handler main = new Handler(Looper.getMainLooper());
    private SnipView view;
    private LinearLayout bar;
    private boolean busy;
    private int startW, startH;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setDecorFitsSystemWindows(false);
        FrameLayout root = new FrameLayout(this);
        view = new SnipView(this);
        view.setListener(this);
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bar = buildBar();
        bar.setVisibility(View.INVISIBLE);
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        Configuration cfg = getResources().getConfiguration();
        startW = cfg.screenWidthDp;
        startH = cfg.screenHeightDp;

        // Capture before anything is drawn: the window is transparent until the shot arrives.
        String phys = physicalId(getDisplay());
        long t0 = SystemClock.uptimeMillis();
        new Thread(() -> {
            try {
                Bitmap b = Root.capture(phys);
                Log.i(TAG, "captured " + b.getWidth() + "x" + b.getHeight() + " display " + phys + " in "
                        + (SystemClock.uptimeMillis() - t0) + " ms");
                main.post(() -> show(b));
            } catch (IOException e) {
                Log.w(TAG, "capture failed", e);
                main.post(() -> {
                    Toast.makeText(this, R.string.need_root, Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        }, "snip-capture").start();
    }

    private static String physicalId(Display d) {
        if (d == null) return null;
        Matcher m = UNIQUE_ID.matcher(d.toString());
        return m.find() ? m.group(1) : null;
    }

    private void show(Bitmap b) {
        if (isFinishing()) return;
        view.setShot(b);
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        }
    }

    // ---- toolbar ----

    private LinearLayout buildBar() {
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0202124);
        bg.setCornerRadius(24 * dp);
        l.setBackground(bg);
        l.setElevation(6 * dp);
        int p = (int) (4 * dp);
        l.setPadding(p, p, p, p);
        l.addView(button(R.string.cancel, v -> finish(), false));
        l.addView(button(R.string.full, v -> view.selectAll(), false));
        l.addView(button(R.string.copy, v -> act(Action.COPY), false));
        l.addView(button(R.string.share, v -> act(Action.SHARE), false));
        l.addView(button(R.string.edit, v -> act(Action.EDIT), false));
        l.addView(button(R.string.save, v -> act(Action.SAVE), true));
        return l;
    }

    private TextView button(int text, View.OnClickListener click, boolean primary) {
        float dp = getResources().getDisplayMetrics().density;
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(primary ? 0xFF202124 : Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight((int) (44 * dp));
        t.setPadding((int) (14 * dp), 0, (int) (14 * dp), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(20 * dp);
        bg.setColor(primary ? 0xFFA8C7FA : 0x00000000);
        t.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x40FFFFFF), bg, null));
        t.setOnClickListener(click);
        return t;
    }

    @Override
    public void onDragStart() {
        bar.setVisibility(View.INVISIBLE);
    }

    @Override
    public void onSelection(RectF sel) {
        if (sel == null) {
            bar.setVisibility(View.INVISIBLE);
            return;
        }
        placeBar(sel);
    }

    @Override
    public void onDoubleTapInside() {
        act(Action.SAVE);
    }

    private void placeBar(RectF sel) {
        bar.measure(View.MeasureSpec.makeMeasureSpec(view.getWidth(), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(view.getHeight(), View.MeasureSpec.AT_MOST));
        float dp = getResources().getDisplayMetrics().density;
        int bw = bar.getMeasuredWidth(), bh = bar.getMeasuredHeight();
        float gap = 16 * dp, edge = 24 * dp;
        float y;
        if (sel.bottom + gap + bh + edge <= view.getHeight()) y = sel.bottom + gap;
        else if (sel.top - gap - bh >= edge) y = sel.top - gap - bh;
        else y = view.getHeight() - bh - 48 * dp;
        float x = Math.max(8 * dp, Math.min(view.getWidth() - bw - 8 * dp, sel.centerX() - bw / 2f));
        bar.setTranslationX(x);
        bar.setTranslationY(y);
        bar.setVisibility(View.VISIBLE);
    }

    // ---- actions ----

    private enum Action { SAVE, COPY, SHARE, EDIT }

    private void act(Action a) {
        if (busy || !view.hasShot()) return;
        busy = true;
        Rect r = view.selectionInShot();
        if (r.width() <= 0 || r.height() <= 0) { busy = false; return; }
        Bitmap crop = Bitmap.createBitmap(view.shot(), r.left, r.top, r.width(), r.height());
        new Thread(() -> {
            try {
                Uri uri = (a == Action.SAVE || a == Action.EDIT) ? saveToGallery(crop) : saveToCache(crop);
                main.post(() -> finishWith(a, uri));
            } catch (IOException e) {
                Log.w(TAG, "save failed", e);
                main.post(() -> {
                    Toast.makeText(this, getString(R.string.save_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                    busy = false;
                });
            }
        }, "snip-save").start();
    }

    private void finishWith(Action a, Uri uri) {
        switch (a) {
            case SAVE:
                if (Prefs.copyOnSave(this)) copy(uri);
                Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
                break;
            case COPY:
                copy(uri);
                break;
            case SHARE: {
                Intent send = new Intent(Intent.ACTION_SEND).setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri(null, uri));
                startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            }
            case EDIT: {
                // Moto's screenshot editor, as SystemUI opens it for a full screenshot (ACTION_EDIT + a granted URI).
                Intent edit = new Intent(Intent.ACTION_EDIT).setDataAndType(uri, "image/png")
                        .setClassName("com.motorola.screenshoteditor", "com.motorola.screenshoteditor.MainActivity")
                        .putExtra("DelWhenCancel", false) // keep the snip if the editor is closed without saving
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                | Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(edit);
                } catch (Exception e) {
                    Log.w(TAG, "Moto editor unavailable, using chooser", e);
                    edit.setComponent(null);
                    try {
                        startActivity(Intent.createChooser(edit, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception e2) {
                        Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
                    }
                }
                break;
            }
        }
        finish();
    }

    private void copy(Uri uri) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        cm.setPrimaryClip(ClipData.newUri(getContentResolver(), "Snip", uri));
    }

    private static String name() {
        return "Snip_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".png";
    }

    private Uri saveToGallery(Bitmap b) throws IOException {
        ContentResolver cr = getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, name());
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Screenshots");
        v.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (uri == null) throw new IOException("MediaStore insert failed");
        try (OutputStream os = cr.openOutputStream(uri)) {
            if (os == null || !b.compress(Bitmap.CompressFormat.PNG, 100, os)) throw new IOException("PNG write failed");
        } catch (IOException e) {
            cr.delete(uri, null, null);
            throw e;
        }
        v.clear();
        v.put(MediaStore.Images.Media.IS_PENDING, 0);
        cr.update(uri, v, null, null);
        return uri;
    }

    private Uri saveToCache(Bitmap b) throws IOException {
        File dir = new File(getCacheDir(), SnipProvider.DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no cache dir");
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) if (f.lastModified() < System.currentTimeMillis() - 24 * 3600_000L) f.delete();
        File f = new File(dir, name());
        try (FileOutputStream os = new FileOutputStream(f)) {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, os)) throw new IOException("PNG write failed");
        }
        return SnipProvider.uriFor(f);
    }

    // ---- lifecycle ----

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Folded/unfolded or rotated: the frozen picture no longer matches the screen.
        if (c.screenWidthDp != startW || c.screenHeightDp != startH) finish();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) finish();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
