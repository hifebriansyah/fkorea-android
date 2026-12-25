package id.situs.fkorea;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.Scroller;

public class SwipePager extends ViewGroup {
    public interface OnPageChangeListener {
        void onPageSelected(int page);
    }

    private final Scroller scroller;
    private final int touchSlop;
    private final int minFlingVel;
    private VelocityTracker velocityTracker;
    private OnPageChangeListener listener;

    private int currentPage = 0;
    private float downX, downY, lastX;
    private boolean dragging = false;

    public SwipePager(Context ctx) {
        super(ctx);
        scroller = new Scroller(ctx, new DecelerateInterpolator(1.6f));
        ViewConfiguration vc = ViewConfiguration.get(ctx);
        touchSlop = vc.getScaledTouchSlop();
        minFlingVel = vc.getScaledMinimumFlingVelocity() * 4;
    }

    public void setOnPageChangeListener(OnPageChangeListener l) {
        this.listener = l;
    }

    public void setCurrentPage(int page, boolean animate) {
        int count = getChildCount();
        if (count == 0) return;
        page = Math.max(0, Math.min(count - 1, page));
        currentPage = page;
        int targetX = page * getWidth();
        if (!scroller.isFinished()) scroller.abortAnimation();
        if (animate && getWidth() > 0) {
            int dx = targetX - getScrollX();
            scroller.startScroll(getScrollX(), 0, dx, 0, 240);
            invalidate();
        } else {
            scrollTo(targetX, 0);
        }
        if (listener != null) listener.onPageSelected(page);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
        int cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
        int ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(cw, ch);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).layout(i * w, 0, (i + 1) * w, h);
        }
        scrollTo(currentPage * w, 0);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = lastX = ev.getX();
            downY = ev.getY();
            dragging = false;
            if (!scroller.isFinished()) {
                scroller.abortAnimation();
                dragging = true;
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = Math.abs(ev.getX() - downX);
            float dy = Math.abs(ev.getY() - downY);
            if (dx > touchSlop && dx > dy * 1.25f) {
                dragging = true;
                lastX = ev.getX();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
        velocityTracker.addMovement(ev);

        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = ev.getX();
                downY = ev.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                float x = ev.getX();
                int delta = Math.round(lastX - x);
                lastX = x;
                int maxScroll = Math.max(0, (getChildCount() - 1) * getWidth());
                int nextX = Math.max(0, Math.min(maxScroll, getScrollX() + delta));
                scrollTo(nextX, 0);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                velocityTracker.computeCurrentVelocity(1000);
                float vx = velocityTracker.getXVelocity();
                velocityTracker.recycle();
                velocityTracker = null;
                dragging = false;

                int w = Math.max(1, getWidth());
                int page = currentPage;
                if (Math.abs(vx) > minFlingVel) {
                    page = vx < 0 ? currentPage + 1 : currentPage - 1;
                } else {
                    page = Math.round((float) getScrollX() / w);
                }
                setCurrentPage(page, true);
                return true;
        }
        return super.onTouchEvent(ev);
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.getCurrX(), scroller.getCurrY());
            postInvalidateOnAnimation();
        }
    }
}
