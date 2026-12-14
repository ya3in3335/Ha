package com.safisave.app.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.constraintlayout.motion.widget.MotionLayout;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.safisave.app.R;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.ErrorMapper;
import com.safisave.app.engine.FormatOption;
import com.safisave.app.engine.MediaInfo;
import com.safisave.app.engine.Preset;
import com.safisave.app.service.DownloadRepository;
import com.safisave.app.ui.widget.ProgressRingView;
import com.safisave.app.data.DownloadEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Paste / share a link → preview card → choose quality or download the best right away. */
public class HomeFragment extends Fragment {
    private MainViewModel vm;
    private MotionLayout motion;
    private SpringAnimation motionSpring;
    private TextInputEditText input;
    private TextInputLayout inputLayout;
    private Chip clipChip;
    private ImageView thumb;
    private TextView title, subtitle, badge;
    private ProgressRingView ring;
    private MaterialButton chooseButton, quickButton;
    private View previewCard;
    private String clipUrl;
    private String lastRenderedUrl;
    private boolean freshView;
    private final ViewTreeObserver.OnWindowFocusChangeListener focusListener = has -> { if (has) checkClipboard(); };

    private static final FloatPropertyCompat<MotionLayout> PROGRESS = new FloatPropertyCompat<MotionLayout>("progress") {
        @Override public float getValue(MotionLayout m) { return m.getProgress(); }
        @Override public void setValue(MotionLayout m, float v) { m.setProgress(v); }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        motion = v.findViewById(R.id.motion);
        input = v.findViewById(R.id.url_input);
        inputLayout = v.findViewById(R.id.url_layout);
        clipChip = v.findViewById(R.id.clip_chip);
        thumb = v.findViewById(R.id.thumb);
        title = v.findViewById(R.id.title);
        subtitle = v.findViewById(R.id.subtitle);
        badge = v.findViewById(R.id.badge);
        ring = v.findViewById(R.id.preview_ring);
        chooseButton = v.findViewById(R.id.choose_button);
        quickButton = v.findViewById(R.id.quick_button);
        previewCard = v.findViewById(R.id.preview_card);

        // MotionLayout progress follows a spring, never a linear tween.
        motionSpring = new SpringAnimation(motion, PROGRESS);
        motionSpring.setSpring(new SpringForce().setStiffness(SpringForce.STIFFNESS_VERY_LOW * 2.2f).setDampingRatio(0.78f));
        motionSpring.setMinimumVisibleChange(0.002f);

        TextView hero = v.findViewById(R.id.hero_title);
        hero.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol) return;
            hero.getPaint().setShader(new LinearGradient(0, 0, r - l, 0,
                    new int[]{ContextCompat.getColor(requireContext(), R.color.brand),
                            ContextCompat.getColor(requireContext(), R.color.brand_pink),
                            ContextCompat.getColor(requireContext(), R.color.brand_cyan)},
                    null, Shader.TileMode.CLAMP));
            hero.invalidate();
        });

        v.findViewById(R.id.fetch_button).setOnClickListener(b -> submit());
        input.setOnEditorActionListener((tv, action, ev) -> {
            if (action == EditorInfo.IME_ACTION_GO) { submit(); return true; }
            return false;
        });
        inputLayout.setEndIconOnClickListener(b -> pasteFromClipboard());
        v.findViewById(R.id.batch_button).setOnClickListener(b -> BatchDialog.show(this));
        clipChip.setOnClickListener(c -> {
            if (clipUrl != null) {
                input.setText(clipUrl);
                clipChip.setVisibility(View.GONE);
                submit();
            }
        });

        freshView = true;
        vm.state().observe(getViewLifecycleOwner(), this::render);
    }

    @Override
    public void onResume() {
        super.onResume();
        View v = getView();
        if (v != null) {
            v.getViewTreeObserver().addOnWindowFocusChangeListener(focusListener);
            v.post(this::checkClipboard);
        }
    }

    @Override
    public void onPause() {
        View v = getView();
        if (v != null) v.getViewTreeObserver().removeOnWindowFocusChangeListener(focusListener);
        super.onPause();
    }

    private void springTo(float p) {
        if (freshView) {
            // View re-created (e.g. back from the picker): jump to the state, no replayed animation.
            freshView = false;
            motionSpring.cancel();
            motion.setProgress(p);
            return;
        }
        motionSpring.animateToFinalPosition(p);
    }

    private void submit() {
        CharSequence text = input.getText();
        String url = UrlUtils.firstUrl(text);
        if (url == null && text != null && text.toString().trim().matches("^[\\w.-]+\\.[a-z]{2,}/\\S*$")) {
            url = "https://" + text.toString().trim();
        }
        if (url == null) {
            inputLayout.setError(getString(R.string.invalid_url));
            Haptics.reject(inputLayout);
            return;
        }
        inputLayout.setError(null);
        hideKeyboard();
        freshView = false;
        vm.fetch(url);
    }

    private void render(MainViewModel.InfoState s) {
        switch (s.status) {
            case IDLE:
                freshView = false;
                springTo(0f);
                lastRenderedUrl = null;
                return;
            case LOADING:
                if (s.url != null && (input.getText() == null || !s.url.contentEquals(input.getText()))) input.setText(s.url);
                ring.setVisibility(View.VISIBLE);
                ring.setState(ProgressRingView.STATE_INDETERMINATE);
                title.setText(R.string.fetching);
                subtitle.setText(s.url);
                badge.setVisibility(View.GONE);
                thumb.setImageDrawable(null);
                thumb.setImageTintList(null);
                thumb.setBackgroundColor(com.google.android.material.color.MaterialColors.getColor(thumb,
                        com.google.android.material.R.attr.colorSurfaceVariant));
                setActionsEnabled(false);
                springTo(1f);
                return;
            case ERROR:
                ring.setVisibility(View.VISIBLE);
                ring.setState(ProgressRingView.STATE_ERROR);
                title.setText(ErrorMapper.message(s.errorKind));
                subtitle.setText(s.errorDetail);
                chooseButton.setEnabled(true);
                chooseButton.setText(R.string.action_retry);
                chooseButton.setOnClickListener(b -> vm.fetch(s.url));
                quickButton.setEnabled(false);
                Haptics.reject(previewCard);
                springTo(1f);
                return;
            case LOADED:
            default:
                break;
        }
        MediaInfo info = s.info;
        springTo(1f);
        ring.setVisibility(View.GONE);
        title.setText(info.title);
        boolean firstRender = !TextUtils.equals(lastRenderedUrl, s.url);
        lastRenderedUrl = s.url;
        if (info.thumbnail != null) {
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Glide.with(this).load(info.thumbnail).transition(DrawableTransitionOptions.withCrossFade(350)).centerCrop().into(thumb);
        } else {
            thumb.setScaleType(ImageView.ScaleType.CENTER);
            thumb.setBackgroundResource(R.drawable.bg_brand_gradient);
            thumb.setImageResource(info.isPlaylist ? R.drawable.ic_queue : R.drawable.ic_movie);
            thumb.setImageTintList(android.content.res.ColorStateList.valueOf(0xCCFFFFFF));
        }
        if (info.isPlaylist) {
            badge.setVisibility(View.VISIBLE);
            badge.setText(getResources().getQuantityString(R.plurals.playlist_items, info.entries.size(), info.entries.size()));
            subtitle.setText(TextUtils.isEmpty(info.uploader) ? getString(R.string.playlist_label)
                    : getString(R.string.playlist_label) + " · " + info.uploader);
            chooseButton.setText(R.string.choose_quality);
            chooseButton.setOnClickListener(b -> ((MainActivity) requireActivity()).pushDetail(new PlaylistFragment(), previewCard));
            quickButton.setOnClickListener(b -> quickPlaylist(info));
        } else {
            String dur = UrlUtils.formatDuration(info.durationSec);
            badge.setVisibility(dur.isEmpty() ? View.GONE : View.VISIBLE);
            badge.setText(dur);
            StringBuilder sub = new StringBuilder();
            if (!TextUtils.isEmpty(info.uploader)) sub.append(info.uploader);
            FormatOption best = info.bestVideo();
            if (best != null) {
                if (sub.length() > 0) sub.append(" · ");
                sub.append(best.resolutionLabel()).append(" ").append(FormatOption.prettyCodec(best.vcodec));
            }
            subtitle.setText(sub);
            chooseButton.setText(R.string.choose_quality);
            chooseButton.setOnClickListener(b -> ((MainActivity) requireActivity()).pushDetail(new FormatFragment(), previewCard));
            quickButton.setOnClickListener(b -> quickSingle(info));
        }
        setActionsEnabled(true);
        if (firstRender) Haptics.tick(previewCard);
    }

    private void setActionsEnabled(boolean enabled) {
        chooseButton.setEnabled(enabled);
        quickButton.setEnabled(enabled);
    }

    private void quickSingle(MediaInfo info) {
        Preset preset = Preset.fromKey(new Settings(requireContext()).defaultPreset());
        DownloadRepository.enqueue(requireContext(), Jobs.fromPreset(requireContext(), info.url, info, preset, null, null));
        Haptics.confirm(quickButton);
        ((MainActivity) requireActivity()).openQueueFrom(quickButton);
        vm.reset();
        input.setText(null);
    }

    private void quickPlaylist(MediaInfo info) {
        Preset preset = Preset.fromKey(new Settings(requireContext()).defaultPreset());
        String group = UUID.randomUUID().toString();
        List<DownloadEntity> jobs = new ArrayList<>();
        for (MediaInfo.PlaylistEntry e : info.entries) {
            DownloadEntity j = Jobs.fromPreset(requireContext(), e.url, null, preset, null, null);
            j.title = e.title;
            j.thumbnail = e.thumbnail;
            j.durationSec = e.durationSec;
            j.playlistTitle = info.title;
            j.groupId = group;
            jobs.add(j);
        }
        DownloadRepository.enqueueAll(requireContext(), jobs);
        ((MainActivity) requireActivity()).openQueueFrom(quickButton);
        vm.reset();
        input.setText(null);
    }

    private void pasteFromClipboard() {
        String url = readClipboardUrl();
        if (url != null) {
            input.setText(url);
            submit();
        }
    }

    /** Offers a link already on the clipboard (Android 10+ only allows this while focused). */
    private void checkClipboard() {
        if (!isAdded() || !new Settings(requireContext()).clipboardDetect()) return;
        String url = readClipboardUrl();
        MainViewModel.InfoState s = vm.state().getValue();
        boolean busy = s != null && s.status != MainViewModel.Status.IDLE;
        if (url != null && !busy && (input.getText() == null || !url.contentEquals(input.getText()))) {
            clipUrl = url;
            clipChip.setText(getString(R.string.clipboard_found) + " · " + shorten(url));
            if (clipChip.getVisibility() != View.VISIBLE) {
                clipChip.setVisibility(View.VISIBLE);
                com.safisave.app.ui.widget.Springs.enter(clipChip, 0);
            }
        } else if (busy || url == null) {
            clipChip.setVisibility(View.GONE);
        }
    }

    @Nullable
    private String readClipboardUrl() {
        try {
            ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            return UrlUtils.firstUrl(clip.getItemAt(0).coerceToText(requireContext()));
        } catch (Exception e) {
            return null;
        }
    }

    private static String shorten(String url) {
        String u = url.replaceFirst("^https?://(www\\.)?", "");
        return u.length() > 28 ? u.substring(0, 27) + "…" : u;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.clearFocus();
    }
}
