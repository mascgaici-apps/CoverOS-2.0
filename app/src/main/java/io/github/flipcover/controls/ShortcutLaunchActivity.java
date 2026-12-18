package io.github.flipcover.controls;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Display;
import android.widget.Toast;

/**
 * Foreground click trampoline used only by the shortcut-center card.
 *
 * This path intentionally starts the selected app directly from the foreground Activity.
 * It must not inherit the floating launcher's asynchronous Shizuku rotation/portrait policy:
 * a transient display re-query there could cancel an otherwise valid cover-screen tap.
 */
public final class ShortcutLaunchActivity extends Activity {
    static final String EXTRA_APP_ID = "shortcut_center_app_id";
    static final String EXTRA_WIDGET_ID = "shortcut_center_widget_id";
    private boolean dispatched;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        if (state != null) { finish(); return; }
    }

    @Override protected void onResume() {
        super.onResume();
        if (dispatched || isFinishing()) return;
        dispatched = true;
        long request = CoverApp.launcher(this).diagnostics.begin("shortcut_center");
        String id = getIntent().getStringExtra(EXTRA_APP_ID);
        ComponentName component = id != null && id.startsWith("app:")
                ? ActionCatalog.component(id) : null;
        Display activityDisplay = getWindowManager().getDefaultDisplay();
        int target = activityDisplay == null ? -1 : activityDisplay.getDisplayId();

        // The trampoline is launched by the widget host on the chosen cover display.
        // Trust that actual Activity display instead of re-selecting it asynchronously:
        // Samsung can transiently change DisplayManager's enumeration during handoff.
        if (target <= 0 || !activityDisplay.isValid()) {
            CoverApp.launcher(this).diagnostics.event(request,
                    "shortcut_rejected reason=activity_not_on_cover_display target=" + target);
            Toast.makeText(this, "请从外屏快捷中心启动应用", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (component == null) {
            CoverApp.launcher(this).diagnostics.event(request, "shortcut_rejected reason=invalid_component");
            Toast.makeText(this, "应用入口已失效，请刷新应用列表", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        try {
            getPackageManager().getActivityInfo(component, 0);
            startActivity(AppLauncher.applicationIntent(component),
                    ActivityOptions.makeBasic().setLaunchDisplayId(target).toBundle());
            CoverApp.launcher(this).diagnostics.event(request,
                    "shortcut_direct_start returned target=" + target + " visibility=unconfirmed");
        } catch (PackageManager.NameNotFoundException error) {
            CoverApp.launcher(this).diagnostics.event(request, "shortcut_component_missing");
            Toast.makeText(this, "应用入口已失效，请刷新应用列表", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException error) {
            CoverApp.launcher(this).diagnostics.event(request,
                    "shortcut_start_exception=" + error.getClass().getSimpleName());
            Toast.makeText(this, error instanceof SecurityException
                    ? "系统未允许在外屏打开此应用"
                    : error instanceof android.content.ActivityNotFoundException
                    ? "应用入口已失效，请刷新应用列表"
                    : "暂时无法打开此应用", Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
