package io.github.flipcover.controls;

import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.Display;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One explicit-app launch policy for the floating launcher and native card. */
final class AppLauncher {
    private boolean busy;
    private long handoffRequest = -1L;
    private final android.os.Handler handoffHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    final AppLaunchDiagnostics diagnostics = new AppLaunchDiagnostics();

    void finishHandoff(long request) {
        if (handoffRequest != request) return;
        handoffRequest = -1L;
        busy = false;
        diagnostics.event(request, "handoff_finished");
    }

    boolean handoffActive(long request) {
        return request >= 0L && handoffRequest == request;
    }

    void expireHandoff(long request) {
        if (handoffRequest != request) return;
        handoffRequest = -1L;
        busy = false;
        diagnostics.event(request, "handoff_timeout");
    }

    void beginHandoff(long request) {
        handoffRequest = request;
        busy = true;
        handoffHandler.postDelayed(() -> expireHandoff(request), 5000L);
    }
    record Check(int target, int selected, int state, boolean keyguard) {
        String launchReason() {
            if (target <= 0) return "invalid_target";
            if (selected < 0) return "display_missing";
            if (selected != target) return "display_changed";
            return "ready";
        }
        boolean launchable() { return launchReason().equals("ready"); }
        String reason() {
            if (!launchable()) return launchReason();
            if (state != Display.STATE_ON) return "display_not_on";
            return keyguard ? "keyguard_showing" : "ready";
        }
        boolean ready() { return reason().equals("ready"); }
        String details() { return "target=" + target + " selected=" + selected + " state=" + state + " keyguard=" + keyguard + " reason=" + reason(); }
    }
    static Intent applicationIntent(ComponentName component) { return Intent.makeMainActivity(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED); }
    static Check check(Context context, Prefs prefs, int target) {
        Display selected = Displays.selected(context, prefs);
        return new Check(target, selected == null ? -1 : selected.getDisplayId(), selected == null ? Display.STATE_UNKNOWN : selected.getState(), context.getSystemService(KeyguardManager.class).isKeyguardLocked());
    }
    static boolean ready(Context context, Prefs prefs, int target) { return check(context, prefs, target).ready(); }
    static boolean validLaunchComponent(Context context, ComponentName component) {
        try {
            // Resolve the exact launcher component through the same package-manager
            // path used to build the visible app catalog. Unlike a raw ActivityInfo
            // lookup, this honors runtime component-enabled overrides (notably aliases).
            Intent query = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component);
            for (android.content.pm.ResolveInfo resolved :
                    context.getPackageManager().queryIntentActivities(query, 0)) {
                android.content.pm.ActivityInfo info = resolved.activityInfo;
                if (info != null && component.equals(
                        new ComponentName(info.packageName, info.name)) && info.exported) {
                    return true;
                }
            }
        } catch (RuntimeException ignored) {
            // Package state can change between the catalog scan and this launch check.
        }
        return false;
    }
    static String failureMessage(String reason) {
        return switch (reason) {
            case "invalid_component" -> "应用入口已失效，请刷新应用列表";
            case "invalid_target", "display_missing" -> "未找到可用外屏";
            case "display_changed" -> "外屏设置已改变，请重新打开应用中心";
            case "display_not_on" -> "外屏已关闭";
            case "keyguard_showing" -> "系统锁屏状态暂未解除";
            default -> "启动入口已失效，请重新打开启动器";
        };
    }
    void launch(Context context, Prefs prefs, String id, int target, BooleanSupplier ownerReady, Consumer<String> message, Consumer<Boolean> completed) {
        long request = diagnostics.begin(context instanceof CoverService ? "floating" : "direct");
        launch(context, prefs, id, target, request, ownerReady, message, completed);
    }
    void launch(Context context, Prefs prefs, String id, int target, long request, BooleanSupplier ownerReady, Consumer<String> message, Consumer<Boolean> completed) {
        launch(context, prefs, id, target, request, ownerReady, message, completed, -1, -1L, -1L);
    }
    void launch(Context context, Prefs prefs, String id, int target, long request, BooleanSupplier ownerReady, Consumer<String> message, Consumer<Boolean> completed, int ownerWidget, long ownerGeneration, long ownerCardGeneration) {
        ComponentName component = id != null && id.startsWith("app:") ? ActionCatalog.component(id) : null;
        Check initial = check(context, prefs, target); boolean owner = ownerReady.getAsBoolean();
        String reason = component == null || !validLaunchComponent(context, component)
                ? "invalid_component" : !initial.launchable() ? initial.launchReason() : !owner ? "owner_inactive" : "ready";
        diagnostics.event(request, "preflight " + initial.details() + " deviceLocked=" + context.getSystemService(KeyguardManager.class).isDeviceLocked() + " owner=" + owner + " result=" + reason);
        if (!reason.equals("ready")) { if (!reason.equals("owner_inactive")) message.accept(failureMessage(reason)); completed.accept(false); return; }
        if (busy) { diagnostics.event(request, "rejected busy"); message.accept("正在打开应用，请稍候"); completed.accept(false); return; }
        Intent intent = applicationIntent(component);
        Runnable ordinary = () -> {
            Check current = check(context, prefs, target); boolean active = ownerReady.getAsBoolean();
            diagnostics.event(request, "start_check " + current.details() + " owner=" + active);
            // Ordinary explicit app starts use Android's lockscreen policy. Keyguard
            // visibility and display power are diagnostic observations, not extra vetoes.
            if (!current.launchable() || !active) { diagnostics.event(request, "cancelled reason=" + (!current.launchable() ? current.launchReason() : "owner_inactive")); completed.accept(false); return; }
            try {
                if (context instanceof android.app.Activity) {
                    context.startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(target).toBundle());
                    diagnostics.event(request, "start_activity returned visibility=unconfirmed");
                } else {
                    // Prefer a narrowly whitelisted Shizuku shell launch when its user service
                    // is already connected. This runs as Android's shell user and asks ActivityTaskManager
                    // directly for the selected cover display, avoiding the app-process BAL handoff.
                    ShizukuBridge bridge = CoverApp.bridge(context);
                    if (bridge.connected()) {
                        // Reserve the shared launcher while the shell request is in flight.
                        // Otherwise rapid taps can enqueue duplicate launches before the
                        // asynchronous Shizuku callback reports completion.
                        busy = true;
                        bridge.run("app_launch", target, 0, component.flattenToString(),
                                () -> ownerReady.getAsBoolean() && ready(context, prefs, target), result -> {
                                    busy = false;
                                    boolean stillActive = ownerReady.getAsBoolean() && ready(context, prefs, target);
                                    diagnostics.event(request, "shell_app_launch accepted=" + result.ok
                                            + " active=" + stillActive + " message=" + result.message);
                                    // A shell request may finish after its card was removed or
                                    // the selected cover display changed. Ignore stale completion.
                                    if (!stillActive) {
                                        completed.accept(false);
                                        return;
                                    }
                                    if (result.ok) completed.accept(true);
                                    else {
                                        message.accept(result.message == null || result.message.isBlank()
                                                ? "系统未确认在外屏启动目标应用" : result.message);
                                        completed.accept(false);
                                    }
                                });
                        // Shizuku dispatch completes asynchronously. Its callback owns
                        // the result; do not report success merely because the request
                        // was queued, and do not record a launch before shell responds.
                        return;
                    } else {
                        // Without Shizuku, use the foreground Activity trampoline and Android 14+ BAL opt-in.
                        Intent handoff = new Intent(context, AppLaunchActivity.class)
                                .putExtra(AppLaunchActivity.EXTRA_COMPONENT, component.flattenToString())
                                .putExtra(AppLaunchActivity.EXTRA_DISPLAY, target)
                                .putExtra(AppLaunchActivity.EXTRA_REQUEST, request)
                                .putExtra(AppLaunchActivity.EXTRA_OWNER_WIDGET, ownerWidget)
                                .putExtra(AppLaunchActivity.EXTRA_OWNER_GENERATION, ownerGeneration)
                                .putExtra(AppLaunchActivity.EXTRA_OWNER_CARD_GENERATION, ownerCardGeneration)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                        ActivityOptions creator = ActivityOptions.makeBasic().setLaunchDisplayId(target);
                        if (android.os.Build.VERSION.SDK_INT >= 34)
                            creator.setPendingIntentCreatorBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                        android.app.PendingIntent pending = android.app.PendingIntent.getActivity(
                                context, (int) (request & 0x7fffffff), handoff,
                                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE,
                                creator.toBundle());
                        // Serialize the foreground trampoline too. If Android suppresses
                        // the handoff entirely, the bounded timeout releases this lock.
                        beginHandoff(request);
                        ActivityOptions sender = ActivityOptions.makeBasic().setLaunchDisplayId(target);
                        if (android.os.Build.VERSION.SDK_INT >= 34)
                            sender.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                        pending.send(context, 0, null, null, null, null, sender.toBundle());
                        diagnostics.event(request, "handoff_pending_intent sent target=" + target + " visibility=unconfirmed");
                        // Sending the trampoline only queues a foreground handoff. Its
                        // Activity must confirm that the target start call was accepted
                        // before the native card records this app as recently used.
                        return;
                    }
                }
                completed.accept(true);
            }
            catch (android.app.PendingIntent.CanceledException error) {
                finishHandoff(request);
                diagnostics.event(request, "handoff_pending_intent canceled=" + error.getClass().getSimpleName());
                message.accept("外屏启动请求已失效，请重新点击应用");
                completed.accept(false);
            }
            catch (RuntimeException error) {
                finishHandoff(request);
                busy = false;
                diagnostics.event(request, "start_activity exception=" + error.getClass().getSimpleName());
                message.accept(error instanceof android.content.ActivityNotFoundException ? "应用已卸载或暂不可用" : error instanceof SecurityException ? "系统未允许在外屏打开此应用" : "暂时无法打开此应用"); completed.accept(false);
            }
        };
        Runnable start = () -> {
            String name = component.getPackageName();
            if (!prefs.hasAppPortraitRule(name)) { ordinary.run(); return; }
            boolean portrait = prefs.appPortrait(name);
            String portraitRatio = prefs.appPortraitRatio(name);
            ShizukuBridge bridge = CoverApp.bridge(context);
            if (!bridge.connected()) {
                if (!portrait) ordinary.run();
                else { message.accept("清晰竖屏需要连接 Shizuku"); completed.accept(false); }
                return;
            }
            Check current = check(context, prefs, target);
            if (!current.ready() || !ownerReady.getAsBoolean()) { if (ownerReady.getAsBoolean()) message.accept(failureMessage(current.reason())); completed.accept(false); return; }
            try {
                Display display = Displays.selected(context, prefs);
                String session = java.util.UUID.randomUUID().toString();
                org.json.JSONObject payload = SystemAppDisplay.request(name, display).put("component", component.flattenToString());
                if (portrait) payload.put("session", session).put("ratio", portraitRatio);
                String body = payload.toString(); busy = true;
                bridge.run(portrait ? "app_portrait_open" : "app_portrait_close", target, 0, body, () -> ownerReady.getAsBoolean() && ready(context, prefs, target), result -> {
                    busy = false;
                    // A successful remote start can pause the settings Activity before this callback.
                    // Revalidate the target and saved mode; losing the launching UI is expected then.
                    boolean active = ready(context, prefs, target) && prefs.appPortrait(name) == portrait && (!portrait || prefs.appPortraitRatio(name).equals(portraitRatio)) && (portrait && result.ok || ownerReady.getAsBoolean());
                    diagnostics.event(request, "portrait=" + portrait + " accepted=" + result.ok + " active=" + active + " visibility=unconfirmed");
                    if (!active) {
                        if (portrait && result.ok) bridge.run("app_portrait_close", target, 0, body, ignored -> { });
                        completed.accept(false); return;
                    }
                    if (!result.ok) { message.accept(result.message); completed.accept(false); return; }
                    if (portrait) completed.accept(true); else ordinary.run();
                });
            } catch (Exception error) { busy = false; message.accept("清晰竖屏启动失败，请重新打开设置检查"); completed.accept(false); }
        };
        int rotation = prefs.appRotation(component.getPackageName());
        if (rotation < 0) { start.run(); return; }
        CoverService service = CoverService.instance; if (service != null) service.stopAutomaticRotation();
        diagnostics.event(request, "rotation requested=" + rotation);
        busy = true; message.accept("正在应用 " + Prefs.rotationLabel(rotation));
        CoverApp.bridge(context).run(rotation == 4 ? "rotation_auto" : "rotation", target, rotation == 4 ? 0 : rotation, "", result -> {
            busy = false;
            diagnostics.event(request, "rotation completed ok=" + result.ok);
            if (!result.ok && ownerReady.getAsBoolean()) message.accept("方向未确认，将沿用当前方向打开：" + result.message);
            start.run();
        });
    }
}
