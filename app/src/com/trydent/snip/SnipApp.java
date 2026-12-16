package com.trydent.snip;

import android.app.Application;

public class SnipApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Root.warm();
    }
}
