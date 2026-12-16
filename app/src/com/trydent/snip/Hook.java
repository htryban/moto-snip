package com.trydent.snip;

import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.util.Log;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * Moto Actions (com.motorola.actions): every "quick screenshot" gesture (three-finger swipe down, and the
 * three-finger touch-and-hold timeout) ends in TakeScreenshotService.onHandleIntent(TAKE_SCREENSHOT_ACTION), which
 * binds to SystemUI's ScreenshotInputService to take a full screenshot.
 *
 * With Snip on, the module opens {@link SnipActivity} instead (Moto Actions holds START_ACTIVITIES_FROM_BACKGROUND),
 * which freezes the screen and lets the user crop before anything is saved. Snip off ({@code settings put global
 * trydent_snip 0}) or the keyguard showing: the stock screenshot runs unchanged.
 */
public class Hook extends XposedModule {
    static final String TAG = "Snip";
    static final String SERVICE = "com.motorola.actions.features.quickscreenshot.service.TakeScreenshotService";
    static final String ACTION = "TAKE_SCREENSHOT_ACTION";
    public static final String SETTING = "trydent_snip";

    static final String GESTURE_MANAGER = "com.motorola.splitscreen.SplitScreenGestureManager";

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        if (param.getPackageName().equals("com.android.systemui")) {
            hookSystemUi(param.getClassLoader());
            return;
        }
        if (!param.getPackageName().equals("com.motorola.actions")) return;
        try {
            Class<?> svc = param.getClassLoader().loadClass(SERVICE);
            Method m = svc.getDeclaredMethod("onHandleIntent", Intent.class);
            hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Intent in = (Intent) chain.getArg(0);
                Object self = chain.getThisObject();
                if (in != null && ACTION.equals(in.getAction()) && self instanceof Service && launch((Service) self)) {
                    return null;
                }
                return chain.proceed();
            });
            log(Log.INFO, TAG, "screenshot hook installed");
        } catch (Throwable t) {
            log(Log.WARN, TAG, "install failed", t);
        }
    }

    /**
     * SystemUI (com.motorola.splitscreen.SplitScreenGestureManager): a three-finger swipe down ends in
     * screenshotHelper.takeScreenshot(TAKE_SCREENSHOT_FULLSCREEN, 0, handler, null, 0[, extraData]). Only calls from the
     * gesture manager are replaced; the power+volume keys, the QS tile and the rest stay stock.
     */
    private void hookSystemUi(ClassLoader cl) {
        try {
            Class<?> helper = cl.loadClass("com.android.internal.util.ScreenshotHelper");
            java.lang.reflect.Field ctxField = null;
            for (java.lang.reflect.Field f : helper.getDeclaredFields()) {
                if (Context.class.isAssignableFrom(f.getType())) { ctxField = f; f.setAccessible(true); break; }
            }
            final java.lang.reflect.Field cf = ctxField;
            int n = 0;
            for (Method m : helper.getDeclaredMethods()) {
                if (!m.getName().equals("takeScreenshot")) continue;
                hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (fromGesture()) {
                        Context ctx = cf != null ? (Context) cf.get(chain.getThisObject()) : null;
                        if (ctx != null && launch(ctx)) return null;
                    }
                    return chain.proceed();
                });
                n++;
            }
            log(Log.INFO, TAG, "systemui hook installed on " + n + " takeScreenshot methods, context field " + cf);
        } catch (Throwable t) {
            log(Log.WARN, TAG, "systemui install failed", t);
        }
    }

    private static boolean fromGesture() {
        for (StackTraceElement e : new Throwable().getStackTrace()) {
            if (e.getClassName().startsWith(GESTURE_MANAGER)) return true;
        }
        return false;
    }

    private boolean launch(Context ctx) {
        try {
            if (Settings.Global.getInt(ctx.getContentResolver(), SETTING, 1) == 0) return false;
            KeyguardManager km = ctx.getSystemService(KeyguardManager.class);
            if (km != null && km.isKeyguardLocked()) {
                log(Log.INFO, TAG, "keyguard showing: stock screenshot");
                return false;
            }
            Intent i = new Intent().setComponent(new ComponentName("com.trydent.snip", "com.trydent.snip.SnipActivity"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                            | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ActivityOptions o = ActivityOptions.makeCustomAnimation(ctx, 0, 0);
            ctx.startActivity(i, o.toBundle());
            log(Log.INFO, TAG, "snip started");
            return true;
        } catch (Throwable t) {
            log(Log.WARN, TAG, "snip launch failed, stock screenshot instead", t);
            return false;
        }
    }
}
