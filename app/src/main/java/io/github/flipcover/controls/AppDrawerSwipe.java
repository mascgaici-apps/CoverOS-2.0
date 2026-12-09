package io.github.flipcover.controls;

/** Direction and slop policy for expanding the collapsed app drawer. */
final class AppDrawerSwipe {
    private AppDrawerSwipe() { }

    static boolean shouldExpand(float dx, float dy, float touchSlop) {
        return -dy > touchSlop && -dy > Math.abs(dx) * 1.15f;
    }

    static boolean shouldCancelForHorizontal(float dx, float dy, float touchSlop) {
        return Math.abs(dx) > touchSlop && Math.abs(dx) > -dy;
    }
}
