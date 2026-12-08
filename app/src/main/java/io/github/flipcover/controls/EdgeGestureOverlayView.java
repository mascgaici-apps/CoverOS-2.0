package io.github.flipcover.controls;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Narrow, transparent edge touch target for optional cover-display gestures. */
final class EdgeGestureOverlayView extends View {
    private final String edge;
    private final String action;
    private final Runnable trigger;
    private final float threshold;
    private float downX, downY;
    private boolean tracking, triggered;

    EdgeGestureOverlayView(Context context, String edge, String action, Runnable trigger) {
        super(context);
        this.edge = edge;
        this.action = action;
        this.trigger = trigger;
        setClickable(true);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("外屏手势：" + edge + "，动作：" + ActionCatalog.label(context, action));
        threshold = Math.max(ViewConfiguration.get(context).getScaledTouchSlop() * 2.5f,
                48f * context.getResources().getDisplayMetrics().density);
        setBackgroundColor(android.graphics.Color.TRANSPARENT);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = event.getRawX();
                downY = event.getRawY();
                tracking = true;
                triggered = false;
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                if (!tracking) return false;
                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                tracking = false;
                boolean match = switch (edge) {
                    case "left" -> dx >= threshold && dx > Math.abs(dy) * 1.25f;
                    case "right" -> -dx >= threshold && -dx > Math.abs(dy) * 1.25f;
                    case "bottom" -> -dy >= threshold && -dy > Math.abs(dx) * 1.25f;
                    default -> false;
                };
                if (match && !triggered) {
                    triggered = true;
                    performClick();
                    trigger.run();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                tracking = false;
                return true;
            }
            default -> { return tracking; }
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
