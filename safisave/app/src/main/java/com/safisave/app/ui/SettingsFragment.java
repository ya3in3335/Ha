package com.safisave.app.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.safisave.app.BuildConfig;
import com.safisave.app.R;
import com.safisave.app.SafiSaveApp;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.EngineManager;
import com.safisave.app.engine.Preset;
import com.safisave.app.service.DownloadRepository;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.Executors;

public class SettingsFragment extends PreferenceFragmentCompat {
    /** Big Buck Bunny 60fps 4K by the Blender Foundation (CC BY 3.0): separate 4K video + audio streams. */
    public static final String SELF_TEST_URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ";

    private Settings settings;

    private final ActivityResultLauncher<Uri> pickFolder =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null) return;
                requireContext().getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                settings.setTreeUri(uri.toString());
                updateSummaries();
            });

    private final ActivityResultLauncher<String[]> pickCookies =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::importCookies);

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        settings = new Settings(requireContext());
        setPreferencesFromResource(R.xml.preferences, rootKey);

        click("folder", () -> pickFolder.launch(null));
        click("folder_reset", () -> {
            settings.setTreeUri(null);
            updateSummaries();
        });
        click("cookies_import", () -> pickCookies.launch(new String[]{"text/plain", "application/octet-stream", "*/*"}));
        click("cookies_clear", () -> {
            //noinspection ResultOfMethodCallIgnored
            settings.cookiesFile().delete();
            Toast.makeText(requireContext(), R.string.cookies_removed, Toast.LENGTH_SHORT).show();
            updateSummaries();
        });
        click("engine_update", this::updateEngine);
        click("self_test", this::selfTest);
        click("commands", () -> startActivity(new Intent(requireContext(), CommandsActivity.class)));
        click("license", () -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.pref_license)
                .setMessage("SafiSave is free software released under the GNU General Public License v3.0.\n\n"
                        + "It bundles youtubedl-android (GPL-3.0), yt-dlp (Unlicense), Python, ffmpeg and aria2c. "
                        + "If you distribute this app you must also provide its complete source code under GPL-3.0.")
                .setPositiveButton(R.string.action_ok, null).show());
        click("legal", () -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.pref_legal)
                .setMessage(R.string.disclaimer_msg)
                .setPositiveButton(R.string.action_ok, null).show());

        Preference theme = findPreference(Settings.KEY_THEME);
        if (theme != null) theme.setOnPreferenceChangeListener((p, v) -> {
            SafiSaveApp.applyTheme((String) v);
            return true;
        });
        Preference dynamic = findPreference(Settings.KEY_DYNAMIC_COLOR);
        if (dynamic != null) dynamic.setOnPreferenceChangeListener((p, v) -> {
            if (getActivity() != null) getActivity().recreate();
            return true;
        });
        updateSummaries();
        EngineManager.get().state().observe(this, s -> updateSummaries());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setDivider(null);
        getListView().setClipToPadding(false);
        int dp = Math.round(getResources().getDisplayMetrics().density);
        getListView().setPadding(8 * dp, 12 * dp, 8 * dp, 140 * dp);
    }

    private void click(String key, Runnable r) {
        Preference p = findPreference(key);
        if (p != null) p.setOnPreferenceClickListener(x -> { r.run(); return true; });
    }

    private void updateSummaries() {
        if (!isAdded()) return;
        Preference folder = findPreference("folder");
        Preference reset = findPreference("folder_reset");
        String tree = settings.treeUri();
        if (folder != null) {
            if (tree != null) {
                DocumentFile d = DocumentFile.fromTreeUri(requireContext(), Uri.parse(tree));
                folder.setSummary(d != null && d.getName() != null ? d.getName() : tree);
            } else {
                folder.setSummary(R.string.folder_default);
            }
        }
        if (reset != null) reset.setVisible(tree != null);

        Preference cookies = findPreference("cookies_import");
        File cf = settings.cookiesFile();
        if (cookies != null) cookies.setSummary(cf.exists()
                ? getString(R.string.cookies_summary_set, DateFormat.getDateInstance().format(new Date(cf.lastModified())))
                : getString(R.string.cookies_summary_none));
        Preference clear = findPreference("cookies_clear");
        if (clear != null) clear.setVisible(cf.exists());

        Preference version = findPreference("engine_version");
        if (version != null) {
            String v = EngineManager.get().version(requireContext());
            version.setSummary(v != null ? v : getString(R.string.engine_preparing));
        }
        Preference app = findPreference("version");
        if (app != null) app.setSummary(BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
    }

    private void importCookies(@Nullable Uri uri) {
        if (uri == null) return;
        try (InputStream in = requireContext().getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException();
            byte[] data = readAll(in);
            if (!looksLikeCookies(new String(data, StandardCharsets.UTF_8))) {
                Toast.makeText(requireContext(), R.string.cookies_invalid, Toast.LENGTH_LONG).show();
                return;
            }
            try (OutputStream out = new FileOutputStream(settings.cookiesFile())) {
                out.write(data);
            }
            Toast.makeText(requireContext(), R.string.cookies_imported, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(requireContext(), R.string.cookies_invalid, Toast.LENGTH_LONG).show();
        }
        updateSummaries();
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > 10 * 1024 * 1024) break;
        }
        return bos.toByteArray();
    }

    /** Netscape format: a header comment, or lines with 7 tab-separated fields. */
    static boolean looksLikeCookies(String text) {
        if (text.contains("# Netscape HTTP Cookie File") || text.contains("# HTTP Cookie File")) return true;
        try (BufferedReader r = new BufferedReader(new java.io.StringReader(text))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("#") || line.trim().isEmpty()) continue;
                return line.split("\t").length == 7;
            }
        } catch (java.io.IOException ignored) { }
        return false;
    }

    private void updateEngine() {
        View root = getView();
        if (root == null) return;
        Toast.makeText(requireContext(), R.string.update_running, Toast.LENGTH_SHORT).show();
        android.content.Context app = requireContext().getApplicationContext();
        Executors.newSingleThreadExecutor().execute(() -> {
            String msg;
            try {
                boolean updated = EngineManager.get().updateNow(app);
                msg = updated ? app.getString(R.string.update_done, EngineManager.get().version(app))
                        : app.getString(R.string.update_latest);
            } catch (Exception e) {
                msg = app.getString(R.string.update_failed, e.getMessage());
            }
            String m = msg;
            root.post(() -> {
                Toast.makeText(app, m, Toast.LENGTH_LONG).show();
                updateSummaries();
            });
        });
    }

    /** Step-one check of the whole pipeline: best 4K video + best audio, merged with stream copy into MKV. */
    private void selfTest() {
        DownloadEntity job = Jobs.fromPreset(requireContext(), SELF_TEST_URL, null, Preset.ORIGINAL, "mkv", "");
        job.subLangs = null;
        job.title = getString(R.string.selftest_title);
        DownloadRepository.enqueue(requireContext(), job);
        Toast.makeText(requireContext(), R.string.selftest_queued, Toast.LENGTH_SHORT).show();
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).openQueueFrom(null);
    }
}
