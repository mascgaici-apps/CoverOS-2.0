package io.github.flipcover.controls;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.widget.Toast;

/**
 * Foreground handoff for app launches initiated by the floating accessibility overlay.
 * The overlay itself is a Service window; Android 14+ may silently deny direct BAL starts.
 */
public final class AppLaunchActivity extends Activity {
    static final String EXTRA_COMPONENT = "app_handoff_component";
    static final String EXTRA_DISPLAY = "app_handoff_display";
    static final String EXTRA_REQUEST = "app_handoff_request";
    static final String EXTRA_OWNER_WIDGET = "app_handoff_owner_widget";
    static final String EXTRA_OWNER_GENERATION = "app_handoff_owner_generation";
    static final String EXTRA_OWNER_CARD_GENERATION = "app_handoff_owner_card_generation";
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean dispatched;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        if (state != null) { finish(); return; }
    }

    @Override protected void onResume() {
        super.onResume();
        main.post(this::dispatch);
    }

    private void dispatch() {
        if (dispatched || isFinishing() || isDestroyed()) return;
        dispatched = true;
        Intent entry = getIntent();
        String flattened = entry.getStringExtra(EXTRA_COMPONENT);
        int target = entry.getIntExtra(EXTRA_DISPLAY, -1);
        long request = entry.getLongExtra(EXTRA_REQUEST, -1L);
        int ownerWidget = entry.getIntExtra(EXTRA_OWNER_WIDGET, -1);
        long ownerGeneration = entry.getLongExtra(EXTRA_OWNER_GENERATION, -1L);
        long ownerCardGeneration = entry.getLongExtra(EXTRA_OWNER_CARD_GENERATION, -1L);
        AppLauncher launcher = CoverApp.launcher(this);
        AppLaunchDiagnostics diagnostics = launcher.diagnostics;
        if (!launcher.handoffActive(request)) {
            diagnostics.event(request, "handoff_rejected reason=request_expired");
            finish();
            return;
        }
        diagnostics.event(request, "handoff_activity resumed activityDisplay="
                + (getDisplay() == null ? -1 : getDisplay().getDisplayId()) + " target=" + target);
        ComponentName component = ComponentName.unflattenFromString(flattened == null ? "" : flattened);
        Display selected = Displays.selected(getApplicationContext(), new Prefs(this));
        boolean ownerActive = ownerWidget <= 0 || CoverApp.launcherWidgets(this)
                .launchOwnerActive(ownerWidget, ownerGeneration, ownerCardGeneration);
        String reason = !ownerActive ? "widget_removed" : component == null ? "invalid_component"
                : target <= 0 || selected == null || selected.getDisplayId() != target ? "display_changed"
                : getDisplay() == null || getDisplay().getDisplayId() != target ? "handoff_wrong_display" : "ready";
        if (!"ready".equals(reason)) {
            diagnostics.event(request, "handoff_rejected reason=" + reason);
            Toast.makeText(this, reason.equals("widget_removed") ? "这张应用卡片已失效" : AppLauncher.failureMessage(reason.equals("handoff_wrong_display") ? "display_changed" : reason),
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        try {
            // The package may be disabled, replaced, or have its launcher alias
            // toggled after the card preflight but before this foreground handoff.
            // Re-resolve the exact launcher component immediately before dispatch.
            if (!AppLauncher.validLaunchComponent(this, component)) {
                diagnostics.event(request, "handoff_component_no_longer_launchable");
                Toast.makeText(this, "应用入口已失效，请刷新应用列表", Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            Intent app = AppLauncher.applicationIntent(component);
            startActivity(app, ActivityOptions.makeBasic().setLaunchDisplayId(target).toBundle());
            // A native card's usage history is updated only after this foreground
            // Activity's explicit target launch call has been accepted by Android.
            if (ownerWidget > 0) new Prefs(this).recordHubLaunch("app:" + component.flattenToString());
            else {
                CoverService service = CoverService.instance;
                if (service != null) service.launcherAccepted();
            }
            diagnostics.event(request, "handoff_start_activity returned visibility=unconfirmed");
        } catch (RuntimeException error) {
            diagnostics.event(request, "handoff_start_activity exception=" + error.getClass().getSimpleName());
            Toast.makeText(this, error instanceof SecurityException ? "系统未允许在外屏打开此应用"
                    : error instanceof android.content.ActivityNotFoundException ? "应用入口已失效，请刷新应用列表"
                    : "暂时无法打开此应用", Toast.LENGTH_LONG).show();
        }
        finish();
    }

    @Override public void finish() {
        main.removeCallbacksAndMessages(null);
        long request = getIntent() == null ? -1L : getIntent().getLongExtra(EXTRA_REQUEST, -1L);
        if (request >= 0L) CoverApp.launcher(this).finishHandoff(request);
        super.finish();
    }
}
