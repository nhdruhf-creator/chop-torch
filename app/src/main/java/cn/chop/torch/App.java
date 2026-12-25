package cn.chop.torch;

import android.app.Application;
import android.os.Bundle;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Records uncaught crashes to files/crash.txt for the next launch. */
public class App extends Application {
    static volatile boolean foreground;
    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private int started;
            @Override public void onActivityStarted(android.app.Activity a) {
                foreground = ++started > 0;
            }
            @Override public void onActivityStopped(android.app.Activity a) {
                foreground = --started > 0;
            }
            @Override public void onActivityCreated(android.app.Activity a, Bundle b) {}
            @Override public void onActivityResumed(android.app.Activity a) {}
            @Override public void onActivityPaused(android.app.Activity a) {}
            @Override public void onActivitySaveInstanceState(android.app.Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(android.app.Activity a) {}
        });
        android.content.SharedPreferences prefs =
                getSharedPreferences("chop", MODE_PRIVATE);
        if (!prefs.getBoolean("stable29", false)) {
            prefs.edit().putBoolean("smartSleep", false)
                    .putBoolean("stable29", true).apply();
        }
        Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                error.printStackTrace(new PrintWriter(sw));
                File f = new File(getFilesDir(), "crash.txt");
                try (FileWriter w = new FileWriter(f)) {
                    w.write(sw.toString());
                }
            } catch (Exception ignored) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }
}
