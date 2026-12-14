package com.safisave.app.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.transition.MaterialContainerTransform;
import com.safisave.app.R;
import com.safisave.app.data.AppDatabase;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.engine.ErrorMapper;
import com.safisave.app.engine.FormatOption;
import com.safisave.app.engine.Progress;
import com.safisave.app.service.DownloadRepository;
import com.safisave.app.service.NotificationHelper;
import com.safisave.app.service.ProgressBus;
import com.safisave.app.ui.widget.ProgressRingView;
import com.safisave.app.ui.widget.SmoothCounterView;
import com.safisave.app.ui.widget.SpringInterpolator;
import com.safisave.app.ui.widget.Springs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Live queue: glowing progress rings, smooth speed/ETA counters, pause/resume/cancel/retry. */
public class QueueFragment extends Fragment {
    private static final long CELEBRATE_MS = 2400;

    private QueueAdapter adapter;
    private View empty, clearFailed;
    private List<DownloadEntity> queue = new ArrayList<>();
    private final Map<Long, DownloadEntity> celebrating = new HashMap<>();
    private final Set<Long> lastRunning = new HashSet<>();
    private Map<Long, Progress> progress = Collections.emptyMap();
    private NotificationHelper text;
    @Nullable private String sharedFrom;

    /** Called before the transaction when arriving from a picker's Download button. */
    public void setSharedFrom(String transitionName) {
        sharedFrom = transitionName;
        MaterialContainerTransform t = new MaterialContainerTransform();
        t.setDrawingViewId(R.id.content);
        t.setScrimColor(Color.TRANSPARENT);
        t.setEndContainerColor(Color.TRANSPARENT);
        t.setDuration(700);
        t.setInterpolator(new SpringInterpolator(0.85, 10));
        t.setFadeMode(MaterialContainerTransform.FADE_MODE_CROSS);
        setSharedElementEnterTransition(t);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_queue, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        if (sharedFrom != null) v.findViewById(R.id.queue_root).setTransitionName(sharedFrom);
        text = new NotificationHelper(requireContext());
        empty = v.findViewById(R.id.empty);
        clearFailed = v.findViewById(R.id.clear_failed);
        clearFailed.setOnClickListener(b -> DownloadRepository.clearFailed(requireContext()));

        RecyclerView list = v.findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new QueueAdapter();
        list.setAdapter(adapter);
        list.setItemAnimator(new SpringItemAnimator());

        AppDatabase db = AppDatabase.get(requireContext());
        db.downloads().observeQueue().observe(getViewLifecycleOwner(), this::onQueue);
        ProgressBus.observe().observe(getViewLifecycleOwner(), map -> {
            progress = map;
            adapter.applyProgress();
        });
    }

    private void onQueue(List<DownloadEntity> items) {
        // A job that was running and left the queue may have just finished: celebrate it.
        android.content.Context app = requireContext().getApplicationContext();
        Set<Long> nowIds = new HashSet<>();
        for (DownloadEntity e : items) nowIds.add(e.id);
        for (Long id : new ArrayList<>(lastRunning)) {
            if (nowIds.contains(id) || celebrating.containsKey(id)) continue;
            AppDatabase.IO.execute(() -> {
                DownloadEntity done = AppDatabase.get(app).downloads().get(id);
                View root = getView();
                if (done != null && done.status == DownloadEntity.COMPLETED && root != null) {
                    root.post(() -> celebrate(done));
                }
            });
        }
        lastRunning.clear();
        boolean anyFailed = false;
        for (DownloadEntity e : items) {
            if (e.status == DownloadEntity.RUNNING) lastRunning.add(e.id);
            if (e.status == DownloadEntity.FAILED || e.status == DownloadEntity.CANCELED) anyFailed = true;
        }
        clearFailed.setVisibility(anyFailed ? View.VISIBLE : View.GONE);
        queue = items;
        submit();
    }

    private void celebrate(DownloadEntity done) {
        if (!isAdded()) return;
        celebrating.put(done.id, done);
        submit();
        requireView().postDelayed(() -> {
            celebrating.remove(done.id);
            if (isAdded()) submit();
        }, CELEBRATE_MS);
    }

    private void submit() {
        List<DownloadEntity> rows = new ArrayList<>(celebrating.values());
        rows.addAll(queue);
        adapter.submitList(rows);
        boolean isEmpty = rows.isEmpty();
        if (isEmpty && empty.getVisibility() != View.VISIBLE) {
            empty.setVisibility(View.VISIBLE);
            Springs.enter(empty, 60);
        } else if (!isEmpty) {
            empty.setVisibility(View.GONE);
        }
    }

    private void showError(DownloadEntity e) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(ErrorMapper.message(e.errorKind))
                .setMessage(e.errorMessage != null ? e.errorMessage : getString(R.string.err_generic))
                .setPositiveButton(R.string.action_retry, (d, w) -> DownloadRepository.retry(requireContext(), e.id))
                .setNegativeButton(R.string.action_close, null)
                .show();
    }

    private class QueueAdapter extends ListAdapter<DownloadEntity, QueueAdapter.Holder> {
        private final Map<Long, Holder> bound = new HashMap<>();

        QueueAdapter() {
            super(new DiffUtil.ItemCallback<DownloadEntity>() {
                @Override public boolean areItemsTheSame(@NonNull DownloadEntity a, @NonNull DownloadEntity b) { return a.id == b.id; }
                @Override public boolean areContentsTheSame(@NonNull DownloadEntity a, @NonNull DownloadEntity b) {
                    return a.status == b.status && Objects.equals(a.title, b.title) && Objects.equals(a.thumbnail, b.thumbnail)
                            && Objects.equals(a.errorKind, b.errorKind);
                }
            });
            setHasStableIds(true);
        }

        @Override
        public long getItemId(int position) { return getItem(position).id; }

        class Holder extends RecyclerView.ViewHolder {
            final ImageView thumb;
            final ProgressRingView ring;
            final TextView title, status, format;
            final SmoothCounterView percent, speed, eta;
            final View stats;
            final MaterialButton primary, secondary;
            DownloadEntity item;

            Holder(View v) {
                super(v);
                thumb = v.findViewById(R.id.thumb);
                ring = v.findViewById(R.id.ring);
                title = v.findViewById(R.id.title);
                status = v.findViewById(R.id.status);
                format = v.findViewById(R.id.format);
                percent = v.findViewById(R.id.percent);
                speed = v.findViewById(R.id.speed);
                eta = v.findViewById(R.id.eta);
                stats = v.findViewById(R.id.stats);
                primary = v.findViewById(R.id.primary_action);
                secondary = v.findViewById(R.id.secondary_action);
                percent.setFormatter(x -> Math.round(x) + "%");
                speed.setFormatter(x -> x <= 0 ? "" : FormatOption.formatBytes((long) x) + "/s");
                eta.setFormatter(x -> x < 0 ? "" : "⏱ " + NotificationHelper.formatEta(Math.round(x)));
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_queue, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            DownloadEntity e = getItem(position);
            boolean rebind = h.item == null || h.item.id != e.id;
            int oldStatus = h.item != null && !rebind ? h.item.status : -1;
            h.item = e;
            bound.values().remove(h);
            bound.put(e.id, h);

            h.title.setText(!TextUtils.isEmpty(e.title) ? e.title : e.url);
            h.format.setText(e.formatLabel);
            h.format.setVisibility(TextUtils.isEmpty(e.formatLabel) ? View.GONE : View.VISIBLE);
            if (e.thumbnail != null) Glide.with(h.thumb).load(e.thumbnail).centerCrop().into(h.thumb);
            else h.thumb.setImageResource(e.audioOnly ? R.drawable.ic_music : R.drawable.ic_movie);

            if (rebind) {
                h.ring.snapTo(e.progress);
                h.percent.reset(e.progress * 100);
                h.speed.reset(0);
                h.eta.reset(-1);
            }
            h.itemView.setOnClickListener(null);
            int errorColor = MaterialColors.getColor(h.status, androidx.appcompat.R.attr.colorError);
            int variant = MaterialColors.getColor(h.status, com.google.android.material.R.attr.colorOnSurfaceVariant);
            h.status.setTextColor(variant);
            h.status.setMaxLines(1);

            switch (e.status) {
                case DownloadEntity.COMPLETED:
                    h.ring.setState(ProgressRingView.STATE_SUCCESS);
                    h.status.setText(R.string.status_completed);
                    h.percent.reset(100);
                    h.stats.setVisibility(View.GONE);
                    h.primary.setVisibility(View.INVISIBLE);
                    h.secondary.setVisibility(View.INVISIBLE);
                    if (oldStatus != DownloadEntity.COMPLETED) {
                        Haptics.confirm(h.itemView);
                        Springs.scale(h.ring, 1.12f);
                        h.ring.postDelayed(() -> Springs.scale(h.ring, 1f), 260);
                        ((MainActivity) requireActivity()).pulseBackground();
                    }
                    return;
                case DownloadEntity.RUNNING:
                    h.stats.setVisibility(View.VISIBLE);
                    setAction(h.primary, R.drawable.ic_pause, R.string.action_pause, () -> DownloadRepository.pause(requireContext(), e.id));
                    setAction(h.secondary, R.drawable.ic_close, R.string.action_cancel, () -> DownloadRepository.cancel(requireContext(), e.id));
                    applyProgress(h);
                    return;
                case DownloadEntity.QUEUED:
                    h.ring.setState(ProgressRingView.STATE_INDETERMINATE);
                    h.status.setText(R.string.status_queued);
                    h.stats.setVisibility(View.GONE);
                    setAction(h.primary, R.drawable.ic_pause, R.string.action_pause, () -> DownloadRepository.pause(requireContext(), e.id));
                    setAction(h.secondary, R.drawable.ic_close, R.string.action_cancel, () -> DownloadRepository.cancel(requireContext(), e.id));
                    return;
                case DownloadEntity.PAUSED:
                    h.ring.setState(ProgressRingView.STATE_PAUSED);
                    h.ring.setProgress(e.progress);
                    h.status.setText(R.string.status_paused);
                    h.stats.setVisibility(View.GONE);
                    setAction(h.primary, R.drawable.ic_play, R.string.action_resume, () -> DownloadRepository.resume(requireContext(), e.id));
                    setAction(h.secondary, R.drawable.ic_close, R.string.action_cancel, () -> DownloadRepository.cancel(requireContext(), e.id));
                    h.ring.setState(ProgressRingView.STATE_PAUSED);
                    return;
                case DownloadEntity.FAILED:
                    h.ring.setState(ProgressRingView.STATE_ERROR);
                    h.status.setText(ErrorMapper.message(e.errorKind));
                    h.status.setTextColor(errorColor);
                    h.status.setMaxLines(2);
                    h.stats.setVisibility(View.GONE);
                    h.percent.setText("");
                    setAction(h.primary, R.drawable.ic_retry, R.string.action_retry, () -> DownloadRepository.retry(requireContext(), e.id));
                    setAction(h.secondary, R.drawable.ic_delete, R.string.action_remove, () -> DownloadRepository.remove(requireContext(), e));
                    h.itemView.setOnClickListener(c -> showError(e));
                    if (oldStatus != -1 && oldStatus != DownloadEntity.FAILED) Haptics.reject(h.itemView);
                    return;
                case DownloadEntity.CANCELED:
                default:
                    h.ring.setState(ProgressRingView.STATE_ERROR);
                    h.status.setText(R.string.status_canceled);
                    h.stats.setVisibility(View.GONE);
                    h.percent.setText("");
                    setAction(h.primary, R.drawable.ic_retry, R.string.action_retry, () -> DownloadRepository.retry(requireContext(), e.id));
                    setAction(h.secondary, R.drawable.ic_delete, R.string.action_remove, () -> DownloadRepository.remove(requireContext(), e));
            }
        }

        @Override
        public void onViewRecycled(@NonNull Holder h) {
            if (h.item != null) bound.remove(h.item.id);
        }

        private void setAction(MaterialButton b, int icon, int label, Runnable r) {
            b.setVisibility(View.VISIBLE);
            b.setIconResource(icon);
            b.setContentDescription(getString(label));
            b.setOnClickListener(v -> {
                Haptics.tick(v);
                Springs.scale(v, 0.8f);
                v.postDelayed(() -> Springs.scale(v, 1f), 90);
                r.run();
            });
        }

        void applyProgress() {
            for (Holder h : bound.values()) {
                if (h.item != null && h.item.status == DownloadEntity.RUNNING) applyProgress(h);
            }
        }

        private void applyProgress(Holder h) {
            Progress p = progress.get(h.item.id);
            if (p == null) {
                h.ring.setState(ProgressRingView.STATE_INDETERMINATE);
                h.status.setText(R.string.phase_starting);
                return;
            }
            if (p.title != null && !p.title.contentEquals(h.title.getText())) h.title.setText(p.title);
            h.ring.setProgress(p.fraction);
            if (p.fraction >= 0) h.percent.setTarget(p.fraction * 100); else h.percent.setText("");
            h.status.setText(text.phaseText(p.phase));
            h.speed.setTarget(p.speedBytesPerSec);
            h.eta.setTarget(p.etaSec);
            if (p.totalBytes > 0 && p.phase <= Progress.PHASE_DOWNLOAD) {
                h.status.setText(String.format(Locale.getDefault(), "%s · %s", text.phaseText(p.phase), FormatOption.formatBytes(p.totalBytes)));
            }
        }
    }
}
