package com.safisave.app.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.safisave.app.R;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.Preset;
import com.safisave.app.service.DownloadRepository;

import java.util.ArrayList;
import java.util.List;

/** Paste many links (one per line) and queue them all with one quality preset. */
final class BatchDialog {
    private BatchDialog() {}

    static void show(Fragment host) {
        View v = LayoutInflater.from(host.requireContext()).inflate(R.layout.dialog_batch, null);
        TextInputEditText links = v.findViewById(R.id.batch_links);
        MaterialAutoCompleteTextView presetField = v.findViewById(R.id.batch_preset);
        Preset[] presets = Preset.values();
        String[] labels = new String[presets.length];
        for (int i = 0; i < presets.length; i++) labels[i] = host.getString(presets[i].label);
        presetField.setSimpleItems(labels);
        final int[] chosen = {Preset.fromKey(new Settings(host.requireContext()).defaultPreset()).ordinal()};
        presetField.setText(labels[chosen[0]], false);
        presetField.setOnItemClickListener((p, view, pos, id) -> chosen[0] = pos);

        new MaterialAlertDialogBuilder(host.requireContext())
                .setTitle(R.string.batch_title)
                .setIcon(R.drawable.ic_batch)
                .setView(v)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_download, (d, w) -> {
                    List<String> urls = UrlUtils.allUrls(links.getText());
                    if (urls.isEmpty()) {
                        Toast.makeText(host.requireContext(), R.string.batch_none, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Preset preset = presets[chosen[0]];
                    List<DownloadEntity> jobs = new ArrayList<>();
                    for (String u : urls) jobs.add(Jobs.fromPreset(host.requireContext(), u, null, preset, null, null));
                    DownloadRepository.enqueueAll(host.requireContext(), jobs);
                    Toast.makeText(host.requireContext(), host.getResources().getQuantityString(R.plurals.batch_queued,
                            urls.size(), urls.size()), Toast.LENGTH_SHORT).show();
                    if (host.getActivity() instanceof MainActivity) ((MainActivity) host.getActivity()).openQueueFrom(null);
                })
                .show();
    }
}
