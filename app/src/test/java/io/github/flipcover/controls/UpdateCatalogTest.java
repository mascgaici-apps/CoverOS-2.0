package io.github.flipcover.controls;

import org.junit.Test;
import java.net.URI;
import static org.junit.Assert.*;

public final class UpdateCatalogTest {
    private static final String PACKAGE = "io.github.flipcover.controls";
    private static final AppConfig.Update CONFIG = new AppConfig.Update(
            URI.create("https://updates.example.test/appversion/v1/ZFlip5/catalog.json"),
            URI.create("https://api.github.com/repos/mascgaici-apps/ZFlip5-CoverOS/releases?per_page=20"),
            15000, 30000, 262144, 536870912L, 3, 24);

    private static String catalog(String path) {
        return "{\"schemaVersion\":1,\"packageName\":\"" + PACKAGE
                + "\",\"versionCode\":110,\"versionName\":\"0.18.51\",\"minSdk\":30"
                + ",\"changelog\":\"Stability improvements\",\"apkPath\":\"" + path
                + "\",\"apkSize\":1024,\"sha256\":\"" + "a".repeat(64) + "\"}";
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
        String wrong = catalog("releases/110/CoverOS.apk").replace(PACKAGE, "other.package");
        assertThrows("package mismatch", IllegalArgumentException.class,
                () -> UpdateCatalog.parse(wrong, CONFIG, PACKAGE));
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


    @Test public void validatesGitHubReleaseApiAndAssetOrigins() throws Exception {
        assertEquals("api.github.com", UpdateCatalog.githubReleasesApi(
                "https://api.github.com/repos/mascgaici-apps/ZFlip5-CoverOS/releases?per_page=20").getHost());
        for (String address : new String[] {
                "http://api.github.com/repos/mascgaici-apps/ZFlip5-CoverOS/releases?per_page=20",
                "https://api.github.com/repos/other/repo/releases?per_page=20",
                "https://api.github.com/repos/mascgaici-apps/ZFlip5-CoverOS/releases",
                "https://api.github.com.evil.test/repos/mascgaici-apps/ZFlip5-CoverOS/releases?per_page=20"
        }) assertThrows(address, IllegalArgumentException.class, () -> UpdateCatalog.githubReleasesApi(address));
        UpdateCatalog.validateGitHubAsset(URI.create("https://github.com/mascgaici-apps/ZFlip5-CoverOS/releases/download/v0.18.62/flipcover-0.18.62.apk"));
        UpdateCatalog.validateGitHubAsset(URI.create("https://release-assets.githubusercontent.com/asset/123?token=signed"));
        for (String address : new String[] {
                "https://evil.test/releases/flipcover.apk",
                "http://github.com/releases/flipcover.apk",
                "https://github.com@evil.test/releases/flipcover.apk",
                "https://release-assets.githubusercontent.com/asset/123#fragment"
        }) assertThrows(address, IllegalArgumentException.class, () -> UpdateCatalog.validateGitHubAsset(URI.create(address)));
    }

    @Test public void resolvesCatalogToMatchingGitHubReleaseAsset() throws Exception {
        String encoded = catalog("releases/110/CoverOS.apk");
        URI asset = URI.create("https://github.com/mascgaici-apps/ZFlip5-CoverOS/releases/download/v0.18.51/CoverOS.apk");
        UpdateCatalog parsed = UpdateCatalog.parse(encoded, CONFIG, PACKAGE,
                URI.create("https://github.com/mascgaici-apps/ZFlip5-CoverOS/releases/download/v0.18.51/catalog.json"), asset);
        assertEquals(asset, parsed.apkUri());
        URI wrong = URI.create("https://github.com/mascgaici-apps/ZFlip5-CoverOS/releases/download/v0.18.51/other.apk");
        assertThrows("asset name mismatch", IllegalArgumentException.class,
                () -> UpdateCatalog.parse(encoded, CONFIG, PACKAGE, URI.create("https://github.com/mascgaici-apps/ZFlip5-CoverOS/releases/download/v0.18.51/catalog.json"), wrong));
    }

    private static <T extends Throwable> void assertThrows(String message, Class<T> type, Throwing action) {
        try { action.run(); }
        catch (Throwable error) { assertTrue(message, type.isInstance(error)); return; }
        fail("Expected " + type.getSimpleName() + ": " + message);
    }
    private interface Throwing { void run() throws Exception; }
}
