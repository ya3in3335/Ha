package com.safisave.app.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.transition.MaterialContainerTransform;
import com.safisave.app.R;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.MediaInfo;
import com.safisave.app.engine.Preset;
import com.safisave.app.service.DownloadRepository;
import com.safisave.app.ui.widget.SpringInterpolator;
import com.safisave.app.ui.widget.Springs;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Pick which playlist items to download; they run one after another into a folder named after the playlist. */
public class PlaylistFragment extends Fragment {
    private MediaInfo info;
    private ExtendedFloatingActionButton fab;
    private MaterialCheckBox selectAll;
    private TextView count;
    private RecyclerView.Adapter<?> adapter;
    private int presetIndex;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MaterialContainerTransform t = new MaterialContainerTransform();
        t.setDrawingViewId(R.id.content);
        t.setScrimColor(Color.TRANSPARENT);
        t.setDuration(650);
        t.setInterpolator(new SpringInterpolator(0.82, 10));
        setSharedElementEnterTransition(t);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_playlist, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        info = new ViewModelProvider(requireActivity()).get(MainViewModel.class).currentInfo();
        if (info == null || !info.isPlaylist) {
            getParentFragmentManager().popBackStack();
            return;
        }
        v.findViewById(R.id.back).setOnClickListener(b -> getParentFragmentManager().popBackStack());
        ((TextView) v.findViewById(R.id.playlist_title)).setText(info.title);
        fab = v.findViewById(R.id.download_fab);
        selectAll = v.findViewById(R.id.select_all);
        count = v.findViewById(R.id.count);

        MaterialAutoCompleteTextView preset = v.findViewById(R.id.preset);
        Preset[] presets = Preset.values();
        String[] labels = new String[presets.length];
        for (int i = 0; i < presets.length; i++) labels[i] = getString(presets[i].label);
        preset.setSimpleItems(labels);
        presetIndex = Preset.fromKey(new Settings(requireContext()).defaultPreset()).ordinal();
        preset.setText(labels[presetIndex], false);
        preset.setOnItemClickListener((p, view, pos, id) -> presetIndex = pos);

        RecyclerView list = v.findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new EntryAdapter();
        list.setAdapter(adapter);

        selectAll.setOnClickListener(b -> {
            boolean on = selectAll.isChecked();
            for (MediaInfo.PlaylistEntry e : info.entries) e.selected = on;
            adapter.notifyDataSetChanged();
            updateCount();
        });
        fab.setOnClickListener(b -> download());
        updateCount();
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) fab.getLayoutParams();
        lp.bottomMargin += ((MainActivity) requireActivity()).bottomInset();
        fab.setLayoutParams(lp);
        fab.setScaleX(0f);
        fab.setScaleY(0f);
        fab.postDelayed(() -> Springs.scale(fab, 1f), 320);
    }

    private int selectedCount() {
        int n = 0;
        for (MediaInfo.PlaylistEntry e : info.entries) if (e.selected) n++;
        return n;
    }

    private void updateCount() {
        int n = selectedCount();
        count.setText(n + " / " + info.entries.size());
        fab.setText(getString(R.string.playlist_download_selected, n));
        selectAll.setChecked(n == info.entries.size());
    }

    private void download() {
        if (selectedCount() == 0) {
            Haptics.reject(fab);
            Toast.makeText(requireContext(), R.string.playlist_none_selected, Toast.LENGTH_SHORT).show();
            return;
        }
        Preset preset = Preset.values()[presetIndex];
        String group = UUID.randomUUID().toString();
        List<DownloadEntity> jobs = new ArrayList<>();
        for (MediaInfo.PlaylistEntry e : info.entries) {
            if (!e.selected) continue;
            DownloadEntity j = Jobs.fromPreset(requireContext(), e.url, null, preset, null, null);
            j.title = e.title;
            j.thumbnail = e.thumbnail;
            j.durationSec = e.durationSec;
            j.playlistTitle = info.title;
            j.groupId = group;
            jobs.add(j);
        }
        DownloadRepository.enqueueAll(requireContext(), jobs);
        Haptics.confirm(fab);
        new ViewModelProvider(requireActivity()).get(MainViewModel.class).reset();
        ((MainActivity) requireActivity()).openQueueFrom(fab);
    }

    private class EntryAdapter extends RecyclerView.Adapter<EntryAdapter.Holder> {
        class Holder extends RecyclerView.ViewHolder {
            final MaterialCheckBox check;
            final ImageView thumb;
            final TextView title, meta;

            Holder(View v) {
                super(v);
                check = v.findViewById(R.id.check);
                thumb = v.findViewById(R.id.thumb);
                title = v.findViewById(R.id.title);
                meta = v.findViewById(R.id.meta);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_playlist, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            MediaInfo.PlaylistEntry e = info.entries.get(position);
            h.check.setChecked(e.selected);
            h.title.setText(e.title);
            h.meta.setText((position + 1) + (e.durationSec > 0 ? " · " + UrlUtils.formatDuration(e.durationSec) : ""));
            if (e.thumbnail != null) Glide.with(h.thumb).load(e.thumbnail).centerCrop().into(h.thumb);
            else h.thumb.setImageDrawable(null);
            h.itemView.setOnClickListener(c -> {
                e.selected = !e.selected;
                h.check.setChecked(e.selected);
                Haptics.tick(c);
                updateCount();
            });
        }

        @Override
        public int getItemCount() { return info.entries.size(); }
    }
}
