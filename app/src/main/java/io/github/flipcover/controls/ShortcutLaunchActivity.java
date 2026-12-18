package io.github.flipcover.controls;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

/** Foreground click trampoline used only by the new shortcut-center card. */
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
        String id = getIntent().getStringExtra(EXTRA_APP_ID);
        Prefs prefs = new Prefs(this);
        android.view.Display display = Displays.selected(this, prefs);
        if (display == null || display.getDisplayId() <= 0) {
            Toast.makeText(this, "未找到可用外屏", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        CoverApp.launcher(this).launch(this, prefs, id, display.getDisplayId(),
                () -> !isFinishing(), message -> Toast.makeText(this, message, Toast.LENGTH_SHORT).show(),
                success -> finish());
    }
}
