package app.xingshu.installer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;

/**
 * Fetches and resolves Android PE compatible mods (both .xspkg optimization modules and modimg packs)
 * from the official XingShu Workshop API.
 */
final class AndroidWorkshopClient {
    static final String ORIGIN = "https://" + PayloadDownloadManager.OFFICIAL_HOST;
    private static final int MAX_API_BYTES = 4 * 1024 * 1024;
    private static final int MAX_CANDIDATES = 48;

    static final class WorkshopVersionOption {
        final String versionId;
        final String version;
        final String title;
        final String fileName;
        final long sizeBytes;
        final String sha256;
        final String downloadUrl;
        final String platformLabel;
        final String installKind;
        final String notes;

        WorkshopVersionOption(
                String versionId,
                String version,
                String title,
                String fileName,
                long sizeBytes,
                String sha256,
                String downloadUrl,
                String platformLabel,
                String installKind,
                String notes) {
            this.versionId = versionId == null ? "" : versionId;
            this.version = version == null ? "" : version;
            this.title = title == null ? "" : title;
            this.fileName = fileName == null ? "" : fileName;
            this.sizeBytes = sizeBytes;
            this.sha256 = sha256 == null ? "" : sha256.toLowerCase(Locale.ROOT);
            this.downloadUrl = downloadUrl == null ? "" : downloadUrl;
            this.platformLabel = platformLabel == null || platformLabel.isEmpty() ? "手机端 (PE)" : platformLabel;
            this.installKind = installKind == null ? "" : installKind;
            this.notes = notes == null ? "" : notes;
        }

        boolean isBundleMod() {
            return "bundle_mod".equalsIgnoreCase(installKind);
        }

        boolean isXspkgModule() {
            return "xspkg".equalsIgnoreCase(installKind);
        }

        boolean isPluginMod() {
            if ("plugin_mod".equalsIgnoreCase(installKind)) return true;
            if (!"external_archive".equalsIgnoreCase(installKind)) return false;
            return title.contains("星枢插件") || platformLabel.contains("星枢插件")
                || fileName.toLowerCase(Locale.ROOT).contains("plugin")
                || notes.contains(".dll");
        }

        String displayChipLabel() {
            if (!title.isEmpty()) return title;
            if (isBundleMod()) return "PE 全量版";
            if (isXspkgModule()) return "官方模块 (.xspkg)";
            if (isPluginMod()) return "星枢外部插件 (.dll)";
            return "PE 轻量立绘版";
        }
    }

    static final class WorkshopMod {
        final String id;
        final String slug;
        final String name;
        final String author;
        final String category;
        final String categoryLabel;
        final String description;
        final String versionId;
        final String version;
        final String versionTitle;
        final String fileName;
        final long sizeBytes;
        final String sha256;
        final String downloadUrl;
        final String platformLabel;
        final String installKind;
        final String targetInfo;
        final String notes;
        final long downloads;
        final String previewUrl;
        final boolean androidInstallable;
        final List<PlatformAccountClient.ReactionEntry> reactions;
        final int reactionTotal;
        final List<WorkshopVersionOption> androidVersions;

        WorkshopMod(
                String id,
                String slug,
                String name,
                String author,
                String category,
                String categoryLabel,
                String description,
                String versionId,
                String version,
                String versionTitle,
                String fileName,
                long sizeBytes,
                String sha256,
                String downloadUrl,
                String platformLabel,
                String installKind,
                String targetInfo,
                String notes,
                long downloads) {
            this(id, slug, name, author, category, categoryLabel, description,
                    versionId, version, versionTitle, fileName, sizeBytes, sha256,
                    downloadUrl, platformLabel, installKind, targetInfo, notes, downloads, "", true,
                    Collections.emptyList(), 0);
        }

        WorkshopMod(
                String id,
                String slug,
                String name,
                String author,
                String category,
                String categoryLabel,
                String description,
                String versionId,
                String version,
                String versionTitle,
                String fileName,
                long sizeBytes,
                String sha256,
                String downloadUrl,
                String platformLabel,
                String installKind,
                String targetInfo,
                String notes,
                long downloads,
                String previewUrl) {
            this(id, slug, name, author, category, categoryLabel, description,
                    versionId, version, versionTitle, fileName, sizeBytes, sha256,
                    downloadUrl, platformLabel, installKind, targetInfo, notes, downloads, previewUrl, true,
                    Collections.emptyList(), 0);
        }

        WorkshopMod(
                String id,
                String slug,
                String name,
                String author,
                String category,
                String categoryLabel,
                String description,
                String versionId,
                String version,
                String versionTitle,
                String fileName,
                long sizeBytes,
                String sha256,
                String downloadUrl,
                String platformLabel,
                String installKind,
                String targetInfo,
                String notes,
                long downloads,
                String previewUrl,
                boolean androidInstallable) {
            this(id, slug, name, author, category, categoryLabel, description,
                    versionId, version, versionTitle, fileName, sizeBytes, sha256,
                    downloadUrl, platformLabel, installKind, targetInfo, notes, downloads, previewUrl,
                    androidInstallable, Collections.emptyList(), 0);
        }

        WorkshopMod(
                String id,
                String slug,
                String name,
                String author,
                String category,
                String categoryLabel,
                String description,
                String versionId,
                String version,
                String versionTitle,
                String fileName,
                long sizeBytes,
                String sha256,
                String downloadUrl,
                String platformLabel,
                String installKind,
                String targetInfo,
                String notes,
                long downloads,
                String previewUrl,
                boolean androidInstallable,
                List<PlatformAccountClient.ReactionEntry> reactions,
                int reactionTotal) {
            this(id, slug, name, author, category, categoryLabel, description,
                    versionId, version, versionTitle, fileName, sizeBytes, sha256,
                    downloadUrl, platformLabel, installKind, targetInfo, notes, downloads, previewUrl,
                    androidInstallable, reactions, reactionTotal, null);
        }

        WorkshopMod(
                String id,
                String slug,
                String name,
                String author,
                String category,
                String categoryLabel,
                String description,
                String versionId,
                String version,
                String versionTitle,
                String fileName,
                long sizeBytes,
                String sha256,
                String downloadUrl,
                String platformLabel,
                String installKind,
                String targetInfo,
                String notes,
                long downloads,
                String previewUrl,
                boolean androidInstallable,
                List<PlatformAccountClient.ReactionEntry> reactions,
                int reactionTotal,
                List<WorkshopVersionOption> androidVersions) {
            this.id = id == null ? "" : id;
            this.slug = slug == null ? "" : slug;
            this.name = name == null ? "" : name;
            this.author = author == null ? "" : author;
            this.category = category == null ? "" : category;
            this.categoryLabel = categoryLabel == null ? "" : categoryLabel;
            this.description = description == null ? "" : description;
            this.versionId = versionId == null ? "" : versionId;
            this.version = version == null ? "" : version;
            this.versionTitle = versionTitle == null ? "" : versionTitle;
            this.fileName = fileName == null ? "" : fileName;
            this.sizeBytes = sizeBytes;
            this.sha256 = sha256 == null ? "" : sha256.toLowerCase(Locale.ROOT);
            this.downloadUrl = downloadUrl == null ? "" : downloadUrl;
            this.platformLabel = platformLabel == null ? (androidInstallable ? "手机端 (PE)" : "仅 PC 端") : platformLabel;
            this.installKind = installKind == null ? "" : installKind;
            this.targetInfo = targetInfo == null ? "" : targetInfo;
            this.notes = notes == null ? "" : notes;
            this.downloads = downloads;
            this.previewUrl = previewUrl == null ? "" : previewUrl;
            this.androidInstallable = androidInstallable;
            this.reactions = reactions == null ? Collections.emptyList() : reactions;
            this.reactionTotal = Math.max(0, reactionTotal);
            if (androidVersions != null && !androidVersions.isEmpty()) {
                this.androidVersions = Collections.unmodifiableList(new ArrayList<>(androidVersions));
            } else if (androidInstallable && !this.downloadUrl.isEmpty()) {
                this.androidVersions = Collections.singletonList(new WorkshopVersionOption(
                        this.versionId, this.version, this.versionTitle, this.fileName,
                        this.sizeBytes, this.sha256, this.downloadUrl, this.platformLabel,
                        this.installKind, this.notes));
            } else {
                this.androidVersions = Collections.emptyList();
            }
        }

        WorkshopMod withReactions(List<PlatformAccountClient.ReactionEntry> nextReactions, int nextTotal) {
            return new WorkshopMod(
                    id, slug, name, author, category, categoryLabel, description,
                    versionId, version, versionTitle, fileName, sizeBytes, sha256,
                    downloadUrl, platformLabel, installKind, targetInfo, notes,
                    downloads, previewUrl, androidInstallable, nextReactions, nextTotal, androidVersions);
        }

        WorkshopMod withDownloads(long nextDownloads) {
            return new WorkshopMod(
                    id, slug, name, author, category, categoryLabel, description,
                    versionId, version, versionTitle, fileName, sizeBytes, sha256,
                    downloadUrl, platformLabel, installKind, targetInfo, notes,
                    Math.max(0L, nextDownloads), previewUrl, androidInstallable, reactions, reactionTotal, androidVersions);
        }

        WorkshopMod withSelectedVersion(WorkshopVersionOption opt) {
            if (opt == null) return this;
            return new WorkshopMod(
                    id, slug, name, author, category, categoryLabel, description,
                    opt.versionId, opt.version, opt.title, opt.fileName, opt.sizeBytes, opt.sha256,
                    opt.downloadUrl, opt.platformLabel, opt.installKind, targetInfo,
                    opt.notes.isEmpty() ? notes : opt.notes,
                    downloads, previewUrl, true, reactions, reactionTotal, androidVersions);
        }

        boolean isXspkgModule() {
            return "xspkg".equalsIgnoreCase(installKind);
        }

        boolean isBundleMod() {
            return "bundle_mod".equalsIgnoreCase(installKind);
        }

        boolean isPluginMod() {
            if ("plugin_mod".equalsIgnoreCase(installKind)) return true;
            if (!"external_archive".equalsIgnoreCase(installKind)) return false;
            String tLower = targetInfo.toLowerCase(Locale.ROOT);
            return tLower.contains("xingshu/plugins/")
                || tLower.contains(".dll")
                || versionTitle.contains("星枢插件")
                || platformLabel.contains("星枢插件")
                || notes.contains(".dll");
        }

        String webDetailUrl() {
            String key = slug.isEmpty() ? id : slug;
            return ORIGIN + "/xingshu-hub/extensions/mods/" + key;
        }
    }

    private AndroidWorkshopClient() { }

    static List<WorkshopMod> fetchAndroidMods() throws Exception {
        String bust = "?t=" + System.currentTimeMillis();
        String listJson = httpGetJson(ORIGIN + "/api/workshop/mods" + bust);
        List<String> multiVersionIds = new ArrayList<>();
        List<WorkshopMod> resolved = new ArrayList<>(parseAllLiveModsFromList(listJson, multiVersionIds));
        int detailLimit = Math.min(multiVersionIds.size(), MAX_CANDIDATES);
        for (int i = 0; i < detailLimit; i++) {
            String modId = multiVersionIds.get(i);
            if (!isSafeModId(modId)) continue;
            try {
                String encoded = URLEncoder.encode(modId, "UTF-8").replace("+", "%20");
                String detailJson = httpGetJson(ORIGIN + "/api/workshop/mods/" + encoded + bust);
                WorkshopMod parsed = parseAndroidVersionFromDetail(detailJson);
                if (parsed != null) {
                    resolved.add(parsed);
                }
            } catch (Exception ignored) {
                // Skip transient item error without breaking the rest of the catalog.
            }
        }
        return sortLiveWorkshopMods(resolved);
    }

    static boolean isSafeModId(String modId) {
        return modId != null
            && !modId.contains("..")
            && !modId.startsWith("-")
            && modId.matches("[A-Za-z0-9._-]{1,120}");
    }

    /**
     * Parses a `xingshu://mod/<slug-or-id>` or `xingshu://open/mod/<slug-or-id>` deep link URI.
     * Returns the validated mod slug/id, or null if the URI is not a mod deep link or is invalid.
     */
    static String parseModDeepLinkRef(String rawUri) {
        if (rawUri == null) return null;
        String trimmed = rawUri.trim();
        if (trimmed.isEmpty() || trimmed.length() > 512) return null;
        int schemeIdx = trimmed.indexOf("://");
        if (schemeIdx <= 0 || !"xingshu".equalsIgnoreCase(trimmed.substring(0, schemeIdx))) {
            return null;
        }
        String rest = trimmed.substring(schemeIdx + 3);
        int hashIdx = rest.indexOf('#');
        if (hashIdx >= 0) rest = rest.substring(0, hashIdx);
        int qIdx = rest.indexOf('?');
        if (qIdx >= 0) rest = rest.substring(0, qIdx);

        String[] rawParts = rest.split("/");
        List<String> parts = new ArrayList<>();
        for (String p : rawParts) {
            if (!p.isEmpty()) parts.add(p);
        }
        if (parts.isEmpty()) return null;
        String host = parts.get(0).toLowerCase(Locale.ROOT);
        String candidate = null;
        if ("mod".equals(host) && parts.size() >= 2) {
            candidate = parts.get(1);
        } else if ("open".equals(host) && parts.size() >= 3 && "mod".equalsIgnoreCase(parts.get(1))) {
            candidate = parts.get(2);
        }
        if (candidate == null) return null;
        try {
            candidate = java.net.URLDecoder.decode(candidate, "UTF-8").trim();
        } catch (Exception ignored) {
            return null;
        }
        return isSafeModId(candidate) ? candidate : null;
    }

    /**
     * Fetches a single workshop mod detail by id or slug for `xingshu://mod/<ref>` deep linking.
     * Falls back to a non-Android browse entry when the mod is PC-only so the detail sheet can
     * clearly explain compatibility to the user instead of silently failing.
     */
    static WorkshopMod fetchModDetailByRef(String modRef) throws Exception {
        if (!isSafeModId(modRef)) {
            throw new IllegalArgumentException("无效的模组标识");
        }
        String bust = "?t=" + System.currentTimeMillis();
        String encoded = URLEncoder.encode(modRef, "UTF-8").replace("+", "%20");
        String detailJson = httpGetJson(ORIGIN + "/api/workshop/mods/" + encoded + bust);
        WorkshopMod androidMod = parseAndroidVersionFromDetail(detailJson);
        if (androidMod != null) {
            return androidMod;
        }
        Map<String, Object> root = MiniJson.parseObject(detailJson);
        Map<String, Object> item = MiniJson.objectField(root, "item");
        if (item == null) item = root;
        String id = MiniJson.stringField(item, "id");
        if (!isSafeModId(id)) return null;
        String kind = MiniJson.stringField(item, "installKind");
        String dlUrl = resolveOfficialWorkshopUrl(MiniJson.stringField(item, "downloadUrl"));
        String sha = MiniJson.stringField(item, "sha256");
        long size = MiniJson.longField(item, "sizeBytes", 0L);
        return buildDirectModFromItem(item, id, kind, dlUrl, sha, size, false);
    }

    static List<String> extractAndroidCandidateIds(String listJson) throws IOException {
        Map<String, Object> root = MiniJson.parseObject(listJson);
        Object rawItems = root.get("items");
        if (!(rawItems instanceof List<?>)) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>();
        for (Object obj : (List<?>) rawItems) {
            if (!(obj instanceof Map<?, ?>)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> item = (Map<String, Object>) obj;
            String id = MiniJson.stringField(item, "id");
            if (!isSafeModId(id)) continue;
            if (isAndroidCandidateMap(item)) {
                ids.add(id);
            }
        }
        return ids;
    }

    /**
     * Parses single-version ANDROID_CN mods (.xspkg modules or single-package PE mods) directly
     * from /api/workshop/mods without redundant per-item detail round-trips, collecting any
     * multi-version items (like NunNan PE/PC split archives) into multiVersionIdsOut.
     */
    @SuppressWarnings("unchecked")
    static List<WorkshopMod> parseAndroidModsFromListFast(String listJson, List<String> multiVersionIdsOut) throws IOException {
        Map<String, Object> root = MiniJson.parseObject(listJson);
        Object rawItems = root.get("items");
        if (!(rawItems instanceof List<?>)) {
            return Collections.emptyList();
        }
        List<WorkshopMod> direct = new ArrayList<>();
        for (Object obj : (List<?>) rawItems) {
            if (!(obj instanceof Map<?, ?>)) continue;
            Map<String, Object> item = (Map<String, Object>) obj;
            String id = MiniJson.stringField(item, "id");
            if (!isSafeModId(id) || !isAndroidCandidateMap(item)) continue;

            long versionCount = MiniJson.longField(item, "versionCount", 1L);
            String kind = MiniJson.stringField(item, "installKind");
            String dlUrl = resolveOfficialWorkshopUrl(MiniJson.stringField(item, "downloadUrl"));
            String sha = MiniJson.stringField(item, "sha256");
            long size = MiniJson.longField(item, "sizeBytes", 0L);

            boolean fastEligible = versionCount <= 1L
                && dlUrl != null
                && PayloadDownloadManager.isValidSha256(sha)
                && size > 0L
                && ("xspkg".equalsIgnoreCase(kind) || containsString(item.get("platforms"), "ANDROID_CN"));

            if (fastEligible) {
                direct.add(buildDirectModFromItem(item, id, kind, dlUrl, sha, size, true));
            } else if (multiVersionIdsOut != null) {
                multiVersionIdsOut.add(id);
            }
        }
        return direct;
    }

    /**
     * Parses ALL live Workshop entries (both PE-installable mods and PC-only community browse mods)
     * so mobile users immediately see every newly published Workshop project.
     */
    @SuppressWarnings("unchecked")
    static List<WorkshopMod> parseAllLiveModsFromList(String listJson, List<String> multiVersionIdsOut) throws IOException {
        Map<String, Object> root = MiniJson.parseObject(listJson);
        Object rawItems = root.get("items");
        if (!(rawItems instanceof List<?>)) {
            return Collections.emptyList();
        }
        List<WorkshopMod> mods = new ArrayList<>();
        for (Object obj : (List<?>) rawItems) {
            if (!(obj instanceof Map<?, ?>)) continue;
            Map<String, Object> item = (Map<String, Object>) obj;
            String id = MiniJson.stringField(item, "id");
            if (!isSafeModId(id)) continue;

            String kind = MiniJson.stringField(item, "installKind");
            String dlUrl = resolveOfficialWorkshopUrl(MiniJson.stringField(item, "downloadUrl"));
            String sha = MiniJson.stringField(item, "sha256");
            long size = MiniJson.longField(item, "sizeBytes", 0L);

            if (isAndroidCandidateMap(item)) {
                long versionCount = MiniJson.longField(item, "versionCount", 1L);
                boolean fastEligible = versionCount <= 1L
                    && dlUrl != null
                    && PayloadDownloadManager.isValidSha256(sha)
                    && size > 0L
                    && ("xspkg".equalsIgnoreCase(kind) || containsString(item.get("platforms"), "ANDROID_CN"));
                if (fastEligible) {
                    mods.add(buildDirectModFromItem(item, id, kind, dlUrl, sha, size, true));
                } else if (multiVersionIdsOut != null) {
                    multiVersionIdsOut.add(id);
                }
            } else {
                mods.add(buildDirectModFromItem(item, id, kind, dlUrl == null ? "" : dlUrl, sha, size, false));
            }
        }
        return mods;
    }

    static List<WorkshopMod> sortLiveWorkshopMods(List<WorkshopMod> input) {
        List<WorkshopMod> indexed = new ArrayList<>(input);
        indexed.sort((a, b) -> {
            int rankA = sortBucketRank(a);
            int rankB = sortBucketRank(b);
            if (rankA != rankB) {
                return Integer.compare(rankA, rankB);
            }
            if (rankA < 2) {
                int dlCmp = Long.compare(b.downloads, a.downloads);
                if (dlCmp != 0) return dlCmp;
            }
            return a.name.compareToIgnoreCase(b.name);
        });
        return indexed;
    }

    private static int sortBucketRank(WorkshopMod mod) {
        if (mod.androidInstallable && !mod.isXspkgModule()) return 0;
        if (!mod.androidInstallable) return 1;
        return 2;
    }

    private static WorkshopMod buildDirectModFromItem(
            Map<String, Object> item,
            String id,
            String kind,
            String dlUrl,
            String sha,
            long size,
            boolean androidInstallable) {
        String label;
        if (!androidInstallable) {
            label = "仅 PC 端";
        } else if ("xspkg".equalsIgnoreCase(kind)) {
            label = "PC · 手机端";
        } else {
            label = "手机端 (PE)";
            Object rawLabels = item.get("platformLabels");
            if (rawLabels instanceof List<?> && !((List<?>) rawLabels).isEmpty()) {
                List<?> lbls = (List<?>) rawLabels;
                label = lbls.size() > 1 ? "PC · 手机端" : String.valueOf(lbls.get(0));
            }
        }
        String ver = MiniJson.stringField(item, "version").trim();
        if (ver.isEmpty()) ver = "1.0.0";
        return new WorkshopMod(
                id,
                MiniJson.stringField(item, "slug"),
                MiniJson.stringField(item, "name"),
                MiniJson.stringField(item, "author"),
                MiniJson.stringField(item, "category"),
                MiniJson.stringField(item, "categoryLabel"),
                MiniJson.stringField(item, "description"),
                "",
                ver,
                "",
                MiniJson.stringField(item, "packageFile"),
                size,
                sha,
                dlUrl,
                label,
                kind,
                MiniJson.stringField(item, "targetInfo"),
                "",
                MiniJson.longField(item, "downloads", 0L),
                extractPreviewUrl(item),
                androidInstallable,
                PlatformAccountClient.parseReactionList(item.get("reactions")),
                (int) MiniJson.longField(item, "reactionTotal", 0L));
    }

    static WorkshopMod parseAndroidVersionFromDetail(String detailJson) throws IOException {
        Map<String, Object> root = MiniJson.parseObject(detailJson);
        Map<String, Object> item = MiniJson.objectField(root, "item");
        if (item == null) {
            item = root;
        }
        String id = MiniJson.stringField(item, "id");
        if (!isSafeModId(id)) return null;

        String slug = MiniJson.stringField(item, "slug");
        String name = MiniJson.stringField(item, "name");
        String author = MiniJson.stringField(item, "author");
        String category = MiniJson.stringField(item, "category");
        String categoryLabel = MiniJson.stringField(item, "categoryLabel");
        String description = MiniJson.stringField(item, "description");
        String targetInfo = MiniJson.stringField(item, "targetInfo");
        String previewUrl = extractPreviewUrl(item);

        List<WorkshopVersionOption> androidOpts = collectAndroidVersionOptions(item.get("versions"));
        if (!androidOpts.isEmpty()) {
            WorkshopVersionOption chosen = androidOpts.get(0);
            long totalDownloads = MiniJson.longField(item, "downloads", 0L);
            long versionSum = sumVersionDownloads(item.get("versions"));
            long dlCount = Math.max(totalDownloads, versionSum);
            return new WorkshopMod(
                    id, slug, name, author, category, categoryLabel, description,
                    chosen.versionId, chosen.version, chosen.title, chosen.fileName,
                    chosen.sizeBytes, chosen.sha256, chosen.downloadUrl,
                    chosen.platformLabel, chosen.installKind, targetInfo, chosen.notes,
                    dlCount, previewUrl, true,
                    PlatformAccountClient.parseReactionList(item.get("reactions")),
                    (int) MiniJson.longField(item, "reactionTotal", 0L),
                    androidOpts);
        }

        if (containsString(item.get("platforms"), "ANDROID_CN")
                || "modimg".equalsIgnoreCase(MiniJson.stringField(item, "installKind"))) {
            String dlUrl = resolveOfficialWorkshopUrl(MiniJson.stringField(item, "downloadUrl"));
            String sha = MiniJson.stringField(item, "sha256");
            long size = MiniJson.longField(item, "sizeBytes", 0L);
            if (dlUrl == null || !PayloadDownloadManager.isValidSha256(sha) || size <= 0L) {
                return null;
            }
            String kind = MiniJson.stringField(item, "installKind");
            return buildDirectModFromItem(item, id, kind, dlUrl, sha, size, true);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static long sumVersionDownloads(Object rawVersions) {
        if (!(rawVersions instanceof List<?>)) return 0L;
        long sum = 0L;
        for (Object obj : (List<?>) rawVersions) {
            if (!(obj instanceof Map<?, ?>)) continue;
            Map<String, Object> ver = (Map<String, Object>) obj;
            long d = MiniJson.longField(ver, "downloads", 0L);
            if (d > 0L) sum += d;
        }
        return sum;
    }

    static String normalizeVersion(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        while (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1).trim();
        }
        return s.toLowerCase(Locale.ROOT);
    }

    private static boolean versionsEquivalent(String a, String b) {
        String na = normalizeVersion(a);
        String nb = normalizeVersion(b);
        if (na.equals(nb)) return true;
        if (na.isEmpty() || nb.isEmpty()) return false;
        String[] pa = na.split("\\.");
        String[] pb = nb.split("\\.");
        for (String p : pa) {
            if (!p.matches("\\d+")) return false;
        }
        for (String p : pb) {
            if (!p.matches("\\d+")) return false;
        }
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            long va = i < pa.length ? Long.parseLong(pa[i]) : 0L;
            long vb = i < pb.length ? Long.parseLong(pb[i]) : 0L;
            if (va != vb) return false;
        }
        return true;
    }

    static boolean hasModUpdate(
            String installedVersion,
            String installedSha256,
            String remoteVersion,
            String remoteSha256,
            boolean isXspkgModule) {
        if (isXspkgModule) {
            return false;
        }
        String instSha = installedSha256 == null ? "" : installedSha256.trim().toLowerCase(Locale.ROOT);
        String remSha = remoteSha256 == null ? "" : remoteSha256.trim().toLowerCase(Locale.ROOT);
        if (PayloadDownloadManager.isValidSha256(instSha) && PayloadDownloadManager.isValidSha256(remSha)) {
            return !instSha.equals(remSha);
        }
        String instVer = normalizeVersion(installedVersion);
        String remVer = normalizeVersion(remoteVersion);
        if (instVer.isEmpty() || remVer.isEmpty()) {
            return false;
        }
        return !versionsEquivalent(instVer, remVer);
    }

    static boolean hasModUpdateForMod(
            String installedVersion,
            String installedSha256,
            WorkshopMod mod,
            boolean installedIsXspkg) {
        if (mod == null || !mod.androidInstallable || installedIsXspkg || mod.isXspkgModule()) {
            return false;
        }
        String instSha = installedSha256 == null ? "" : installedSha256.trim().toLowerCase(Locale.ROOT);
        if (PayloadDownloadManager.isValidSha256(instSha) && !mod.androidVersions.isEmpty()) {
            for (WorkshopVersionOption opt : mod.androidVersions) {
                if (instSha.equals(opt.sha256)) {
                    return false;
                }
            }
            return true;
        }
        return hasModUpdate(installedVersion, installedSha256, mod.version, mod.sha256, false);
    }

    @SuppressWarnings("unchecked")
    private static List<WorkshopVersionOption> collectAndroidVersionOptions(Object rawVersions) {
        if (!(rawVersions instanceof List<?>)) return Collections.emptyList();
        List<WorkshopVersionOption> fullBundleOpts = new ArrayList<>();
        List<WorkshopVersionOption> androidOtherOpts = new ArrayList<>();
        List<WorkshopVersionOption> fallbackPeOpts = new ArrayList<>();
        for (Object obj : (List<?>) rawVersions) {
            if (!(obj instanceof Map<?, ?>)) continue;
            Map<String, Object> ver = (Map<String, Object>) obj;
            boolean hasAndroid = containsString(ver.get("platforms"), "ANDROID_CN");
            String installKind = MiniJson.stringField(ver, "installKind");
            String platLabel = MiniJson.stringField(ver, "platformLabel");
            String title = MiniJson.stringField(ver, "title");
            boolean labelPe = containsPeHint(platLabel) || containsPeHint(title);
            boolean isPeCandidate = hasAndroid
                || "modimg".equalsIgnoreCase(installKind)
                || "xspkg".equalsIgnoreCase(installKind)
                || (labelPe && "bundle_mod".equalsIgnoreCase(installKind))
                || labelPe;
            if (!isPeCandidate) continue;

            String dlUrl = resolveOfficialWorkshopUrl(MiniJson.stringField(ver, "downloadUrl"));
            String sha = MiniJson.stringField(ver, "sha256");
            long size = MiniJson.longField(ver, "sizeBytes", 0L);
            if (dlUrl == null || !PayloadDownloadManager.isValidSha256(sha) || size <= 0L) {
                continue;
            }
            WorkshopVersionOption opt = new WorkshopVersionOption(
                    MiniJson.stringField(ver, "id"),
                    MiniJson.stringField(ver, "version"),
                    title,
                    MiniJson.stringField(ver, "fileName"),
                    size,
                    sha,
                    dlUrl,
                    platLabel.isEmpty() ? "手机端 (PE)" : platLabel,
                    installKind,
                    MiniJson.stringField(ver, "notes"));
            if (hasAndroid && opt.isBundleMod()) {
                fullBundleOpts.add(opt);
            } else if (hasAndroid) {
                androidOtherOpts.add(opt);
            } else {
                fallbackPeOpts.add(opt);
            }
        }
        List<WorkshopVersionOption> merged = new ArrayList<>(
                fullBundleOpts.size() + androidOtherOpts.size() + fallbackPeOpts.size());
        merged.addAll(fullBundleOpts);
        merged.addAll(androidOtherOpts);
        if (merged.isEmpty()) {
            merged.addAll(fallbackPeOpts);
        }
        return merged;
    }

    private static boolean isAndroidCandidateMap(Map<String, Object> item) {
        if (containsString(item.get("platforms"), "ANDROID_CN")) return true;
        if ("modimg".equalsIgnoreCase(MiniJson.stringField(item, "installKind"))) return true;
        Object labels = item.get("platformLabels");
        if (labels instanceof List<?>) {
            for (Object label : (List<?>) labels) {
                if (label != null && containsPeHint(String.valueOf(label))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsString(Object rawList, String expected) {
        if (!(rawList instanceof List<?>)) return false;
        for (Object item : (List<?>) rawList) {
            if (item != null && expected.equalsIgnoreCase(String.valueOf(item).trim())) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsPeHint(String text) {
        if (text == null || text.isEmpty()) return false;
        String upper = text.toUpperCase(Locale.ROOT);
        return upper.contains("ANDROID") || upper.contains("PE") || text.contains("手机");
    }

    private static String extractPreviewUrl(Map<String, Object> item) {
        String raw = MiniJson.stringField(item, "previewUrl");
        if (raw.isEmpty()) raw = MiniJson.stringField(item, "featuredImageUrl");
        return resolveOfficialPreviewUrl(raw);
    }

    static String resolveOfficialPreviewUrl(String pathOrUrl) {
        if (pathOrUrl == null) return "";
        String trimmed = pathOrUrl.trim();
        if (trimmed.isEmpty()) return "";
        if (trimmed.startsWith("/api/workshop/") || trimmed.startsWith("/uploads/")) {
            return ORIGIN + trimmed;
        }
        if (trimmed.startsWith(ORIGIN + "/")) {
            return trimmed;
        }
        return "";
    }

    static String resolveOfficialWorkshopUrl(String pathOrUrl) {
        if (pathOrUrl == null) return null;
        String trimmed = pathOrUrl.trim();
        if (trimmed.startsWith("/api/workshop/mods/")) {
            return ORIGIN + trimmed;
        }
        if (trimmed.startsWith(ORIGIN + "/api/workshop/mods/")) {
            return trimmed;
        }
        return null;
    }

    private static String httpGetJson(String urlStr) throws IOException {
        URL url = PayloadDownloadManager.validateOfficialUrl(urlStr);
        HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setUseCaches(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "XingShu-Android-Launcher/1");
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Cache-Control", "no-cache");
        conn.setRequestProperty("Pragma", "no-cache");
        try {
            int status = conn.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("星枢工坊返回 HTTP " + status);
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_API_BYTES) {
                        throw new IOException("星枢工坊响应超出大小限制");
                    }
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }

    static Map<String, Long> reportOfficialModulesInstalled(List<String> moduleIds, String authToken) {
        if (moduleIds == null || moduleIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("moduleIds", moduleIds);
            payload.put("client", "android");
            String respText = httpPostJson(ORIGIN + "/api/workshop/official/install-complete", MiniJson.stringify(payload), authToken);
            if (respText == null || respText.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<String, Object> root = MiniJson.parseObject(respText);
            Map<String, Object> rawCounts = MiniJson.objectField(root, "counts");
            if (rawCounts == null || rawCounts.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<String, Long> out = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : rawCounts.entrySet()) {
                if (entry.getValue() instanceof Number) {
                    out.put(entry.getKey(), ((Number) entry.getValue()).longValue());
                }
            }
            return out;
        } catch (Exception ignored) {
            return Collections.emptyMap();
        }
    }

    static Long reportDownloadComplete(String modId, String versionId, long bytesReceived, String authToken) {
        if (modId == null || modId.trim().isEmpty() || bytesReceived <= 0L) {
            return null;
        }
        try {
            String encoded = URLEncoder.encode(modId.trim(), "UTF-8");
            Map<String, Object> payload = new LinkedHashMap<>();
            if (versionId != null && !versionId.trim().isEmpty()) {
                payload.put("versionId", versionId.trim());
            }
            payload.put("bytesReceived", bytesReceived);
            String respText = httpPostJson(
                ORIGIN + "/api/workshop/mods/" + encoded + "/download-complete",
                MiniJson.stringify(payload),
                authToken
            );
            if (respText == null || respText.isEmpty()) {
                return null;
            }
            Map<String, Object> root = MiniJson.parseObject(respText);
            if (root.get("downloads") instanceof Number) {
                return ((Number) root.get("downloads")).longValue();
            }
            return null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String httpPostJson(String urlStr, String jsonBody, String authToken) throws IOException {
        URL url = PayloadDownloadManager.validateOfficialUrl(urlStr);
        HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setUseCaches(false);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(12000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("User-Agent", "XingShu-Android-Launcher/1");
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        if (authToken != null && !authToken.trim().isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + authToken.trim());
        }
        byte[] bodyBytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bodyBytes);
        }
        try {
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                return "";
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > 512 * 1024) {
                        return "";
                    }
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }
}
