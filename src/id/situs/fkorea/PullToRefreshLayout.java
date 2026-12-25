package id.situs.fkorea;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

public class PullToRefreshLayout extends FrameLayout {
    private final View content;
    private final Runnable onRefresh;
    private final LinearLayout header;
    private final ProgressBar spinner;
    private final TextView label;
    private final int touchSlop;
    private final float triggerPx;
    private final float maxPullPx;

    private float startY;
    private float pullPx = 0f;
    private boolean pulling = false;
    private boolean refreshing = false;

    public PullToRefreshLayout(Context ctx, View content, Runnable onRefresh) {
        super(ctx);
        this.content = content;
        this.onRefresh = onRefresh;
        this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        float d = ctx.getResources().getDisplayMetrics().density;
        this.triggerPx = 68f * d;
        this.maxPullPx = 120f * d;

        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int padH = Math.round(14 * d);
        int padV = Math.round(7 * d);
        header.setPadding(padH, padV, padH, padV);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Color.parseColor("#0D5338"));
        pill.setCornerRadius(20 * d);
        pill.setStroke(Math.round(1 * d), Color.parseColor("#DB2777"));
        header.setBackground(pill);

        spinner = new ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall);
        spinner.setVisibility(GONE);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                Math.round(16 * d), Math.round(16 * d));
        spLp.setMargins(0, 0, Math.round(8 * d), 0);
        header.addView(spinner, spLp);

        label = new TextView(ctx);
        label.setTextColor(Color.parseColor("#E2E8F0"));
        label.setTextSize(12f);
        label.setText("Pull to refresh");
        header.addView(label);

        LayoutParams hLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hLp.topMargin = Math.round(10 * d);
        header.setAlpha(0f);
        header.setVisibility(GONE);
        addView(header, hLp);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (refreshing) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startY = ev.getY();
                pulling = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float dy = ev.getY() - startY;
                if (dy > touchSlop && !content.canScrollVertically(-1)) {
                    pulling = true;
                    startY = ev.getY();
                    return true;
                }
                break;
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (refreshing) return true;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                float dy = ev.getY() - startY;
                if (dy <= 0) {
                    pullPx = 0f;
                    updateVisuals(false);
                    return true;
                }
                pullPx = Math.min(maxPullPx, dy * 0.5f);
                updateVisuals(true);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pulling = false;
                if (pullPx >= triggerPx) {
                    setRefreshing(true);
                    if (onRefresh != null) onRefresh.run();
                } else {
                    resetVisuals();
                }
                return true;
        }
        return super.onTouchEvent(ev);
    }

    public void setRefreshing(boolean state) {
        refreshing = state;
        if (state) {
            spinner.setVisibility(VISIBLE);
            label.setText("Refreshing...");
            header.setVisibility(VISIBLE);
            header.animate().alpha(1f).setDuration(120).start();
            content.animate().translationY(triggerPx * 0.65f).setDuration(150).start();
        } else {
            resetVisuals();
        }
    }

    private void updateVisuals(boolean active) {
        content.setTranslationY(pullPx);
        if (active && pullPx > 4f) {
            header.setVisibility(VISIBLE);
            spinner.setVisibility(GONE);
            header.setAlpha(Math.min(1f, pullPx / triggerPx));
            label.setText(pullPx >= triggerPx ? "Release to refresh" : "Pull to refresh");
        } else {
            header.setVisibility(GONE);
            header.setAlpha(0f);
        }
    }

    private void resetVisuals() {
        pullPx = 0f;
        content.animate().translationY(0f).setDuration(180).start();
        header.animate().alpha(0f).setDuration(150).withEndAction(() -> {
            if (!refreshing && !pulling) {
                header.setVisibility(GONE);
                spinner.setVisibility(GONE);
            }
        }).start();
    }
}
