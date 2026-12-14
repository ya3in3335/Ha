package com.safisave.app.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.transition.MaterialFadeThrough;
import com.safisave.app.R;
import com.safisave.app.data.Settings;
import com.safisave.app.engine.EngineManager;
import com.safisave.app.ui.widget.MeshGradientView;
import com.safisave.app.ui.widget.ProgressRingView;
import com.safisave.app.ui.widget.SpringInterpolator;
import com.safisave.app.ui.widget.Springs;

/** Single activity: a mesh background, a fragment container and a floating navigation pill. */
public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_TAB = "tab";
    public static final String TAB_HOME = "home";
    public static final String TAB_QUEUE = "queue";
    public static final String TAB_HISTORY = "history";
    public static final String TAB_SETTINGS = "settings";

    private BottomNavigationView nav;
    private View navHolder;
    private MeshGradientView mesh;
    private MainViewModel viewModel;
    private Settings settings;
    private String currentTab;
    private boolean suppressNavCallback;
    private int bottomInset;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        settings = new Settings(this);
        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        mesh = findViewById(R.id.mesh);
        nav = findViewById(R.id.nav);
        navHolder = findViewById(R.id.nav_holder);
        View content = findViewById(R.id.content);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            content.setPadding(bars.left, bars.top, bars.right, 0);
            bottomInset = bars.bottom;
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) navHolder.getLayoutParams();
            lp.bottomMargin = bars.bottom + dp(14);
            navHolder.setLayoutParams(lp);
            return insets;
        });

        // The pill floats above the system bar (its margin handles the inset), so the
        // navigation view itself must not add the inset as padding or its items get squashed.
        ViewCompat.setOnApplyWindowInsetsListener(nav, (v, insets) -> WindowInsetsCompat.CONSUMED);
        nav.setOnItemSelectedListener(item -> {
            if (suppressNavCallback) return true;
            int id = item.getItemId();
            String tab = id == R.id.tab_queue ? TAB_QUEUE : id == R.id.tab_history ? TAB_HISTORY
                    : id == R.id.tab_settings ? TAB_SETTINGS : TAB_HOME;
            showTab(tab, true);
            return true;
        });
        nav.setOnItemReselectedListener(item -> {
            if (item.getItemId() == R.id.tab_home) popDetails();
        });

        getSupportFragmentManager().addOnBackStackChangedListener(() ->
                setNavVisible(getSupportFragmentManager().getBackStackEntryCount() == 0));

        if (savedInstanceState == null) {
            showTab(TAB_HOME, false);
            handleIntent(getIntent());
        } else {
            currentTab = savedInstanceState.getString("tab", TAB_HOME);
        }

        setupEngineOverlay();
        if (!settings.disclaimerAccepted()) showDisclaimer(); else requestPermissions();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("tab", currentTab);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** Share sheet (ACTION_SEND text), "open with" (ACTION_VIEW) and notification taps. */
    private void handleIntent(@Nullable Intent intent) {
        if (intent == null) return;
        String url = null;
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            url = UrlUtils.firstUrl(intent.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            Uri data = intent.getData();
            if (data != null) url = data.toString();
        }
        if (url != null) {
            selectTab(TAB_HOME);
            viewModel.fetch(url);
            return;
        }
        String tab = intent.getStringExtra(EXTRA_TAB);
        if (tab != null) selectTab(tab);
    }

    public void selectTab(String tab) {
        popDetails();
        suppressNavCallback = true;
        nav.setSelectedItemId(TAB_QUEUE.equals(tab) ? R.id.tab_queue : TAB_HISTORY.equals(tab) ? R.id.tab_history
                : TAB_SETTINGS.equals(tab) ? R.id.tab_settings : R.id.tab_home);
        suppressNavCallback = false;
        showTab(tab, true);
    }

    private void showTab(String tab, boolean animate) {
        if (tab.equals(currentTab) && getSupportFragmentManager().findFragmentById(R.id.content) != null) return;
        popDetails();
        Fragment f;
        switch (tab) {
            case TAB_QUEUE: f = new QueueFragment(); break;
            case TAB_HISTORY: f = new HistoryFragment(); break;
            case TAB_SETTINGS: f = new SettingsFragment(); break;
            default: f = new HomeFragment(); break;
        }
        if (animate) {
            MaterialFadeThrough enter = new MaterialFadeThrough();
            enter.setInterpolator(new SpringInterpolator(0.85, 9));
            enter.setDuration(520);
            f.setEnterTransition(enter);
            Fragment old = getSupportFragmentManager().findFragmentById(R.id.content);
            if (old != null) {
                MaterialFadeThrough exit = new MaterialFadeThrough();
                exit.setDuration(260);
                old.setExitTransition(exit);
            }
        }
        currentTab = tab;
        getSupportFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.content, f, tab)
                .commit();
    }

    private void popDetails() {
        FragmentManager fm = getSupportFragmentManager();
        if (fm.getBackStackEntryCount() > 0 && !fm.isStateSaved()) {
            fm.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }
    }

    /** Pushes a detail screen (format / playlist picker) with a shared-element container transform. */
    public void pushDetail(Fragment f, @Nullable View shared) {
        androidx.fragment.app.FragmentTransaction tx = getSupportFragmentManager().beginTransaction()
                .setReorderingAllowed(true);
        if (shared != null && shared.getTransitionName() != null) tx.addSharedElement(shared, shared.getTransitionName());
        tx.replace(R.id.content, f, "detail").addToBackStack("detail").commit();
    }

    /** After queuing from a picker: container-transform the Download button into the queue screen. */
    public void openQueueFrom(@Nullable View fab) {
        mesh.pulse();
        FragmentManager fm = getSupportFragmentManager();
        if (fm.getBackStackEntryCount() > 0) fm.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        suppressNavCallback = true;
        nav.setSelectedItemId(R.id.tab_queue);
        suppressNavCallback = false;
        QueueFragment q = new QueueFragment();
        currentTab = TAB_QUEUE;
        androidx.fragment.app.FragmentTransaction tx = fm.beginTransaction().setReorderingAllowed(true);
        if (fab != null && fab.isAttachedToWindow() && fab.getTransitionName() != null) {
            q.setSharedFrom(fab.getTransitionName());
            tx.addSharedElement(fab, fab.getTransitionName());
        }
        tx.replace(R.id.content, q, TAB_QUEUE).commit();
    }

    public void pulseBackground() { mesh.pulse(); }

    /** Height of the system navigation bar, for views that float above it (FABs). */
    public int bottomInset() { return bottomInset; }

    private void setNavVisible(boolean visible) {
        float target = visible ? 0f : navHolder.getHeight() + dp(80);
        Springs.to(navHolder, DynamicAnimation.TRANSLATION_Y, target, SpringForce.STIFFNESS_LOW, 0.75f);
    }

    private void setupEngineOverlay() {
        View overlay = findViewById(R.id.engine_overlay);
        ProgressRingView ring = findViewById(R.id.engine_ring);
        android.widget.TextView desc = findViewById(R.id.engine_desc);
        ring.setState(ProgressRingView.STATE_INDETERMINATE);
        Runnable show = () -> {
            if (!EngineManager.get().isReady() && EngineManager.get().state().getValue() == EngineManager.State.INITIALIZING) {
                overlay.setAlpha(0f);
                overlay.setVisibility(View.VISIBLE);
                overlay.animate().alpha(1f).setDuration(250).start();
            }
        };
        overlay.postDelayed(show, 350); // avoid a flash when the engine is already unpacked
        EngineManager.get().state().observe(this, s -> {
            if (s == EngineManager.State.READY || s == EngineManager.State.UPDATING) {
                overlay.removeCallbacks(show);
                if (overlay.getVisibility() == View.VISIBLE) {
                    ring.setState(ProgressRingView.STATE_SUCCESS);
                    overlay.animate().alpha(0f).setStartDelay(600).setDuration(350)
                            .withEndAction(() -> overlay.setVisibility(View.GONE)).start();
                }
            } else if (s == EngineManager.State.FAILED) {
                overlay.removeCallbacks(show);
                overlay.setAlpha(1f);
                overlay.setVisibility(View.VISIBLE);
                ring.setState(ProgressRingView.STATE_ERROR);
                desc.setText(getString(R.string.engine_failed, String.valueOf(EngineManager.get().initError())));
            }
        });
    }

    private void showDisclaimer() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.disclaimer_title)
                .setMessage(R.string.disclaimer_msg)
                .setIcon(R.drawable.ic_sparkle)
                .setCancelable(false)
                .setPositiveButton(R.string.disclaimer_accept, (d, w) -> {
                    settings.setDisclaimerAccepted();
                    requestPermissions();
                })
                .show();
    }

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && ContextCompat.checkSelfPermission(this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
