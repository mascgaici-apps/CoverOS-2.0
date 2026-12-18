package io.github.flipcover.controls;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Static Android-framework regression checks for the standalone shortcut-center widget. */
final class ShortcutCenterChecks {
    private final Instrumentation test;
    private int assertions;

    ShortcutCenterChecks(Instrumentation test) { this.test = test; }

    private void require(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    String run() throws Exception {
        var context = test.getTargetContext();
        PackageManager pm = context.getPackageManager();

        var receiver = pm.getReceiverInfo(
                new ComponentName(context, ShortcutCenterProvider.class),
                PackageManager.GET_META_DATA);
        require(receiver != null, "shortcut-center widget provider is registered");
        require(receiver.metaData != null
                        && receiver.metaData.getInt("android.appwidget.provider") != 0,
                "provider declares an app-widget descriptor");

        ServiceInfo service = pm.getServiceInfo(
                new ComponentName(context, ShortcutCenterService.class),
                PackageManager.GET_META_DATA);
        require(service.exported, "RemoteViews collection service is bindable by widget host");
        require("android.permission.BIND_REMOTEVIEWS".equals(service.permission),
                "collection service is protected by BIND_REMOTEVIEWS");

        ActivityInfo activity = pm.getActivityInfo(
                new ComponentName(context, ShortcutLaunchActivity.class),
                PackageManager.GET_META_DATA);
        require(!activity.exported, "shortcut launch trampoline is not externally exported");

        FrameLayout parent = new FrameLayout(context);
        View card = LayoutInflater.from(context).inflate(R.layout.shortcut_center, parent, false);
        GridView grid = card.findViewById(R.id.shortcut_grid);
        require(grid != null, "shortcut grid exists in card layout");
        int measureWidth = context.getResources().getDisplayMetrics().widthPixels;
        int measureHeight = context.getResources().getDisplayMetrics().heightPixels;
        grid.measure(View.MeasureSpec.makeMeasureSpec(measureWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(measureHeight, View.MeasureSpec.EXACTLY));
        grid.layout(0, 0, measureWidth, measureHeight);
        require(grid.getNumColumns() == 6, "shortcut grid displays six columns after layout measurement");
        require(card.findViewById(R.id.shortcut_empty) instanceof TextView,
                "empty catalog state has a text view");

        View tile = LayoutInflater.from(context).inflate(
                R.layout.shortcut_center_item, parent, false);
        require(tile instanceof LinearLayout, "shortcut tile uses a vertical icon-and-label layout");
        require(tile.findViewById(R.id.shortcut_icon) instanceof ImageView,
                "shortcut tile contains an app icon");
        require(tile.findViewById(R.id.shortcut_label) instanceof TextView,
                "shortcut tile contains an app label");
        int expectedHeight = Math.round(64 * context.getResources().getDisplayMetrics().density);
        require(tile.getLayoutParams() != null
                        && tile.getLayoutParams().height == expectedHeight,
                "shortcut tile height is 64dp for five visible rows");

        return "PASS: shortcut center; " + assertions + " assertions";
    }
}
