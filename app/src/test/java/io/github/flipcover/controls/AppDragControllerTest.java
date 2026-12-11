package io.github.flipcover.controls;

import org.junit.Test;
import static org.junit.Assert.*;

public class AppDragControllerTest {
    @Test public void verticalPagingIgnoresSmallHorizontalThumbDrift() {
        assertFalse(AppDragController.horizontalGesture(12, 40));
        assertFalse(AppDragController.horizontalGesture(-18, 40));
        assertFalse(AppDragController.horizontalGesture(20, 26));
    }

    @Test public void clearlyHorizontalGesturesDoNotStartVerticalPaging() {
        assertTrue(AppDragController.horizontalGesture(40, 10));
        assertTrue(AppDragController.horizontalGesture(-40, 20));
    }

    @Test public void diagonalBorderPrefersStableVerticalWorkspacePaging() {
        assertFalse(AppDragController.horizontalGesture(27, 20));
        assertTrue(AppDragController.horizontalGesture(28, 20));
    }
}
