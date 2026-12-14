package com.safisave.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import java.io.File;

/** Typed access to the user's preferences (keys match res/xml/preferences.xml). */
public final class Settings {
    public static final String KEY_THEME = "theme";
    public static final String KEY_DYNAMIC_COLOR = "dynamic_color";
    public static final String KEY_PRESET = "default_preset";
    public static final String KEY_CONCURRENT = "concurrent_jobs";
    public static final String KEY_ARIA2C = "use_aria2c";
    public static final String KEY_SPONSORBLOCK = "sponsorblock";
    public static final String KEY_SUB_LANGS = "default_sub_langs";
    public static final String KEY_TREE_URI = "custom_tree_uri";
    public static final String KEY_USE_COOKIES = "use_cookies";
    public static final String KEY_AUTO_UPDATE = "auto_update_engine";
    public static final String KEY_LAST_UPDATE_CHECK = "last_update_check";
    public static final String KEY_DISCLAIMER = "disclaimer_accepted";
    public static final String KEY_CLIPBOARD = "clipboard_detect";

    private final SharedPreferences p;
    private final Context context;

    public Settings(Context context) {
        this.context = context.getApplicationContext();
        this.p = PreferenceManager.getDefaultSharedPreferences(this.context);
    }

    public SharedPreferences prefs() { return p; }

    public String theme() { return p.getString(KEY_THEME, "dark"); }
    public boolean dynamicColor() { return p.getBoolean(KEY_DYNAMIC_COLOR, true); }
    public String defaultPreset() { return p.getString(KEY_PRESET, "original"); }
    public int concurrentJobs() {
        return Math.max(1, Math.min(3, p.getInt(KEY_CONCURRENT, 2)));
    }
    public boolean useAria2c() { return p.getBoolean(KEY_ARIA2C, false); }
    public boolean sponsorBlock() { return p.getBoolean(KEY_SPONSORBLOCK, false); }
    public String defaultSubLangs() { return p.getString(KEY_SUB_LANGS, "").trim(); }
    public String treeUri() { return p.getString(KEY_TREE_URI, null); }
    public void setTreeUri(String uri) { p.edit().putString(KEY_TREE_URI, uri).apply(); }
    public boolean useCookies() { return p.getBoolean(KEY_USE_COOKIES, true) && cookiesFile().exists(); }
    public boolean autoUpdate() { return p.getBoolean(KEY_AUTO_UPDATE, true); }
    public long lastUpdateCheck() { return p.getLong(KEY_LAST_UPDATE_CHECK, 0); }
    public void setLastUpdateCheck(long t) { p.edit().putLong(KEY_LAST_UPDATE_CHECK, t).apply(); }
    public boolean disclaimerAccepted() { return p.getBoolean(KEY_DISCLAIMER, false); }
    public void setDisclaimerAccepted() { p.edit().putBoolean(KEY_DISCLAIMER, true).apply(); }
    public boolean clipboardDetect() { return p.getBoolean(KEY_CLIPBOARD, true); }

    public com.safisave.app.engine.RequestFactory.Options engineOptions() {
        com.safisave.app.engine.RequestFactory.Options o = new com.safisave.app.engine.RequestFactory.Options();
        o.cookiesPath = useCookies() ? cookiesFile().getAbsolutePath() : null;
        o.aria2c = useAria2c();
        o.sponsorBlock = sponsorBlock();
        return o;
    }

    /** Imported cookies.txt lives in private storage. */
    public File cookiesFile() { return new File(context.getFilesDir(), "cookies.txt"); }
}
