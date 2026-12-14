package com.safisave.app.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.transition.MaterialContainerTransform;
import com.google.android.material.transition.MaterialSharedAxis;
import com.safisave.app.R;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.FormatOption;
import com.safisave.app.engine.MediaInfo;
import com.safisave.app.engine.Preset;
import com.safisave.app.service.DownloadRepository;
import com.safisave.app.ui.widget.SpringInterpolator;
import com.safisave.app.ui.widget.Springs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Shows the real streams yt-dlp found (resolution, fps, codec, bitrate, size) next to the presets,
 * so the user can verify the true maximum quality. The best option is pre-selected.
 */
public class FormatFragment extends Fragment {
    private MediaInfo info;
    private final List<MaterialCardView> cards = new ArrayList<>();
    private Object selection; // a Preset or a FormatOption
    private ExtendedFloatingActionButton fab;
    private MaterialButtonToggleGroup containerGroup;
    private View containerTitle;
    private ChipGroup subsGroup;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MaterialContainerTransform t = new MaterialContainerTransform();
        t.setDrawingViewId(R.id.content);
        t.setScrimColor(Color.TRANSPARENT);
        t.setDuration(650);
        t.setInterpolator(new SpringInterpolator(0.82, 10));
        t.setFadeMode(MaterialContainerTransform.FADE_MODE_THROUGH);
        setSharedElementEnterTransition(t);
        MaterialSharedAxis enter = new MaterialSharedAxis(MaterialSharedAxis.Y, true);
        enter.setInterpolator(new SpringInterpolator(0.85, 9));
        setEnterTransition(enter);
        setReturnTransition(new MaterialSharedAxis(MaterialSharedAxis.Y, false));
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_format, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        MainViewModel vm = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        info = vm.currentInfo();
        if (info == null) {
            getParentFragmentManager().popBackStack();
            return;
        }
        v.findViewById(R.id.back).setOnClickListener(b -> getParentFragmentManager().popBackStack());
        fab = v.findViewById(R.id.download_fab);
        containerGroup = v.findViewById(R.id.container_group);
        containerTitle = v.findViewById(R.id.container_title);
        subsGroup = v.findViewById(R.id.subs);

        // Header
        ImageView thumb = v.findViewById(R.id.thumb);
        if (info.thumbnail != null) {
            Glide.with(this).load(info.thumbnail).centerCrop().into(thumb);
        } else {
            thumb.setScaleType(ImageView.ScaleType.CENTER);
            thumb.setBackgroundResource(R.drawable.bg_brand_gradient);
            thumb.setImageResource(R.drawable.ic_movie);
            thumb.setImageTintList(android.content.res.ColorStateList.valueOf(0xCCFFFFFF));
        }
        ((TextView) v.findViewById(R.id.title)).setText(info.title);
        ((TextView) v.findViewById(R.id.meta)).setText(UrlUtils.joinMeta(info.uploader, info.extractor));
        TextView duration = v.findViewById(R.id.duration);
        String dur = UrlUtils.formatDuration(info.durationSec);
        duration.setVisibility(dur.isEmpty() ? View.GONE : View.VISIBLE);
        duration.setText(dur);
        TextView maxBadge = v.findViewById(R.id.max_badge);
        FormatOption best = info.bestVideo();
        if (best != null) {
            maxBadge.setText(best.resolutionLabel() + " · " + FormatOption.prettyCodec(best.vcodec));
        } else {
            maxBadge.setVisibility(View.GONE);
        }

        LayoutInflater inflater = LayoutInflater.from(requireContext());
        long delay = 80;

        // Presets
        LinearLayout presets = v.findViewById(R.id.presets);
        for (Preset p : Preset.values()) {
            String size = FormatOption.formatBytes(estimate(p));
            MaterialCardView card = addOption(inflater, presets, p.audio ? R.drawable.ic_music : R.drawable.ic_sparkle,
                    getString(p.label), getString(p.description), size, p == Preset.ORIGINAL, p);
            Springs.enter(card, delay);
            delay += 35;
        }

        // Real video streams
        LinearLayout videos = v.findViewById(R.id.video_streams);
        FormatOption bestAudio = info.bestAudio();
        for (FormatOption f : info.videoFormats) {
            String sub = f.codecLabel();
            if (!f.bitrateLabel().isEmpty()) sub += " · " + f.bitrateLabel();
            if (!f.hasAudio()) sub += " " + getString(R.string.video_only_merged);
            if (f.ext != null) sub += " · " + f.ext;
            long est = f.estimatedSize(bestAudio, info.durationSec);
            String size = est > 0 ? (f.sizeApprox ? "~" : "") + FormatOption.formatBytes(est) : getString(R.string.size_unknown);
            MaterialCardView card = addOption(inflater, videos, R.drawable.ic_movie, f.resolutionLabel(), sub, size, f == best, f);
            if (delay < 900) { Springs.enter(card, delay); delay += 30; }
        }
        boolean hasVideos = !info.videoFormats.isEmpty();
        v.findViewById(R.id.video_title).setVisibility(hasVideos ? View.VISIBLE : View.GONE);

        // Real audio streams
        LinearLayout audios = v.findViewById(R.id.audio_streams);
        for (FormatOption f : info.audioFormats) {
            String sub = f.bitrateLabel() + (f.ext != null ? " · " + f.ext : "") + (f.note != null && !f.note.isEmpty() ? " · " + f.note : "");
            long est = f.estimatedSize(null, info.durationSec);
            String size = est > 0 ? (f.sizeApprox ? "~" : "") + FormatOption.formatBytes(est) : getString(R.string.size_unknown);
            addOption(inflater, audios, R.drawable.ic_music, f.codecLabel(), sub, size, f == bestAudio, f);
        }
        v.findViewById(R.id.audio_title).setVisibility(info.audioFormats.isEmpty() ? View.GONE : View.VISIBLE);

        // Subtitles: tracks the site offers; the defaults from settings are pre-checked.
        List<String> defaults = Arrays.asList(new Settings(requireContext()).defaultSubLangs().toLowerCase(Locale.US).split("\\s*,\\s*"));
        for (MediaInfo.SubtitleTrack t : info.subtitles) {
            Chip chip = (Chip) inflater.inflate(R.layout.item_sub_chip, subsGroup, false);
            chip.setText(t.name + (t.automatic ? " · " + getString(R.string.auto_caption) : ""));
            chip.setTag(t);
            chip.setChecked(defaults.contains(t.lang.toLowerCase(Locale.US)) && !t.automatic);
            subsGroup.addView(chip);
        }
        boolean hasSubs = !info.subtitles.isEmpty();
        v.findViewById(R.id.subs_title).setVisibility(hasSubs ? View.VISIBLE : View.GONE);
        subsGroup.setVisibility(hasSubs ? View.VISIBLE : View.GONE);

        containerGroup.check(R.id.container_mkv);
        containerGroup.addOnButtonCheckedListener((g, id, checked) -> updateFab());

        select(Preset.fromKey(new Settings(requireContext()).defaultPreset()));
        fab.setOnClickListener(b -> download());
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) fab.getLayoutParams();
        lp.bottomMargin += ((MainActivity) requireActivity()).bottomInset();
        fab.setLayoutParams(lp);
        fab.setScaleX(0f);
        fab.setScaleY(0f);
        fab.postDelayed(() -> Springs.scale(fab, 1f), 320);
    }

    private MaterialCardView addOption(LayoutInflater inflater, LinearLayout parent, @DrawableRes int icon,
                                       String title, String subtitle, String size, boolean best, Object tag) {
        MaterialCardView card = (MaterialCardView) inflater.inflate(R.layout.item_option, parent, false);
        ((ImageView) card.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) card.findViewById(R.id.option_title)).setText(title);
        ((TextView) card.findViewById(R.id.option_subtitle)).setText(subtitle);
        ((TextView) card.findViewById(R.id.option_size)).setText(size);
        card.findViewById(R.id.option_badge).setVisibility(best ? View.VISIBLE : View.GONE);
        card.setTag(tag);
        card.setOnClickListener(c -> {
            Haptics.tick(c);
            select(tag);
        });
        parent.addView(card);
        cards.add(card);
        return card;
    }

    private void select(Object tag) {
        selection = tag;
        int primary = MaterialColors.getColor(fab, androidx.appcompat.R.attr.colorPrimary);
        int stroke = androidx.core.content.ContextCompat.getColorStateList(requireContext(), R.color.glass_stroke).getDefaultColor();
        for (MaterialCardView c : cards) {
            boolean on = c.getTag() == tag;
            c.setChecked(on);
            c.setStrokeColor(on ? primary : stroke);
            c.setStrokeWidth(Math.round((on ? 2f : 1f) * getResources().getDisplayMetrics().density));
        }
        boolean video = isVideoSelection();
        containerTitle.setVisibility(video ? View.VISIBLE : View.GONE);
        containerGroup.setVisibility(video ? View.VISIBLE : View.GONE);
        if (tag == Preset.BEST_MP4) containerGroup.check(R.id.container_mp4);
        else if (tag instanceof Preset && video) containerGroup.check(R.id.container_mkv);
        updateFab();
    }

    private boolean isVideoSelection() {
        if (selection instanceof Preset) return !((Preset) selection).audio;
        return selection instanceof FormatOption && ((FormatOption) selection).hasVideo();
    }

    private String container() {
        return containerGroup.getCheckedButtonId() == R.id.container_mp4 ? "mp4" : "mkv";
    }

    private void updateFab() {
        long size;
        if (selection instanceof Preset) size = estimate((Preset) selection);
        else size = ((FormatOption) selection).estimatedSize(info.bestAudio(), info.durationSec);
        fab.setText(size > 0 ? getString(R.string.action_download) + " · " + FormatOption.formatBytes(size)
                : getString(R.string.action_download));
    }

    /** Rough size of what a preset would pick, from the stream list. */
    private long estimate(Preset p) {
        FormatOption audio = info.bestAudio();
        switch (p) {
            case AUDIO_ORIGINAL:
            case AUDIO_MP3:
                return audio != null ? audio.estimatedSize(null, info.durationSec) : 0;
            case BEST_MP4:
                for (FormatOption f : info.videoFormats)
                    if (f.vcodec != null && f.vcodec.startsWith("avc1")) return f.estimatedSize(audio, info.durationSec);
                return 0;
            case P1080: return capped(1080, audio);
            case P720: return capped(720, audio);
            case P480: return capped(480, audio);
            default:
                FormatOption best = info.bestVideo();
                return best != null ? best.estimatedSize(audio, info.durationSec) : 0;
        }
    }

    private long capped(int h, FormatOption audio) {
        for (FormatOption f : info.videoFormats) if (f.height > 0 && f.height <= h) return f.estimatedSize(audio, info.durationSec);
        return 0;
    }

    @Nullable
    private String selectedSubs() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < subsGroup.getChildCount(); i++) {
            Chip c = (Chip) subsGroup.getChildAt(i);
            if (!c.isChecked()) continue;
            MediaInfo.SubtitleTrack t = (MediaInfo.SubtitleTrack) c.getTag();
            if (sb.length() > 0) sb.append(',');
            sb.append(t.automatic ? t.lang + "-orig" : t.lang);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private void download() {
        DownloadEntity job;
        String subs = selectedSubs();
        if (selection instanceof Preset) {
            job = Jobs.fromPreset(requireContext(), info.url, info, (Preset) selection,
                    isVideoSelection() ? container() : null, subs == null ? "" : subs);
            if (job.subLangs != null && job.subLangs.isEmpty()) job.subLangs = null;
        } else {
            job = Jobs.fromFormat(requireContext(), info, (FormatOption) selection, container(), subs);
        }
        DownloadRepository.enqueue(requireContext(), job);
        Haptics.confirm(fab);
        new ViewModelProvider(requireActivity()).get(MainViewModel.class).reset();
        ((MainActivity) requireActivity()).openQueueFrom(fab);
    }
}
