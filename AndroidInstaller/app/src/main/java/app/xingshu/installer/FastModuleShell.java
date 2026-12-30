package app.xingshu.installer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ultra-fast pure-POSIX shell path for toggling modular `.module` descriptor files under
 * ShizukuShell / LocalADB / Root transports without cold-booting a new ART `app_process` JVM
 * or scanning AssetBundles.
 *
 * <p>Only eligible for pure modular enable/disable (never for `original-artwork`, `remove`,
 * `all`, or `legacy`). All identifiers are strictly validated before building the shell command.
 */
final class FastModuleShell {
    static final String MARKER_BEGIN = "XINGSHU_FAST_MODULES_BEGIN";
    static final String MARKER_END = "XINGSHU_FAST_MODULES_END";

    private FastModuleShell() { }

    static boolean canUseFastShell(String moduleIdsCsv, boolean remove) {
        if (remove || moduleIdsCsv == null) return false;
        String trimmed = moduleIdsCsv.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty() || !trimmed.matches(InstallerEngine.MODULE_IDS_PATTERN)) return false;
        if ("all".equals(trimmed) || "*".equals(trimmed) || "legacy".equals(trimmed)) return false;
        int validCount = 0;
        for (String raw : trimmed.split(",")) {
            String clean = raw.trim();
            if (clean.isEmpty()) continue;
            if (!clean.matches("[a-z0-9-]{2,48}")) return false;
            if (InstallerEngine.NATIVE_ANTI_CENSOR_ID.equals(clean)) return false;
            validCount++;
        }
        return validCount > 0;
    }

    static List<String> parseSafeIds(String moduleIdsCsv) {
        Set<String> ids = new LinkedHashSet<>();
        if (moduleIdsCsv == null) return new ArrayList<>();
        for (String raw : moduleIdsCsv.trim().toLowerCase(Locale.ROOT).split(",")) {
            String clean = raw.trim();
            if (clean.matches("[a-z0-9-]{2,48}") && !InstallerEngine.NATIVE_ANTI_CENSOR_ID.equals(clean)) {
                ids.add(clean);
            }
        }
        return new ArrayList<>(ids);
    }

    static String buildToggleCommand(String packageName, String moduleIdsCsv, boolean enable) throws IOException {
        String pkg = GamePackageCatalog.requireValidPackageName(packageName);
        List<String> ids = parseSafeIds(moduleIdsCsv);
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("未指定有效的官方功能模块");
        }
        String filesRoot = GamePackageCatalog.filesRoot(pkg).getPath().replace('\\', '/');
        StringBuilder idList = new StringBuilder();
        Set<String> legacyClean = new LinkedHashSet<>();
        for (String id : ids) {
            if (idList.length() > 0) idList.append(' ');
            idList.append(id);
            legacyClean.addAll(InstallerEngine.legacyAliasesForCanonical(id));
        }
        if (enable && ids.size() >= 10) {
            legacyClean.addAll(InstallerEngine.RETIRED_OFFICIAL_MODULE_IDS);
        }

        StringBuilder sb = new StringBuilder(512);
        sb.append("F='").append(filesRoot).append("'; ");
        sb.append("P=\"$F/xingshu/plugins\"; D=\"$F/.xingshu-mods/disabled-modules\"; ");
        if (enable) {
            sb.append("mkdir -p \"$P\" && chmod 755 \"$F/xingshu\" \"$P\" 2>/dev/null || true; ");
            sb.append("for id in ").append(idList).append("; do ");
            sb.append("T=\"$P/xingshu.launcher.$id.module\"; ");
            sb.append("if printf 'xingshu-module-v1:%s\\n' \"$id\" > \"$T.tmp\" 2>/dev/null && mv -f \"$T.tmp\" \"$T\" 2>/dev/null; then :; ");
            sb.append("else rm -f \"$T.tmp\" 2>/dev/null; printf 'xingshu-module-v1:%s\\n' \"$id\" > \"$T\" || exit 11; fi; ");
            sb.append("chmod 666 \"$T\" 2>/dev/null || true; ");
            sb.append("rm -f \"$D/xingshu.launcher.$id.module\" 2>/dev/null || true; ");
            sb.append("done; ");
        } else {
            sb.append("mkdir -p \"$D\" || exit 12; ");
            sb.append("for id in ").append(idList).append("; do ");
            sb.append("T=\"$D/xingshu.launcher.$id.module\"; ");
            sb.append("if printf 'xingshu-module-v1:%s\\n' \"$id\" > \"$T.tmp\" 2>/dev/null && mv -f \"$T.tmp\" \"$T\" 2>/dev/null; then :; ");
            sb.append("else rm -f \"$T.tmp\" 2>/dev/null; printf 'xingshu-module-v1:%s\\n' \"$id\" > \"$T\" || exit 13; fi; ");
            sb.append("rm -f \"$P/xingshu.launcher.$id.module\" 2>/dev/null || true; ");
            sb.append("done; ");
        }
        if (!legacyClean.isEmpty()) {
            StringBuilder leg = new StringBuilder();
            for (String l : legacyClean) {
                if (l.matches("[a-z0-9-]{2,48}")) {
                    if (leg.length() > 0) leg.append(' ');
                    leg.append(l);
                }
            }
            if (leg.length() > 0) {
                sb.append("for lid in ").append(leg).append("; do ");
                sb.append("rm -f \"$P/xingshu.launcher.$lid.module\" \"$D/xingshu.launcher.$lid.module\" 2>/dev/null || true; ");
                sb.append("done; ");
            }
        }
        sb.append("echo '").append(MARKER_BEGIN).append("'; ");
        sb.append("for f in \"$P\"/xingshu.launcher.*.module; do [ -f \"$f\" ] && echo \"E:${f##*/}\"; done; ");
        sb.append("for f in \"$D\"/xingshu.launcher.*.module; do [ -f \"$f\" ] && echo \"D:${f##*/}\"; done; ");
        sb.append("echo '").append(MARKER_END).append("'");
        return sb.toString();
    }

    /**
     * Parses shell listing back into the standard `setOfficialModules` JSON response.
     * Returns null if markers are missing so the caller can seamlessly fall back to `app_process`.
     */
    static String parseShellOutputToJson(String output) {
        if (output == null) return null;
        boolean inBlock = false;
        boolean sawEnd = false;
        Map<String, String> statusMap = new LinkedHashMap<>();
        List<String> enabledIds = new ArrayList<>();
        List<String> disabledIds = new ArrayList<>();
        int activeCount = 0;

        for (String rawLine : output.split("[\\r\\n]+")) {
            String line = rawLine.trim();
            if (MARKER_BEGIN.equals(line)) {
                inBlock = true;
                continue;
            }
            if (MARKER_END.equals(line)) {
                sawEnd = inBlock;
                break;
            }
            if (!inBlock || line.length() < 3) continue;
            char kind = line.charAt(0);
            if ((kind != 'E' && kind != 'D') || line.charAt(1) != ':') continue;
            String fileName = line.substring(2).trim();
            if (!fileName.startsWith("xingshu.launcher.") || !fileName.endsWith(".module")) continue;
            String id = fileName
                .substring("xingshu.launcher.".length(), fileName.length() - ".module".length())
                .trim()
                .toLowerCase(Locale.ROOT);
            if (!id.matches("[a-z0-9-]{2,48}")) continue;
            if (kind == 'E') {
                statusMap.put(id, "enabled");
                if (!enabledIds.contains(id)) enabledIds.add(id);
                activeCount++;
            } else if (!statusMap.containsKey(id)) {
                statusMap.put(id, "disabled");
                if (!disabledIds.contains(id)) disabledIds.add(id);
            }
        }
        if (!sawEnd) return null;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", Boolean.TRUE);
        out.put("fastPath", Boolean.TRUE);
        out.put("nativeAntiCensorUnchanged", Boolean.TRUE);
        out.put("activeModuleCount", activeCount);
        out.put("officialModules", statusMap);
        out.put("enabledIds", enabledIds);
        out.put("disabledIds", disabledIds);
        return MiniJson.stringify(out);
    }
}
