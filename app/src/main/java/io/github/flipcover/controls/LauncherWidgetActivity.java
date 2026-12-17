package io.github.flipcover.controls;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** User-click PendingIntent entry, with the same launch policy as the overlay. */
public final class LauncherWidgetActivity extends Activity {
    private boolean requested;
    private int target, widget;
    private String item;
    private String operation;
    private boolean resumed, observing, launching, application;
    private long request;
    private AppLaunchDiagnostics diagnostics;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable pendingLaunch = this::launch;
    private final android.content.BroadcastReceiver screenOff = new android.content.BroadcastReceiver() { public void onReceive(android.content.Context context, android.content.Intent intent) { event("screen_off"); finish(); } };
    static int resolvedWidget(Intent intent) {
        int value = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
        Uri data = intent.getData();
        if (value >= 0 || data == null || !"launcher-item".equals(data.getAuthority())) return value;
        return pathInt(data, 0, -1);
    }
    static int resolvedDisplay(Intent intent) {
        int value = intent.getIntExtra("display", -1);
        Uri data = intent.getData();
        if (value >= 0 || data == null || !"launcher-item".equals(data.getAuthority())) return value;
        return pathInt(data, 1, -1);
    }
    static String resolvedOperation(Intent intent) {
        String value = intent.getStringExtra("operation");
        Uri data = intent.getData();
        return value != null && !value.isBlank() ? value
                : data != null && "launcher-item".equals(data.getAuthority()) && data.getPathSegments().size() > 2
                ? data.getPathSegments().get(2) : null;
    }
    static String resolvedItem(Intent intent) {
        String value = intent.getStringExtra("item");
        Uri data = intent.getData();
        return value != null && !value.isBlank() ? value
                : data != null && "launcher-item".equals(data.getAuthority()) && data.getPathSegments().size() > 3
                ? data.getPathSegments().get(3) : null;
    }
    private static int pathInt(Uri data, int index, int fallback) {
        try { return Integer.parseInt(data.getPathSegments().get(index)); }
        catch (RuntimeException ignored) { return fallback; }
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent entry = getIntent();
        target = resolvedDisplay(entry); widget = resolvedWidget(entry);
        item = resolvedItem(entry); operation = resolvedOperation(entry);
        diagnostics = CoverApp.launcher(this).diagnostics; request = diagnostics.begin("native_card");
        event("create restored=" + (saved != null) + " operation=" + operation + " itemPresent=" + (item != null)
                + " dataRoute=" + ("launcher-item".equals(entry.getData() == null ? "" : entry.getData().getAuthority())));
        application = "launch".equals(operation) || item != null && item.startsWith("app:") && "side".equals(operation);
        if (saved != null) { reject("restored_entry"); return; }
        if (!CoverApp.launcherWidgets(this).owns(widget)) { reject("widget_removed"); return; }
        registerReceiver(screenOff, new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF)); observing = true;
        // Wait until the system has resumed and focused this user-click Activity.
        // Starting the target app from this visible Activity preserves Android's
        // background-activity-launch authorization without AccessibilityService.
    }
    @Override protected void onResume() { super.onResume(); resumed = true; event("resume"); requestLaunch(); }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused); event("focus=" + focused);
        requestLaunch();
    }
    private void requestLaunch() {
        // The Samsung cover host may not grant window focus during its card transition.
        // onResume is the reliable user-authorized Activity launch boundary.
        if (!resumed || requested || isFinishing() || isDestroyed()) return;
        requested = true; main.post(pendingLaunch);
    }
    private boolean ownerReady() {
        return !isFinishing() && !isDestroyed() && CoverApp.launcherWidgets(this).owns(widget);
    }
    private void event(String stage) {
        if (diagnostics == null) return;
        diagnostics.event(request, stage + " activityDisplay=" + (getDisplay() == null ? -1 : getDisplay().getDisplayId()) + " target=" + target + " resumed=" + resumed + " finishing=" + isFinishing());
    }
    private void reject(String reason) {
        diagnostics.event(request, "rejected reason=" + reason);
        toast(reason.equals("widget_removed") ? "这张应用卡片已失效" : AppLauncher.failureMessage(reason)); finish();
    }
    private void launch() {
        if (isFinishing() || isDestroyed()) return;
        // A transient OEM pause must not consume a click before the entry resumes.
        if (!resumed) { requested = false; event("defer_launch_until_resumed"); return; }
        if (launching) return;
        launching = true; Prefs prefs = new Prefs(this);
        if (!ownerReady()) { reject("widget_removed"); return; }
        if ("side".equals(operation)) {
            if (!ActionCatalog.valid(item) || !prefs.actions("favorites").contains(item)) { diagnostics.event(request, "rejected reason=sidebar_changed"); toast("侧栏项目已改变，请重新选择"); finish(); return; }
        }
        if ("folder".equals(operation)) {
            android.view.Display selected = Displays.selected(getApplicationContext(), prefs);
            if (selected == null || selected.getState() != android.view.Display.STATE_ON) { reject("display_missing"); return; }
            diagnostics.event(request, "dispatch folder via=activity");
            CoverApp.launcherWidgets(this).action(widget, selected.getDisplayId(), "folder", item);
            finish(); return;
        }
        CoverService service = CoverService.instance;
        if (application) {
            // A card click is a direct user-authorized app launch. Do not consult the
            // accessibility singleton here: a stale non-null service is just as unsafe
            // as a missing service for this path.
            diagnostics.event(request, "dispatch via=standalone transport=activity");
            android.view.Display selected = Displays.selected(getApplicationContext(), prefs); target = selected == null ? -1 : selected.getDisplayId();
            CoverApp.launcher(this).launch(this, prefs, item, target, request, this::ownerReady, this::toast, accepted -> { if (accepted) prefs.recordHubLaunch(item); finish(); });
            return;
        }
        AppLauncher.Check check = AppLauncher.check(this, prefs, target);
        diagnostics.event(request, "entry_check " + check.details() + " deviceLocked=" + getSystemService(android.app.KeyguardManager.class).isDeviceLocked());
        if (!check.ready()) { reject(check.reason()); return; }
        if ("side".equals(operation) && !item.startsWith("app:")) { diagnostics.event(request, "sidebar delegated"); CoverApp.launcherWidgets(this).action(widget, target, "side", item); finish(); return; }
        if ("task".equals(operation)) {
            try {
                RecentTasks.Task task = AppRecentTasks.task(new org.json.JSONObject(item), target);
                diagnostics.event(request, "task requested");
                AppRecentTasks.open(this, prefs, task, this::ownerReady, result -> {
                    diagnostics.event(request, "task completed ok=" + result.ok);
                    if (ownerReady() && AppLauncher.ready(this, prefs, target)) {
                        String state = ""; if (result.ok) try { state = new org.json.JSONObject(result.output).optString("state"); } catch (Exception ignored) { }
                        if (state.equals("opened")) { if (CoverService.instance != null) CoverService.instance.launcherAccepted(); }
                        else toast(state.equals("gone") ? "原窗口已结束，请刷新最近应用" : result.ok ? "未确认原窗口已恢复，请刷新后重试" : result.message);
                    }
                    finish();
                });
            } catch (Exception error) { diagnostics.event(request, "task exception=" + error.getClass().getSimpleName()); toast("任务数据已改变，请刷新最近应用"); finish(); }
            return;
        }
        diagnostics.event(request, "dispatch via=standalone");
        CoverApp.launcher(this).launch(this, prefs, item, target, request, this::ownerReady, this::toast,
                accepted -> { if (accepted && CoverService.instance != null) CoverService.instance.launcherAccepted(); finish(); });
    }
    @Override public void finish() { main.removeCallbacks(pendingLaunch); super.finish(); }
    @Override protected void onPause() {
        // Do not finish a queued app-click entry here. A brief OEM host transition
        // can pause this Activity before its posted launch runnable executes.
        resumed = false; event("pause"); super.onPause();
    }
    @Override protected void onStop() { super.onStop(); event("stop"); if (launching) finish(); }
    @Override protected void onDestroy() { main.removeCallbacks(pendingLaunch); if (observing) unregisterReceiver(screenOff); event("destroy"); super.onDestroy(); }
    private void toast(String text) { if (!isFinishing()) Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
}
