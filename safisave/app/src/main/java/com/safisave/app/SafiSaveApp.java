package com.safisave.app;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

import com.google.android.material.color.DynamicColors;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.EngineManager;

public class SafiSaveApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Settings settings = new Settings(this);
        applyTheme(settings.theme());
        if (settings.dynamicColor()) DynamicColors.applyToActivitiesIfAvailable(this);
        // Python + yt-dlp + ffmpeg + aria2c are unpacked on a background thread.
        EngineManager.get().init(this);
    }

    /** Dark is the default; the user can switch to light or follow the system. */
    public static void applyTheme(String theme) {
        switch (theme) {
            case "light": AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO); break;
            case "system": AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM); break;
            default: AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES); break;
        }
    }
}
