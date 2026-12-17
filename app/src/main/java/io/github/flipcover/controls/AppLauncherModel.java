package io.github.flipcover.controls;

import android.content.ComponentName;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** Shared launcher rules; neither renderer owns a second app/folder configuration. */
final class AppLauncherModel {
    record Usage(long count, long lastUsed) { }
    static final String EDIT_HINT = "如需编辑，请到浮窗启动器内操作。";
    static String sortLabel(String order) { return switch (order) { case "manual" -> "手动 ▾"; case "reverse" -> "名称 ↓"; case "installed_newest" -> "安装时间 ↓"; case "installed_oldest" -> "安装时间 ↑"; case "used_most" -> "使用次数 ↓"; case "used_least" -> "使用次数 ↑"; case "last_used" -> "最近启动 ▾"; case "recent" -> "系统最近 ▾"; default -> "名称 ↑"; }; }
    static String catalogStatus(int count, boolean ready, boolean failed) { return count == 0 && !ready ? failed ? "应用目录暂不可用" : "正在读取应用…" : count == 0 ? "未找到应用" : "全部应用 · " + count; }
    static String recentStatus(int pins, int recent) { return "常用 " + pins + " · 最近任务 " + recent; }
    static boolean requiresRecentTasks(String order) { return order.equals("recent"); }
    static boolean requiresUsage(String order) { return order.equals("used_most") || order.equals("used_least") || order.equals("last_used"); }
    static long itemId(String id) { long hash = 0xcbf29ce484222325L; for (int i = 0; i < id.length(); i++) { hash ^= id.charAt(i); hash *= 0x100000001b3L; } return hash; }
    static List<AppCatalogCache.Entry> select(List<AppCatalogCache.Entry> catalog, List<String> pins, JSONObject aliases, String query, String order, List<RecentTasks.Task> tasks, AppSearchIndex index) { return select(catalog, pins, aliases, query, order, tasks, index, Map.of()); }
    static List<AppCatalogCache.Entry> select(List<AppCatalogCache.Entry> catalog, List<String> pins, JSONObject aliases, String query, String order, List<RecentTasks.Task> tasks, AppSearchIndex index, Map<String, Usage> usage) {
        // The normal hub view shows the complete catalog in its existing name order.
        // Its snapshot is already immutable, so avoid allocating and copying an identical list.
        // AppCatalogCache exposes an immutable process snapshot; preserve its identity on the default path.
        if (query.isEmpty() && pins.isEmpty() && (order.equals("manual") || order.equals("name"))) return catalog;
        List<AppCatalogCache.Entry> result = new ArrayList<>();
        for (AppCatalogCache.Entry app : catalog) if ((!query.isEmpty() || !pins.contains(app.id())) && index.matches(app, aliases == null ? "" : aliases.optString(app.id(), ""), query)) result.add(app);
        if (order.equals("reverse")) Collections.reverse(result);
        else if (order.equals("recent")) { Map<String, Integer> ranks = new HashMap<>(); for (RecentTasks.Task task : tasks) ranks.putIfAbsent(task.packageName(), ranks.size()); result.sort((a, b) -> Integer.compare(ranks.getOrDefault(a.packageName(), Integer.MAX_VALUE), ranks.getOrDefault(b.packageName(), Integer.MAX_VALUE))); }
        else if (order.equals("installed_newest") || order.equals("installed_oldest")) result.sort((a, b) -> { long at = a.firstInstallTime(), bt = b.firstInstallTime(); if (at <= 0 && bt > 0) return 1; if (bt <= 0 && at > 0) return -1; int compared = Long.compare(at, bt); if (order.equals("installed_newest")) compared = -compared; return compared; });
        else if (order.equals("used_most") || order.equals("used_least")) result.sort((a, b) -> { long ac = usageValue(usage, a.id(), true), bc = usageValue(usage, b.id(), true); int compared = Long.compare(ac, bc); return order.equals("used_most") ? -compared : compared; });
        else if (order.equals("last_used")) result.sort((a, b) -> Long.compare(usageValue(usage, b.id(), false), usageValue(usage, a.id(), false)));
        return List.copyOf(result);
    }
    private static long usageValue(Map<String, Usage> usage, String id, boolean count) { Usage item = usage.get(id); return item == null ? 0L : Math.max(0L, count ? item.count() : item.lastUsed()); }
    static AppWorkspaceLayout reconcile(AppWorkspaceLayout saved, List<AppCatalogCache.Entry> catalog, List<String> pins, boolean compact) {
        List<String> available = new ArrayList<>(); for (AppCatalogCache.Entry app : catalog) if (!pins.contains(app.id())) available.add(app.id());
        return saved.reconcile(available, compact);
    }
    static String label(String id, JSONObject aliases, AppCatalogCache cache) {
        String alias = aliases.optString(id, ""); if (!alias.isEmpty()) return alias;
        String cached = cache.label(id); if (cached != null) return cached;
        for (ActionCatalog.Action action : ActionCatalog.BUILT_INS) if (action.id().equals(id)) return action.label();
        ComponentName name = ActionCatalog.component(id); return name == null ? "应用" : name.getPackageName();
    }
    static Map<String, Integer> badges(boolean enabled, boolean ready, List<StatusBarNotification> notifications) {
        Map<String, Integer> result = new HashMap<>();
        if (enabled && ready) for (StatusBarNotification item : notifications) if (item.getUser().equals(android.os.Process.myUserHandle()) && !item.isOngoing() && (item.getNotification().flags & android.app.Notification.FLAG_GROUP_SUMMARY) == 0) result.merge(item.getPackageName(), 1, Integer::sum);
        return result;
    }
    static int badge(String id, Map<String, Integer> badges) { ComponentName name = ActionCatalog.component(id); return name == null ? 0 : badges.getOrDefault(name.getPackageName(), 0); }
}
