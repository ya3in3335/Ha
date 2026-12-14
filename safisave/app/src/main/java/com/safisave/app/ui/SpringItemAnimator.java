package com.safisave.app.ui;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.RecyclerView;

import com.safisave.app.ui.widget.SpringInterpolator;

/** New rows rise in on a spring instead of the default linear fade. */
public class SpringItemAnimator extends DefaultItemAnimator {
    private final java.util.Set<RecyclerView.ViewHolder> adding = new java.util.HashSet<>();

    public SpringItemAnimator() {
        setSupportsChangeAnimations(false); // progress updates must not cross-fade the card
        setMoveDuration(420);
        setRemoveDuration(220);
    }

    @Override
    public boolean animateAdd(RecyclerView.ViewHolder holder) {
        View v = holder.itemView;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(48 * v.getResources().getDisplayMetrics().density);
        v.setScaleX(0.94f);
        v.setScaleY(0.94f);
        adding.add(holder);
        dispatchAddStarting(holder);
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(650)
                .setInterpolator(new SpringInterpolator(0.7, 11))
                .withEndAction(() -> {
                    if (adding.remove(holder)) dispatchAddFinished(holder);
                    if (!isRunning()) dispatchAnimationsFinished();
                })
                .start();
        return false;
    }

    @Override
    public boolean isRunning() { return !adding.isEmpty() || super.isRunning(); }

    @Override
    public void endAnimations() {
        for (RecyclerView.ViewHolder h : new java.util.ArrayList<>(adding)) endAnimation(h);
        super.endAnimations();
    }

    @Override
    public void endAnimation(@NonNull RecyclerView.ViewHolder item) {
        View v = item.itemView;
        v.animate().cancel();
        v.setAlpha(1f);
        v.setTranslationY(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        if (adding.remove(item)) dispatchAddFinished(item);
        super.endAnimation(item);
    }
}
