package io.github.flipcover.controls;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** User-click PendingIntent entry for standalone native-widget actions. */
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
        if (value != null && !value.isBlank()) return value;
        return data != null && "launcher-item".equals(data.getAuthority()) && data.getPathSegments().size() > 2
                ? data.getPathSegments().get(2) : null;
    }
    static String resolvedItem(Intent intent) {
        String value = intent.getStringExtra("item");
        Uri data = intent.getData();
        if (value != null && !value.isBlank()) return value;
        return data != null && "launcher-item".equals(data.getAuthority()) && data.getPathSegments().size() > 3
                ? data.getPathSegments().get(3) : null;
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
            requestAppLaunchConsent(prefs, () -> launchWidgetApplication(prefs));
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
    /**
     * Native widget app icons use the system-owned, user-click Activity route.
     * Keep this path deliberately independent from CoverService, AccessibilityService,
     * Shizuku and the floating launcher's asynchronous launch policy.
     */
    static void launchFromWidgetBridge(android.content.Context context, int widget, int display, String item, long request)
            throws android.app.PendingIntent.CanceledException {
        android.net.Uri data = new android.net.Uri.Builder().scheme("flipcover").authority("launcher-item")
                .appendPath(Integer.toString(widget)).appendPath(Integer.toString(display))
                .appendPath("launch").appendPath(item).build();
        Intent handoff = new Intent(context, LauncherWidgetActivity.class).setData(data)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
                .putExtra("display", display).putExtra("operation", "launch").putExtra("item", item)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        android.app.ActivityOptions creator = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(display);
        if (android.os.Build.VERSION.SDK_INT >= 34)
            creator.setPendingIntentCreatorBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        android.app.PendingIntent pending = android.app.PendingIntent.getActivity(context,
                (int) (request & 0x7fffffff), handoff,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE,
                creator.toBundle());
        android.app.ActivityOptions sender = android.app.ActivityOptions.makeBasic().setLaunchDisplayId(display);
        if (android.os.Build.VERSION.SDK_INT >= 34)
            sender.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        pending.send(context, 0, null, null, null, null, sender.toBundle());
    }

    static Intent widgetLaunchIntent(ComponentName component) {
        return AppLauncher.applicationIntent(component);
    }

    private void launchWidgetApplication(Prefs prefs) {
        ComponentName component = ActionCatalog.component(item);
        if (component == null) { toast("应用入口已失效，请刷新应用列表"); finish(); return; }
        if (!ownerReady()) { reject("widget_removed"); return; }
        android.view.Display selected = Displays.selected(getApplicationContext(), prefs);
        int current = selected == null ? -1 : selected.getDisplayId();
        if (target <= 0 || selected == null || current != target || selected.getState() != android.view.Display.STATE_ON) {
            diagnostics.event(request, "widget_launch_cancelled reason=display_changed target=" + target + " selected=" + current);
            toast("外屏当前不可用，请重新点击应用图标");
            finish();
            return;
        }
        try {
            android.content.pm.ActivityInfo info = getPackageManager().getActivityInfo(component, 0);
            if (!info.enabled || !info.exported) {
                diagnostics.event(request, "widget_launch_rejected reason=activity_unavailable");
                toast("应用入口不可用，请刷新应用列表");
                finish();
                return;
            }
            Intent intent = widgetLaunchIntent(component);
            diagnostics.event(request, "widget_launch dispatch=explicit_activity display=" + target
                    + " accessibility_independent=true shizuku_independent=true");
            startActivity(intent, android.app.ActivityOptions.makeBasic().setLaunchDisplayId(target).toBundle());
            diagnostics.event(request, "widget_launch startActivity_returned visibility=unconfirmed");
            prefs.recordHubLaunch(item);
        } catch (android.content.pm.PackageManager.NameNotFoundException | android.content.ActivityNotFoundException error) {
            diagnostics.event(request, "widget_launch_failed reason=activity_not_found");
            toast("应用已卸载或启动入口已失效");
        } catch (SecurityException error) {
            diagnostics.event(request, "widget_launch_failed reason=system_policy");
            toast("系统未允许在外屏启动此应用");
        } catch (RuntimeException error) {
            diagnostics.event(request, "widget_launch_failed reason=" + error.getClass().getSimpleName());
            toast("暂时无法在外屏启动此应用");
        } finally {
            finish();
        }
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
