package io.github.flipcover.controls;

import org.junit.Test;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;

public final class AppLauncherModelTest {
    private static AppCatalogCache.Entry app(String id, String name, long installed) {
        return new AppCatalogCache.Entry("app:" + id, name, id, name.toLowerCase(java.util.Locale.ROOT), installed);
    }
    private static List<String> ids(List<AppCatalogCache.Entry> entries) {
        return entries.stream().map(AppCatalogCache.Entry::id).toList();
    }
    private static List<AppCatalogCache.Entry> sort(List<AppCatalogCache.Entry> apps, String order, Map<String, AppLauncherModel.Usage> usage) {
        return AppLauncherModel.select(apps, List.of(), new org.json.JSONObject(), "", order, List.of(), new AppSearchIndex(), usage);
    }
    @Test public void installTimeSortSupportsNewestAndOldestWithoutChangingManualOrder() {
        List<AppCatalogCache.Entry> apps = List.of(app("alpha", "Alpha", 100), app("beta", "Beta", 300), app("charlie", "Charlie", 200));
        assertEquals(List.of("app:beta", "app:charlie", "app:alpha"), ids(sort(apps, "installed_newest", Map.of())));
        assertEquals(List.of("app:alpha", "app:charlie", "app:beta"), ids(sort(apps, "installed_oldest", Map.of())));
        assertEquals(List.of("app:alpha", "app:beta", "app:charlie"), ids(sort(apps, "manual", Map.of())));
    }
    @Test public void launchCountSortSupportsMostAndLeastUsed() {
        List<AppCatalogCache.Entry> apps = List.of(app("alpha", "Alpha", 100), app("beta", "Beta", 300), app("charlie", "Charlie", 200));
        Map<String, AppLauncherModel.Usage> usage = Map.of("app:alpha", new AppLauncherModel.Usage(3, 100), "app:beta", new AppLauncherModel.Usage(1, 300), "app:charlie", new AppLauncherModel.Usage(8, 200));
        assertEquals(List.of("app:charlie", "app:alpha", "app:beta"), ids(sort(apps, "used_most", usage)));
        assertEquals(List.of("app:beta", "app:alpha", "app:charlie"), ids(sort(apps, "used_least", usage)));
    }
    @Test public void lastLaunchedSortPutsNeverLaunchedAppsAtTheEnd() {
        List<AppCatalogCache.Entry> apps = List.of(app("alpha", "Alpha", 100), app("beta", "Beta", 300), app("charlie", "Charlie", 200));
        Map<String, AppLauncherModel.Usage> usage = Map.of("app:alpha", new AppLauncherModel.Usage(3, 100), "app:beta", new AppLauncherModel.Usage(1, 300));
        assertEquals(List.of("app:beta", "app:alpha", "app:charlie"), ids(sort(apps, "last_used", usage)));
    }
}
