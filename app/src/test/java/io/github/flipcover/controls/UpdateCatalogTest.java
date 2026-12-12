package io.github.flipcover.controls;

import org.json.JSONObject;
import org.junit.Test;
import java.net.URI;
import static org.junit.Assert.*;

public final class UpdateCatalogTest {
    private static final String PACKAGE = "io.github.flipcover.controls";
    private static final AppConfig.Update CONFIG = new AppConfig.Update(
            URI.create("https://updates.example.test/appversion/v1/ZFlip5/catalog.json"),
            15000, 30000, 262144, 536870912L, 3, 24);

    private static String catalog(String path) throws Exception {
        return new JSONObject()
                .put("schemaVersion", 1)
                .put("packageName", PACKAGE)
                .put("versionCode", 110)
                .put("versionName", "0.18.51")
                .put("minSdk", 30)
                .put("changelog", "Stability improvements")
                .put("apkPath", path)
                .put("apkSize", 1024)
                .put("sha256", "a".repeat(64))
                .toString();
    }

    @Test public void resolvesOnlyRelativeFilesInsideConfiguredProject() throws Exception {
        UpdateCatalog parsed = UpdateCatalog.parse(catalog("releases/110/CoverOS.apk"), CONFIG, PACKAGE);
        assertEquals(URI.create("https://updates.example.test/appversion/v1/ZFlip5/releases/110/CoverOS.apk"), parsed.apkUri());
        assertEquals(110, parsed.versionCode());
        assertEquals("0.18.51", parsed.versionName());
    }

    @Test public void rejectsTraversalAbsoluteAndEncodedPaths() {
        for (String path : new String[] {
                "../escape.apk", "releases/../../escape.apk", "/escape.apk",
                "//evil.example/escape.apk", "https://evil.example/escape.apk",
                "releases/%2e%2e/escape.apk", "releases/%252e%252e/escape.apk",
                "releases/..%2fescape.apk", "release%5cescape.apk",
                "release.apk?token=secret", "release.apk#fragment", "release.txt"
        }) {
            assertThrows(path, IllegalArgumentException.class,
                    () -> UpdateCatalog.parse(catalog(path), CONFIG, PACKAGE));
        }
    }

    @Test public void rejectsPackageMismatchAndMalformedCatalogAddress() throws Exception {
        JSONObject wrong = new JSONObject(catalog("releases/110/CoverOS.apk")).put("packageName", "other.package");
        assertThrows("package mismatch", IllegalArgumentException.class,
                () -> UpdateCatalog.parse(wrong.toString(), CONFIG, PACKAGE));
        for (String address : new String[] {
                "ftp://updates.example.test/catalog.json",
                "https://user:pass@updates.example.test/catalog.json",
                "https://updates.example.test/catalog.json?token=x",
                "https://updates.example.test/catalog.json#fragment",
                "https://updates.example.test/not-catalog.json"
        }) {
            assertThrows(address, IllegalArgumentException.class, () -> UpdateCatalog.catalogUri(address));
        }
    }

    @Test public void redirectCannotChangeOriginOrProjectDirectory() throws Exception {
        URI base = CONFIG.catalogUri();
        for (String candidate : new String[] {
                "https://evil.example/appversion/v1/ZFlip5/releases/110/app.apk",
                "https://updates.example.test/appversion/v1/Other/releases/110/app.apk",
                "https://updates.example.test/appversion/v1/ZFlip5evil/releases/110/app.apk",
                "http://updates.example.test/appversion/v1/ZFlip5/releases/110/app.apk",
                "https://updates.example.test/appversion/v1/ZFlip5/releases/110/app.apk?token=x"
        }) {
            assertThrows(candidate, IllegalArgumentException.class,
                    () -> UpdateCatalog.inProject(base, URI.create(candidate)));
        }
    }

    @Test public void allowsRedirectWithinSameProjectAndOrigin() throws Exception {
        URI candidate = URI.create("https://updates.example.test/appversion/v1/ZFlip5/releases/110/CoverOS.apk");
        UpdateCatalog.inProject(CONFIG.catalogUri(), candidate);
    }

    private static <T extends Throwable> void assertThrows(String message, Class<T> type, Throwing action) {
        try { action.run(); }
        catch (Throwable error) { assertTrue(message, type.isInstance(error)); return; }
        fail("Expected " + type.getSimpleName() + ": " + message);
    }
    private interface Throwing { void run() throws Exception; }
}
