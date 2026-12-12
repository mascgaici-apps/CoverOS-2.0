package io.github.flipcover.controls;

import org.json.JSONObject;
import java.net.URI;

/** The server's schema-1 APK catalog; paths stay inside the configured project. */
record UpdateCatalog(String packageName, long versionCode, String versionName, int minSdk, String changelog, URI apkUri, long apkSize, String sha256) {
    static UpdateCatalog parse(String encoded, AppConfig.Update config, String expectedPackage) throws Exception { return parse(encoded, config, expectedPackage, config.catalogUri(), null); }
    static UpdateCatalog parse(String encoded, AppConfig.Update config, String expectedPackage, URI catalogAddress, URI assetAddress) throws Exception {
        if (config == null || config.catalogUri() == null || expectedPackage == null || expectedPackage.isBlank()) throw new IllegalArgumentException("更新配置无效");
        JSONObject source = new JSONObject(encoded);
        AppConfig.integer(source, "schemaVersion", 1, 1);
        String name = AppConfig.text(source, "packageName");
        if (!name.equals(expectedPackage)) throw new IllegalArgumentException("更新包名与本应用不一致");
        long version = AppConfig.integer(source, "versionCode", 1, Integer.MAX_VALUE);
        String label = AppConfig.text(source, "versionName");
        if (label.isBlank() || label.length() > 128) throw new IllegalArgumentException("更新版本名称无效");
        int minimum = (int) AppConfig.integer(source, "minSdk", 1, 10000);
        String hash = AppConfig.text(source, "sha256");
        if (!hash.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("更新文件校验值无效");
        URI relative = new URI(AppConfig.text(source, "apkPath"));
        String rawPath = relative.getRawPath();
        if (relative.isAbsolute() || relative.getRawAuthority() != null || relative.getRawQuery() != null || relative.getRawFragment() != null || rawPath == null || rawPath.startsWith("/") || !rawPath.endsWith(".apk")) throw new IllegalArgumentException("APK 路径必须是项目内的相对路径");
        safePath(relative);
        URI download;
        if (assetAddress != null) {
            validateGitHubAsset(assetAddress);
            if (!relative.getPath().substring(relative.getPath().lastIndexOf('/') + 1).equals(assetAddress.getPath().substring(assetAddress.getPath().lastIndexOf('/') + 1))) throw new IllegalArgumentException("APK 资产名称与更新目录不一致");
            download = assetAddress;
        } else {
            download = catalogAddress.resolve(relative);
            inProject(catalogAddress, download);
        }
        return new UpdateCatalog(name, version, label, minimum, AppConfig.text(source, "changelog"), download, AppConfig.integer(source, "apkSize", 1, config.maxApkBytes()), hash);
    }
    static URI githubReleasesApi(String address) throws Exception {
        URI uri = new URI(address);
        if (!"https".equals(uri.getScheme()) || !"api.github.com".equalsIgnoreCase(uri.getHost()) || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getUserInfo() != null || !uri.getPath().matches("/repos/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+/releases") || !"per_page=20".equals(uri.getQuery()) || uri.getFragment() != null) throw new IllegalArgumentException("GitHub Releases 更新地址无效");
        return uri;
    }
    static void validateGitHubAsset(URI uri) {
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
        if (!"https".equals(uri.getScheme()) || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getUserInfo() != null || uri.getFragment() != null || !(host.equals("github.com") || host.equals("release-assets.githubusercontent.com")) || (uri.getQuery() != null && !host.equals("release-assets.githubusercontent.com"))) throw new IllegalArgumentException("GitHub 更新资产地址无效");
    }
    static URI catalogUri(String address) throws Exception {
        if (address == null || address.isBlank()) throw new IllegalArgumentException("更新目录地址无效");
        URI uri = new URI(address);
        if (!( "https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || uri.getHost() == null || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getRawPath() == null || !uri.getRawPath().endsWith("/catalog.json")) throw new IllegalArgumentException("更新目录地址无效");
        safePath(uri);
        return uri;
    }
    static void inProject(URI catalog, URI candidate) throws Exception {
        if (catalog == null || candidate == null || catalog.getScheme() == null || catalog.getHost() == null ||
                !catalog.getScheme().equals(candidate.getScheme()) ||
                !catalog.getHost().equalsIgnoreCase(candidate.getHost() == null ? "" : candidate.getHost()) ||
                catalog.getPort() != candidate.getPort() || candidate.getUserInfo() != null ||
                candidate.getRawQuery() != null || candidate.getRawFragment() != null) {
            throw new IllegalArgumentException("更新地址超出配置的服务器");
        }
        safePath(candidate);
        String projectPath = catalog.resolve(".").getRawPath();
        String candidatePath = candidate.getRawPath();
        if (projectPath == null || candidatePath == null || !candidatePath.startsWith(projectPath)) throw new IllegalArgumentException("更新地址超出项目目录");
    }
    private static void safePath(URI uri) {
        String path = uri.getRawPath();
        if (path == null || path.contains("\\") || path.contains("%") || path.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("更新路径无效");
        for (String segment : path.split("/")) if (segment.equals(".") || segment.equals("..")) throw new IllegalArgumentException("更新路径不能越界");
    }
}