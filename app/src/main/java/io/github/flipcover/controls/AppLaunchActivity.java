package io.github.flipcover.controls;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;

/**
 * Foreground trampoline for app launches requested by a non-Activity context.
 * The caller creates a display-scoped PendingIntent from the user's click; this
 * Activity performs the final standard launcher start only on that same display.
 */
public final class AppLaunchActivity extends Activity {
    static final String EXTRA_COMPONENT = "component";
    static final String EXTRA_DISPLAY = "display";
    static final String EXTRA_REQUEST = "request";

    private boolean dispatched;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // This is a one-shot handoff. Do not replay a launch after process/activity restore.
        if (savedInstanceState != null) {
            record(-1L, "trampoline_rejected reason=restored");
            finish();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (dispatched || isFinishing() || isDestroyed()) return;
        dispatched = true;
        Intent source = getIntent();
        long request = source.getLongExtra(EXTRA_REQUEST, -1L);
        int target = source.getIntExtra(EXTRA_DISPLAY, -1);
        String flattened = source.getStringExtra(EXTRA_COMPONENT);
        ComponentName component = flattened == null ? null : ComponentName.unflattenFromString(flattened);
        android.view.Display activityDisplay = getDisplay();
        int actual = activityDisplay == null ? -1 : activityDisplay.getDisplayId();
        Prefs prefs = new Prefs(this);
        android.view.Display selected = Displays.selected(this, prefs);
        int selectedId = selected == null ? -1 : selected.getDisplayId();

        if (component == null) {
            record(request, "trampoline_rejected reason=invalid_component");
            finish();
            return;
        }
        if (target <= 0 || actual != target || selectedId != target) {
            record(request, "trampoline_rejected reason=display_changed target=" + target
                    + " activity=" + actual + " selected=" + selectedId);
            finish();
            return;
        }

        try {
            ActivityInfo info = getPackageManager().getActivityInfo(component, 0);
            if (!info.exported) {
                record(request, "trampoline_rejected reason=activity_not_exported");
                finish();
                return;
            }
            record(request, "trampoline_dispatch display=" + target
                    + " screenState=" + selected.getState()
                    + " keyguard=" + getSystemService(android.app.KeyguardManager.class).isKeyguardLocked());
            startActivity(AppLauncher.applicationIntent(component),
                    ActivityOptions.makeBasic().setLaunchDisplayId(target).toBundle());
            record(request, "trampoline_startActivity_returned visibility=unconfirmed");
        } catch (android.content.pm.PackageManager.NameNotFoundException
                 | android.content.ActivityNotFoundException error) {
            record(request, "trampoline_failed reason=activity_not_found");
        } catch (SecurityException error) {
            record(request, "trampoline_failed reason=system_policy");
        } catch (RuntimeException error) {
            record(request, "trampoline_failed reason=" + error.getClass().getSimpleName());
        } finally {
            finish();
        }
    }

    private void record(long request, String message) {
        CoverApp.launcher(this).diagnostics.event(request, message);
    }
}
