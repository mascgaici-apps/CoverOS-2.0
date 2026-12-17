package io.github.flipcover.controls;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import java.util.List;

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
        Uri data = itemRoute(intent);
        return data == null ? intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) : pathInt(data, 0, -1);
    }
    static int resolvedDisplay(Intent intent) {
        Uri data = itemRoute(intent);
        return data == null ? intent.getIntExtra("display", -1) : pathInt(data, 1, -1);
    }
    static String resolvedOperation(Intent intent) {
        Uri data = itemRoute(intent);
        if (data != null && data.getPathSegments().size() > 2) return data.getPathSegments().get(2);
        String value = intent.getStringExtra("operation");
        return value == null || value.isBlank() ? null : value;
    }
    static String resolvedItem(Intent intent) {
        Uri data = itemRoute(intent);
        if (data != null && data.getPathSegments().size() > 3) return data.getPathSegments().get(3);
        String value = intent.getStringExtra("item");
        return value == null || value.isBlank() ? null : value;
    }
    private static Uri itemRoute(Intent intent) {
        Uri data = intent == null ? null : intent.getData();
        if (data == null || !"flipcover".equals(data.getScheme())
                || !"launcher-item".equals(data.getAuthority())
                || data.getQuery() != null || data.getFragment() != null) return null;
        List<String> path = data.getPathSegments();
        if (path.size() != 4) return null;
        int widgetId = pathInt(data, 0, -1);
        int displayId = pathInt(data, 1, -1);
        String operation = path.get(2), item = path.get(3);
        // Collection routes are only for app tiles and folders. Reject malformed
        // identities as a whole so old extras can be used as a safe fallback.
        if (widgetId <= 0 || displayId <= 0
                || !("launch".equals(operation) || "folder".equals(operation))
                || item == null || item.isBlank()) return null;
        return data;
    }
    private static int pathInt(Uri data, int index, int fallback) {
        try { return Integer.parseInt(data.getPathSegments().get(index)); }
        catch (RuntimeException ignored) { return fallback; }
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Intent entry = getIntent();
        target = resolvedDisplay(entry); widget = resolvedWidget(entry); item = resolvedItem(entry); operation = resolvedOperation(entry);
        diagnostics = CoverApp.launcher(this).diagnostics; request = diagnostics.begin("native_card");
        Uri incomingRoute = entry.getData();
        boolean validItemRoute = itemRoute(entry) != null;
        boolean widgetExtra = entry.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_ID);
        boolean displayExtra = entry.hasExtra("display");
        boolean operationExtra = entry.hasExtra("operation");
        boolean itemExtra = entry.hasExtra("item");
        String routeSource = validItemRoute ? "uri" : incomingRoute == null ? "extras" : "extras_fallback";
        String itemKind = item == null ? "none" : item.startsWith("app:") ? "app" : "other";
        event("create restored=" + (saved != null) + " route=" + routeSource
                + " uriPresent=" + (incomingRoute != null)
                + " uriSchemeOk=" + (incomingRoute != null && "flipcover".equals(incomingRoute.getScheme()))
                + " uriAuthorityOk=" + (incomingRoute != null && "launcher-item".equals(incomingRoute.getAuthority()))
                + " uriPathCount=" + (incomingRoute == null ? 0 : incomingRoute.getPathSegments().size())
                + " extras=" + widgetExtra + displayExtra + operationExtra + itemExtra
                + " widget=" + widget + " target=" + target + " operation=" + operation
                + " itemKind=" + itemKind + " itemLength=" + (item == null ? 0 : item.length()));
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
        if (!resumed || !hasWindowFocus() || requested || isFinishing() || isDestroyed()) return;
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
        launching = true; Prefs prefs = new Prefs(this);
        if (!ownerReady()) { reject("widget_removed"); return; }
        if ("side".equals(operation)) {
            if (!ActionCatalog.valid(item) || !prefs.actions("favorites").contains(item)) { diagnostics.event(request, "rejected reason=sidebar_changed"); toast("侧栏项目已改变，请重新选择"); finish(); return; }
        }
        if ("folder".equals(operation)) {
            android.view.Display selected = Displays.selected(getApplicationContext(), prefs);
            if (selected == null || selected.getState() != android.view.Display.STATE_ON) {
                reject("display_missing"); return;
            }
            if (selected.getDisplayId() != target) {
                diagnostics.event(request, "rejected folder reason=stale_target selected="
                        + selected.getDisplayId());
                reject("display_changed"); return;
            }
            diagnostics.event(request, "dispatch folder via=activity");
            CoverApp.launcherWidgets(this).action(widget, target, "folder", item);
            finish(); return;
        }
        CoverService service = CoverService.instance;
        if (application) {
            // A card click is a direct user-authorized app launch. Do not consult the
            // accessibility singleton here: a stale non-null service is just as unsafe
            // as a missing service for this path.
            diagnostics.event(request, "dispatch via=standalone transport=activity");
            android.view.Display selected = Displays.selected(getApplicationContext(), prefs);
            if (selected == null || selected.getDisplayId() != target
                    || selected.getState() != android.view.Display.STATE_ON) {
                diagnostics.event(request, "rejected reason=stale_target selected="
                        + (selected == null ? -1 : selected.getDisplayId())
                        + " selectedState=" + (selected == null ? android.view.Display.STATE_UNKNOWN : selected.getState()));
                reject(selected == null || selected.getState() != android.view.Display.STATE_ON
                        ? "display_not_on" : "display_changed");
                return;
            }
            // Keep the display identity encoded in the card's route. Never silently
            // retarget a stale card click to a newly selected display.
            requestAppLaunchConsent(prefs, () ->
                    CoverApp.launcher(this).launch(this, prefs, item, target, request, this::ownerReady, this::toast,
                            accepted -> { if (accepted) prefs.recordHubLaunch(item); finish(); }));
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
    private void requestAppLaunchConsent(Prefs prefs, Runnable approved) {
        android.content.ComponentName component = ActionCatalog.component(item);
        if (component == null) { toast("应用入口已失效，请刷新应用列表"); finish(); return; }
        String packageName = component.getPackageName();
        if (prefs.appDisplayLaunchAllowed(packageName)) { approved.run(); return; }
        String label = packageName;
        try {
            android.content.pm.ApplicationInfo info = getPackageManager().getApplicationInfo(packageName, 0);
            CharSequence appLabel = getPackageManager().getApplicationLabel(info);
            if (appLabel != null && !appLabel.toString().isBlank()) label = appLabel.toString();
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
        String appLabel = label;
        diagnostics.event(request, "consent_required package=" + packageName + " targetDisplay=" + target);
        new android.app.AlertDialog.Builder(this)
                .setTitle("外屏启动授权")
                .setMessage("Flip 外屏助手请求在外屏启动“" + appLabel + "”。\n\n允许后，助手会向 Android / 三星系统提交指定外屏启动请求。系统仍可能根据应用兼容性和显示屏策略拒绝启动。")
                .setPositiveButton("始终允许", (dialog, which) -> {
                    prefs.appDisplayLaunchAllowed(packageName, true);
                    diagnostics.event(request, "consent=always package=" + packageName);
                    approved.run();
                })
                .setNeutralButton("仅本次允许", (dialog, which) -> {
                    diagnostics.event(request, "consent=once package=" + packageName);
                    approved.run();
                })
                .setNegativeButton("拒绝", (dialog, which) -> {
                    diagnostics.event(request, "consent=denied package=" + packageName);
                    toast("已取消外屏启动");
                    finish();
                })
                .setOnCancelListener(dialog -> {
                    diagnostics.event(request, "consent=cancelled package=" + packageName);
                    finish();
                })
                .show();
    }
    @Override public void finish() { main.removeCallbacks(pendingLaunch); super.finish(); }
    @Override protected void onPause() { resumed = false; event("pause"); if (requested && application) finish(); super.onPause(); }
    @Override protected void onStop() { super.onStop(); event("stop"); if (launching) finish(); }
    @Override protected void onDestroy() { main.removeCallbacks(pendingLaunch); if (observing) unregisterReceiver(screenOff); event("destroy"); super.onDestroy(); }
    private void toast(String text) { if (!isFinishing()) Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
}
