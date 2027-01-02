package app.xingshu.installer;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/** Multi-channel privileged installer engine running under ADB (UID 2000) or Shizuku. */
final class InstallerEngine {
    private volatile CoreRuntimeSpec activeSpec = CoreRuntimeSpec.embedded();

    synchronized void setActiveSpec(CoreRuntimeSpec spec) {
        if (spec != null) {
            this.activeSpec = spec;
        }
    }

    synchronized String updateCoreSpec(String specJson) {
        try {
            CoreRuntimeSpec parsed = CoreRuntimeSpec.parseAndValidate(specJson, "ipc");
            this.activeSpec = parsed;
            Map<String, Object> ok = new LinkedHashMap<>();
            ok.put("ok", Boolean.TRUE);
            ok.put("runtimeVersion", parsed.runtimeVersion);
            ok.put("gameVersion", parsed.gameVersion);
            return MiniJson.stringify(ok);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String scanPackages() {
        try {
            final CoreRuntimeSpec spec = this.activeSpec;
            String pmOut = command("/system/bin/pm", "list", "packages", "-3");
            List<String> candidates = GamePackageCatalog.parseThirdPartyPackages(pmOut);
            String psOut = "";
            try { psOut = command("/system/bin/ps", "-A"); } catch (Exception ignored) { }
            String psArgsOut = commandBestEffort(131072, "/system/bin/ps", "-A", "-o", "PID,ARGS");
            int selfPid = currentProcessId();

            List<Map<String, Object>> items = new ArrayList<>();
            int limit = Math.min(candidates.size(), 32);
            for (int i = 0; i < limit; i++) {
                String pkg = candidates.get(i);
                String dump;
                try {
                    dump = command("/system/bin/dumpsys", "package", pkg);
                } catch (Exception ignored) {
                    continue;
                }
                String ver = GamePackageCatalog.extractVersionName(dump);
                if (ver.isEmpty()) continue;

                GamePackageCatalog.ChannelMeta meta = GamePackageCatalog.classifyPackage(pkg);
                File filesRoot = GamePackageCatalog.filesRoot(pkg);
                File catalog = new File(filesRoot, spec.catalogRelativePath);
                boolean hasCatalog = catalog.isFile();
                boolean isRunning = isPackageRunning(psOut, psArgsOut, "", pkg, selfPid);
                String installState = "version_mismatch";
                String resolvedRel = "";
                String installedRuntimeVersion = "";
                String installedSha256 = "";

                if (spec.gameVersion.equals(ver)) {
                    if (!hasCatalog) {
                        installState = "no_catalog";
                    } else {
                        try {
                            resolvedRel = AddressablesCatalog.resolveManagedRuntimeRelativePath(
                                filesRoot, catalog, spec.bundleRelativePath);
                            File target = new File(filesRoot, resolvedRel);
                            if (!target.isFile()) {
                                installState = "no_bundle";
                            } else {
                                String hash = hash(target);
                                List<File> companions = CacheConflict.findCompanions(filesRoot, target);
                                if (hash.equals(spec.patchSha256) && companions.isEmpty()) {
                                    installState = "installed";
                                    installedRuntimeVersion = spec.resolveInstalledVersion(hash);
                                    installedSha256 = hash;
                                } else if (hash.equals(spec.vanillaSha256) && companions.isEmpty()) {
                                    installState = "vanilla";
                                } else if (spec.isKnownHash(hash) && companions.isEmpty()) {
                                    installState = "upgrade";
                                    installedRuntimeVersion = spec.resolveInstalledVersion(hash);
                                    installedSha256 = hash;
                                } else if (companions.isEmpty() && isSpeedMicroBundle(pkg, resolvedRel, target, hash)) {
                                    installState = "speed_micro";
                                    installedSha256 = hash;
                                } else if (CacheConflict.replaceableTarget(target, catalog, spec.catalogSha256, resolvedRel, spec.bundleRelativePath)) {
                                    installState = "conflict";
                                } else {
                                    installState = "incompatible";
                                }
                            }
                        } catch (Exception ignored) {
                            installState = "bad_catalog";
                        }
                    }
                }

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("packageName", pkg);
                item.put("label", meta.label);
                item.put("platform", meta.platform);
                item.put("versionName", ver);
                item.put("hasCatalog", hasCatalog);
                item.put("running", isRunning);
                item.put("installState", installState);
                item.put("resolvedRel", resolvedRel);
                item.put("installedRuntimeVersion", installedRuntimeVersion);
                item.put("installedSha256", installedSha256);
                items.add(item);
            }
            return MiniJson.stringify(Collections.singletonMap("packages", items));
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String inspect(String packageName) {
        try {
            final CoreRuntimeSpec spec = this.activeSpec;
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            GamePackageCatalog.ChannelMeta meta = GamePackageCatalog.classifyPackage(pkg);
            File filesRoot = GamePackageCatalog.filesRoot(pkg);
            File catalog = new File(filesRoot, spec.catalogRelativePath);

            checkGame(pkg, meta, spec);
            if (!catalog.isFile()) {
                throw new IOException("未找到 " + meta.label + "（" + pkg + "）的 " + spec.catalogFileName() + "。\n请先打开该渠道游戏更新资源并进入大厅一次，再正常退出后检查。");
            }
            String resolvedRel = AddressablesCatalog.resolveManagedRuntimeRelativePath(filesRoot, catalog, spec.bundleRelativePath);
            File target = new File(filesRoot, resolvedRel);
            String hash = hash(target);
            probe(target);

            List<File> companions = CacheConflict.findCompanions(filesRoot, target);
            boolean speedMicroActive = !spec.isKnownHash(hash) && companions.isEmpty()
                && isSpeedMicroBundle(pkg, resolvedRel, target, hash);
            boolean targetConflict = !spec.isKnownHash(hash) && !speedMicroActive;
            String state;
            if (targetConflict || !companions.isEmpty()) {
                boolean replaceable = CacheConflict.replaceableTarget(
                    target, catalog, spec.catalogSha256, resolvedRel, spec.bundleRelativePath);
                if (!replaceable) {
                    String catHash = catalog.isFile() ? CacheConflict.hash(catalog) : "缺失";
                    state = "未知版本，禁止替换；资源清单或容器与本版不匹配（" + meta.label
                        + "，catalog SHA256=" + catHash + "，target SHA256=" + hash
                        + "，bundle=" + resolvedRel + "），请先用官方资源修复。";
                } else {
                    String pluginName = CacheConflict.identifyPlugin(target, companions);
                    StringBuilder detail = new StringBuilder();
                    detail.append("同位置覆盖冲突（").append(pluginName).append("），可备份整理并删除替换\n");
                    detail.append("冲突文件SHA256：").append(hash);
                    if (!companions.isEmpty()) {
                        detail.append("\n检测到 ").append(companions.size()).append(" 个关联冲突文件：");
                        String prefix = filesRoot.getPath() + "/";
                        for (int i = 0; i < Math.min(companions.size(), 5); i++) {
                            String p = companions.get(i).getPath();
                            detail.append("\n  - ").append(p.startsWith(prefix) ? p.substring(prefix.length()) : companions.get(i).getName());
                        }
                    }
                    detail.append("\n清理并替换后原插件将停止生效，其他目录的 MOD 不会移动。");
                    state = detail.toString();
                }
            } else if (speedMicroActive) {
                state = "独立极速引擎（免星枢框架纯加速；安装完整星枢或还原原版时会自动替换清理）";
            } else {
                state = hash.equals(spec.patchSha256) ? "本版星枢"
                    : hash.equals(spec.vanillaSha256) ? "官方原版"
                    : "可升级的旧版星枢";
            }
            return "游戏版本匹配，目录可读取并写入。\n目标渠道：" + meta.label + "（" + pkg + "）\n定位资源：" + resolvedRel
                + "\n当前缓存：" + state + "\n"
                + (running(pkg) ? "游戏仍在运行，请正常退出后安装。" : "游戏已退出，可以安装或还原。");
        } catch (Exception e) {
            return "检查未通过：" + friendly(e);
        }
    }

    synchronized String apply(String packageName, boolean restore, String conflictHash,
            InputStream candidate, InputStream vanilla) {
        try {
            final CoreRuntimeSpec spec = this.activeSpec;
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            File backups = GamePackageCatalog.backupRoot(pkg, spec.vanillaSha256);
            if (!backups.isDirectory() && !backups.mkdirs()) {
                throw new IOException("无法创建备份目录");
            }
            try (RandomAccessFile guard = new RandomAccessFile(new File(backups, "transaction.lock"), "rw");
                 FileLock lock = guard.getChannel().tryLock()) {
                if (lock == null) throw new IOException("另一个安装操作正在进行，请稍后重试");
                return applyLocked(pkg, backups, spec, restore, conflictHash, candidate, vanilla);
            }
        } catch (Exception e) {
            return "未完成：" + friendly(e);
        }
    }

    private String applyLocked(String pkg, File backups, CoreRuntimeSpec spec, boolean restore, String conflictHash,
            InputStream candidate, InputStream vanilla) {
        File staged = null, original = null, snapshot = null;
        try {
            GamePackageCatalog.ChannelMeta meta = GamePackageCatalog.classifyPackage(pkg);
            File filesRoot = GamePackageCatalog.filesRoot(pkg);
            File catalog = new File(filesRoot, spec.catalogRelativePath);

            checkGame(pkg, meta, spec);
            if (running(pkg)) throw new IOException("游戏仍在运行，请正常退出后重试，不会中断对局");
            String resolvedRel = AddressablesCatalog.resolveManagedRuntimeRelativePath(filesRoot, catalog, spec.bundleRelativePath);
            File target = new File(filesRoot, resolvedRel);

            String before = hash(target);
            if (conflictHash != null && !conflictHash.equals(before)) {
                throw new IOException("冲突文件在确认后发生变化，请重新检查，未修改游戏");
            }
            List<File> companions = restore ? Collections.emptyList() : CacheConflict.findCompanions(filesRoot, target);
            boolean speedMicroActive = !spec.isKnownHash(before) && companions.isEmpty()
                && isSpeedMicroBundle(pkg, resolvedRel, target, before);
            boolean conflict = (!spec.isKnownHash(before) && !speedMicroActive) || !companions.isEmpty();
            boolean replaceable = CacheConflict.replaceableTarget(
                target, catalog, spec.catalogSha256, resolvedRel, spec.bundleRelativePath);
            if (conflict && (restore || conflictHash == null || !replaceable)) {
                throw new IOException("目标是其他覆盖文件、残留冲突插件或未知资源。请先检查冲突；仅资源清单匹配且确认备份删除冲突后才能安装，未修改文件");
            }
            probe(target);
            if (!backups.isDirectory() && !backups.mkdirs()) throw new IOException("无法创建备份目录");

            File backup = new File(backups, "official.__data");
            if (speedMicroActive && (!backup.isFile() || !hash(backup).equals(spec.vanillaSha256))) {
                File speedVanilla = findSpeedMicroVanillaBackup(pkg, resolvedRel);
                if (speedVanilla != null && speedVanilla.isFile() && hash(speedVanilla).equals(spec.vanillaSha256)) {
                    copy(speedVanilla, backup);
                }
            }
            if (restore) {
                original = new File(backups, "vanilla.staging");
                if (vanilla != null) {
                    receive(vanilla, original, spec.vanillaSha256);
                    if (!backup.exists() || !hash(backup).equals(spec.vanillaSha256)) copy(original, backup);
                } else if (backup.isFile() && hash(backup).equals(spec.vanillaSha256)) {
                    copy(backup, original);
                } else {
                    throw new IOException("缺少官方原版备份，请联网下载后重试还原");
                }
                if (!hash(backup).equals(spec.vanillaSha256)) throw new IOException("原版备份校验失败，已停止");
            } else {
                staged = new File(backups, "candidate.staging");
                receive(candidate, staged, spec.patchSha256);
                if (vanilla != null) {
                    original = new File(backups, "vanilla.staging");
                    receive(vanilla, original, spec.vanillaSha256);
                    if (!backup.exists() || !hash(backup).equals(spec.vanillaSha256)) copy(original, backup);
                } else if (before.equals(spec.vanillaSha256) && (!backup.isFile() || !hash(backup).equals(spec.vanillaSha256))) {
                    copy(target, backup);
                }
            }

            snapshot = CacheConflict.archive(target, backups, before);
            if (!hash(snapshot).equals(before)) throw new IOException("备份期间缓存发生变化，未安装");
            if (!companions.isEmpty()) CacheConflict.archiveAndDeleteCompanions(filesRoot, companions, snapshot.getParentFile());
            if (running(pkg) || !hash(target).equals(before)) throw new IOException("游戏已启动或缓存已变化，请退出后重试");

            String recheckedRel = AddressablesCatalog.resolveManagedRuntimeRelativePath(filesRoot, catalog, spec.bundleRelativePath);
            if (!recheckedRel.equals(resolvedRel) || !CacheConflict.replaceableTarget(
                    target, catalog, spec.catalogSha256, recheckedRel, spec.bundleRelativePath)) {
                throw new IOException("官方资源清单已变化，请重新检查，未修改游戏");
            }

            File source = restore ? original : staged;
            String expected = restore ? spec.vanillaSha256 : spec.patchSha256;
            if (!before.equals(expected)) {
                try {
                    // Overwrite existing inode to preserve game UID ownership and SELinux context.
                    copy(source, target);
                    if (!hash(target).equals(expected)) throw new IOException("安装后 SHA256 校验失败");
                } catch (Exception writeError) {
                    copy(snapshot, target);
                    if (!hash(target).equals(before)) {
                        throw new IOException("写入和自动恢复均未通过校验，请保留备份并使用官方资源修复");
                    }
                    throw new IOException("写入失败，已恢复安装前缓存：" + writeError.getMessage());
                }
            }
            if (speedMicroActive) {
                cleanupSpeedMicroFiles(filesRoot);
            }
            return (restore ? "已还原官方原版" : "已安装 / 更新星枢 " + spec.runtimeVersion)
                + "（" + meta.label + "），SHA256 校验通过。\n"
                + (conflict ? "同位置冲突插件及关联文件（共 " + companions.size() + " 个附加项）已备份删除并替换；其他模组未移动。\n" : "")
                + "安装前文件与记录：" + snapshot.getParent() + "\n现在可以从该渠道入口启动游戏。";
        } catch (Exception e) {
            return "未完成：" + friendly(e);
        } finally {
            if (staged != null) staged.delete();
            if (original != null) original.delete();
        }
    }

    static final long MIN_MANUAL_CORE_BYTES = 512L * 1024L;
    static final long MAX_MANUAL_CORE_BYTES = 64L * 1024L * 1024L;

    static void validateManualUnityFsHeader(File file) throws IOException {
        long len = file.length();
        if (len < MIN_MANUAL_CORE_BYTES || len > MAX_MANUAL_CORE_BYTES) {
            throw new IOException("手动替换文件体积异常（需在 512 KB ~ 64 MB 之间），已停止替换。");
        }
        byte[] head = new byte[8];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0;
            while (offset < head.length) {
                int n = in.read(head, offset, head.length - offset);
                if (n < 0) break;
                offset += n;
            }
            if (offset < 8 || head[0] != 'U' || head[1] != 'n' || head[2] != 'i' || head[3] != 't'
                    || head[4] != 'y' || head[5] != 'F' || head[6] != 'S' || head[7] != 0) {
                throw new IOException("所选文件不是有效的 UnityFS (__data) 核心容器，已拒绝写入。");
            }
        }
    }

    synchronized String applyManualBundle(String packageName, InputStream bundleStream) {
        try {
            final CoreRuntimeSpec spec = this.activeSpec;
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            File backups = GamePackageCatalog.backupRoot(pkg, spec.vanillaSha256);
            if (!backups.isDirectory() && !backups.mkdirs()) throw new IOException("无法访问备份目录");
            try (RandomAccessFile lockFile = new RandomAccessFile(new File(backups, "install.lock"), "rw");
                 FileLock ignored = lockFile.getChannel().lock()) {
                return applyManualBundleLocked(pkg, backups, spec, bundleStream);
            }
        } catch (Exception e) {
            return "未完成：" + friendly(e);
        }
    }

    private String applyManualBundleLocked(String pkg, File backups, CoreRuntimeSpec spec, InputStream bundleStream) {
        File staged = null;
        File snapshot = null;
        try {
            if (bundleStream == null) throw new IOException("缺少手动替换的核心插件文件");
            GamePackageCatalog.ChannelMeta meta = GamePackageCatalog.classifyPackage(pkg);
            File filesRoot = GamePackageCatalog.filesRoot(pkg);
            File catalog = new File(filesRoot, spec.catalogRelativePath);
            if (!filesRoot.isDirectory()) throw new IOException("未找到该渠道游戏数据目录，请先启动一次游戏。");
            if (running(pkg)) throw new IOException("游戏仍在运行，请正常退出后重试，不会中断对局");

            String resolvedRel = AddressablesCatalog.resolveManagedRuntimeRelativePath(filesRoot, catalog, spec.bundleRelativePath);
            File target = new File(filesRoot, resolvedRel);
            if (!target.isFile()) {
                throw new IOException("未找到游戏当前核心资源缓存（" + resolvedRel + "），请先启动游戏进入标题页后再试。");
            }
            probe(target);
            if (!backups.isDirectory() && !backups.mkdirs()) throw new IOException("无法创建备份目录");

            staged = new File(backups, "manual.staging");
            long written = 0L;
            try (FileOutputStream out = new FileOutputStream(staged)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = bundleStream.read(buf)) != -1) {
                    written += n;
                    if (written > MAX_MANUAL_CORE_BYTES) {
                        throw new IOException("手动替换文件超过 64 MB 限制，已停止替换。");
                    }
                    out.write(buf, 0, n);
                }
                out.getFD().sync();
            }
            validateManualUnityFsHeader(staged);
            String expectedSha = hash(staged);

            String before = hash(target);
            File backup = new File(backups, "official.__data");
            if (before.equals(spec.vanillaSha256) && (!backup.isFile() || !hash(backup).equals(spec.vanillaSha256))) {
                copy(target, backup);
            }
            snapshot = CacheConflict.archive(target, backups, before);
            if (!hash(snapshot).equals(before)) throw new IOException("备份期间缓存发生变化，未替换");
            if (running(pkg) || !hash(target).equals(before)) throw new IOException("游戏已启动或缓存已变化，请退出后重试");

            try {
                // Overwrite existing inode in-place to preserve game UID ownership and SELinux context.
                copy(staged, target);
                if (!hash(target).equals(expectedSha)) {
                    throw new IOException("写入后 SHA256 校验失败");
                }
            } catch (Exception writeError) {
                copy(snapshot, target);
                if (!hash(target).equals(before)) {
                    throw new IOException("写入和自动恢复均未通过校验，请保留备份并使用官方资源修复");
                }
                throw new IOException("写入失败，已恢复替换前文件：" + writeError.getMessage());
            }
            cleanupSpeedMicroFiles(filesRoot);
            return "已手动替换核心插件文件（" + meta.label + "），SHA256 校验通过。\n"
                + "目标位置：" + resolvedRel + "\n"
                + "新文件 SHA256：" + expectedSha.substring(0, 16) + "…（" + written + " B）\n"
                + "替换前备份：" + snapshot.getParent() + "\n"
                + "如需恢复，请先安装星枢插件，再点击「还原原版」；不能安装时，请用游戏自带的功能修复资源。";
        } catch (Exception e) {
            return "未完成：" + friendly(e);
        } finally {
            if (staged != null) staged.delete();
        }
    }

    private static final Pattern PS_LINE_PATTERN = Pattern.compile(
        "^\\S+\\s+([0-9]{1,7})\\s+.*\\s(\\S+)\\s*$"
    );
    private static final Pattern APPID_IN_NAME_PATTERN = Pattern.compile("^(?:java|native)_(1100[0-9]{5})\\.log$");

    private static final String[] BN_SDK_LOG_TAGS = {
        "BN_DEBUG",
        "BN_UNITY",
        "BN_WARN",
        "Ev_CRASH_OS",
    };

    static boolean isRestrictiveLogLevel(String raw) {
        if (raw == null) return false;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return up.equals("E") || up.equals("ERROR")
            || up.equals("W") || up.equals("WARN")
            || up.equals("A") || up.equals("ASSERT")
            || up.equals("S") || up.equals("SILENT");
    }

    static boolean isVerboseOrDebugLogLevel(String raw) {
        if (raw == null) return false;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return up.equals("V") || up.equals("VERBOSE") || up.equals("D") || up.equals("DEBUG");
    }

    /**
     * Retail ROMs such as vivo OriginOS / OPPO ColorOS / Honor MagicOS often ship with global
     * `log.tag=E`, silently dropping every D/I/W BnSdk log line. Unrooted `uid=2000` (shell)
     * and `uid=0` (root) are allowed to set per-tag `log.tag.<TAG>=V`, which overrides the
     * global gate strictly for BnSdk tags without enabling global log spam.
     */
    private static Map<String, Object> ensureBnSdkLogTagsEnabled() {
        Map<String, Object> meta = new LinkedHashMap<>();
        String globalTag = commandBestEffort(256, "/system/bin/getprop", "log.tag").trim();
        String bnDebugBefore = commandBestEffort(256, "/system/bin/getprop", "log.tag.BN_DEBUG").trim();
        boolean restrictiveGlobal = isRestrictiveLogLevel(globalTag);
        boolean wasBlocked = restrictiveGlobal && !isVerboseOrDebugLogLevel(bnDebugBefore);

        for (String tag : BN_SDK_LOG_TAGS) {
            commandBestEffort(256, "/system/bin/setprop", "log.tag." + tag, "V");
        }
        String bnDebugAfter = commandBestEffort(256, "/system/bin/getprop", "log.tag.BN_DEBUG").trim();
        boolean unlockedNow = isVerboseOrDebugLogLevel(bnDebugAfter);

        meta.put("globalLogTag", globalTag);
        meta.put("logTagGateActive", restrictiveGlobal);
        meta.put("logTagAutoEnabled", wasBlocked && unlockedNow);
        meta.put("bnDebugTag", bnDebugAfter);
        return meta;
    }

    String readChannelTokensJson() {
        try {
            Map<String, Object> logMeta = ensureBnSdkLogTagsEnabled();
            StringBuilder combined = new StringBuilder();

            // Source 1: query full logcat ring buffer for BnSdk tags without -t 4000 / Unity:V noise.
            String tagLogs = commandBestEffort(1500 * 1024,
                "/system/bin/logcat", "-d", "-b", "main", "-s",
                "BN_DEBUG:V", "BN_UNITY:V", "BN_WARN:V", "Ev_CRASH_OS:V");
            if (!hasSdkSignalLine(tagLogs)) {
                String defaultBufLogs = commandBestEffort(1500 * 1024,
                    "/system/bin/logcat", "-d", "-s",
                    "BN_DEBUG:V", "BN_UNITY:V", "BN_WARN:V", "Ev_CRASH_OS:V");
                if (!defaultBufLogs.isEmpty()) {
                    combined.append(defaultBufLogs).append('\n');
                }
            } else {
                combined.append(tagLogs).append('\n');
            }

            // Source 2: scan running candidate game PIDs with --pid filtering (fallback for ROMs with tag quirks).
            String psOut = commandBestEffort(512 * 1024, "/system/bin/ps", "-A");
            if (psOut.trim().isEmpty()) {
                psOut = commandBestEffort(512 * 1024, "/system/bin/ps");
            }
            Map<String, String> runningPidToPkg = findRunningCandidatePids(psOut);
            Set<String> runningAppIds = new LinkedHashSet<>();
            for (Map.Entry<String, String> entry : runningPidToPkg.entrySet()) {
                String pid = entry.getKey();
                String pkg = entry.getValue();
                String appId = BnSdkTokenExtractor.appIdForPackage(pkg);
                if (!appId.isEmpty()) runningAppIds.add(appId);
                combined.append("D/XINGSHU_PS(").append(pid).append("): package=").append(pkg).append('\n');
                String pidLogs = readPidRelevantLogcat(pid);
                if (!pidLogs.isEmpty()) {
                    combined.append(pidLogs).append('\n');
                }
            }

            // Source 3: installed package list + on-disk BnSdk/ibingniao hints & logs.
            String pmOut = commandBestEffort(128 * 1024, "/system/bin/pm", "list", "packages", "-3");
            List<String> installedPkgs = GamePackageCatalog.parseThirdPartyPackages(pmOut);
            Set<String> installedNativeAppIds = new LinkedHashSet<>();
            for (String pkg : installedPkgs) {
                String appId = BnSdkTokenExtractor.appIdForPackage(pkg);
                if (!appId.isEmpty()) installedNativeAppIds.add(appId);
                appendOnDiskBnSdkEvidence(pkg, combined);
            }
            appendIbingniaoPeriodHints(combined);

            String fallbackAppId = "";
            if (runningAppIds.size() == 1) {
                fallbackAppId = runningAppIds.iterator().next();
            } else if (installedNativeAppIds.size() == 1) {
                fallbackAppId = installedNativeAppIds.iterator().next();
            }

            List<BnSdkTokenExtractor.ChannelToken> tokens =
                BnSdkTokenExtractor.extractFromLogcat(combined.toString(), fallbackAppId);
            List<Map<String, Object>> out = new ArrayList<>(tokens.size());
            for (BnSdkTokenExtractor.ChannelToken tok : tokens) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("platform", tok.platform);
                item.put("appId", tok.appId);
                item.put("label", tok.label);
                item.put("userId", tok.userId);
                item.put("sdkToken", tok.sdkToken);
                item.put("nativeSupported", tok.nativeSupported);
                out.add(item);
            }
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("tokens", out);
            response.putAll(logMeta);
            return MiniJson.stringify(response);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    private static boolean hasSdkSignalLine(String text) {
        if (text == null || text.isEmpty()) return false;
        return text.contains("BN_DEBUG")
            || text.contains("BN_UNITY")
            || text.contains("BN_WARN")
            || text.contains("accessToken")
            || text.contains("userSqlEntity");
    }

    private static boolean isRelevantSdkLogLine(String line) {
        if (line == null || line.isEmpty()) return false;
        return line.contains("BN_")
            || line.contains("accessToken")
            || line.contains("access_token")
            || line.contains("userSqlEntity")
            || line.contains("[LoginSDK]")
            || line.contains("RoleInfo")
            || line.contains("11000")
            || line.contains("feimogames")
            || line.contains("com.feimo.")
            || line.contains("com.jxpd.");
    }

    private static Map<String, String> findRunningCandidatePids(String psOut) {
        Map<String, String> result = new LinkedHashMap<>();
        if (psOut == null || psOut.isEmpty()) return result;
        for (String rawLine : psOut.split("[\\r\\n]+")) {
            Matcher m = PS_LINE_PATTERN.matcher(rawLine.trim());
            if (!m.matches()) continue;
            String pid = m.group(1);
            String procName = m.group(2);
            int colon = procName.indexOf(':');
            String basePkg = colon > 0 ? procName.substring(0, colon) : procName;
            if (GamePackageCatalog.isCandidatePackageName(basePkg) && colon < 0) {
                result.put(pid, basePkg);
            }
        }
        return result;
    }

    private static String readPidRelevantLogcat(String pid) {
        if (pid == null || !pid.matches("[0-9]{1,7}")) return "";
        StringBuilder out = new StringBuilder();
        try {
            Process p = new ProcessBuilder("/system/bin/logcat", "-d", "--pid=" + pid)
                .redirectErrorStream(true)
                .start();
            final int maxChars = 256 * 1024;
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (isRelevantSdkLogLine(line) && out.length() < maxChars) {
                            out.append(line).append('\n');
                        }
                    }
                } catch (IOException ignored) { }
            });
            reader.start();
            if (!p.waitFor(10, TimeUnit.SECONDS)) {
                p.destroyForcibly();
            }
            reader.join(2000);
        } catch (Exception ignored) { }
        return out.toString();
    }

    private static void appendOnDiskBnSdkEvidence(String pkg, StringBuilder combined) {
        try {
            File filesRoot = GamePackageCatalog.filesRoot(pkg);
            if (!filesRoot.isDirectory()) return;
            File[] rootEntries = filesRoot.listFiles();
            if (rootEntries != null) {
                for (File f : rootEntries) {
                    if (!f.isFile()) continue;
                    Matcher m = APPID_IN_NAME_PATTERN.matcher(f.getName());
                    if (m.matches()) {
                        combined.append("D/XINGSHU_DISK: ")
                            .append(f.getPath())
                            .append(" package=").append(pkg)
                            .append('\n');
                    }
                }
            }
            File bnSdkDir = new File(filesRoot, "BnSdk");
            if (!bnSdkDir.isDirectory()) return;
            List<File> logFiles = new ArrayList<>();
            collectBnSdkLogs(bnSdkDir, 0, logFiles);
            logFiles.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            int scanned = 0;
            for (File logFile : logFiles) {
                if (scanned >= 8) break;
                if (logFile.length() <= 0 || logFile.length() > 512 * 1024) continue;
                scanned++;
                appendFilteredLogFile(logFile, combined);
            }
        } catch (Exception ignored) { }
    }

    private static void collectBnSdkLogs(File dir, int depth, List<File> out) {
        if (dir == null || depth > 3 || out.size() >= 32) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                collectBnSdkLogs(child, depth + 1, out);
            } else if (child.isFile() && child.getName().toLowerCase(Locale.ROOT).endsWith(".log")) {
                out.add(child);
                if (out.size() >= 32) return;
            }
        }
    }

    private static void appendFilteredLogFile(File file, StringBuilder combined) {
        combined.append("D/XINGSHU_DISK_FILE: ").append(file.getPath()).append('\n');
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int budget = 128 * 1024;
            while ((line = br.readLine()) != null && budget > 0) {
                if (isRelevantSdkLogLine(line)) {
                    combined.append(line).append('\n');
                    budget -= line.length() + 1;
                }
            }
        } catch (IOException ignored) { }
    }

    private static void appendIbingniaoPeriodHints(StringBuilder combined) {
        try {
            File periodRoot = new File("/sdcard/ibingniao/period");
            if (!periodRoot.isDirectory()) return;
            File[] appDirs = periodRoot.listFiles();
            if (appDirs == null) return;
            for (File appDir : appDirs) {
                if (!appDir.isDirectory() || !appDir.getName().matches("1100[0-9]{5}")) continue;
                File[] uidEntries = appDir.listFiles();
                if (uidEntries != null && uidEntries.length > 0) {
                    combined.append("D/XINGSHU_DISK: /period/")
                        .append(appDir.getName()).append('/').append(uidEntries[0].getName()).append('\n');
                }
            }
        } catch (Exception ignored) { }
    }

    String launchGame(String packageName) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            GamePackageCatalog.ChannelMeta meta = GamePackageCatalog.classifyPackage(pkg);
            // Unlock BnSdk log tags before cold-starting the game so retail ROMs with log.tag=E
            // (e.g. vivo OriginOS) emit BN_DEBUG/BN_UNITY login lines on first launch.
            ensureBnSdkLogTagsEnabled();
            try {
                String resolved = command("/system/bin/cmd", "package", "resolve-activity", "--brief", pkg);
                String component = "";
                for (String line : resolved.split("[\\r\\n]+")) {
                    String t = line.trim();
                    if (t.startsWith(pkg + "/") && t.length() <= 200 && !t.contains(" ")) {
                        component = t;
                    }
                }
                if (!component.isEmpty()) {
                    command("/system/bin/am", "start", "--user", "0", "-n", component);
                    return "已启动 " + meta.label + "（" + pkg + "）";
                }
            } catch (Exception ignored) { }
            command("/system/bin/monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1");
            return "已启动 " + meta.label + "（" + pkg + "）";
        } catch (Exception e) {
            return "启动游戏失败：" + friendly(e);
        }
    }

    String writeGameHandoff(String packageName, String payloadJson) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (payloadJson == null || payloadJson.isEmpty() || payloadJson.length() > 256 || payloadJson.indexOf('\0') >= 0) {
                throw new IllegalArgumentException("同步凭据无效");
            }
            File filesRoot = GamePackageCatalog.filesRoot(pkg);
            if (!filesRoot.isDirectory()) {
                return "SKIP:NO_DIR";
            }
            File tmp = new File(filesRoot, "xingshu_handoff.json.tmp");
            File target = new File(filesRoot, "xingshu_handoff.json");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(payloadJson.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!tmp.renameTo(target)) {
                copy(tmp, target);
                tmp.delete();
            }
            return "OK";
        } catch (Exception e) {
            return "ERR:" + friendly(e);
        }
    }

    private static final int MAX_MOD_ENTRIES = 4000;
    private static final int MAX_PLUGIN_ENTRIES = 256;
    private static final int MAX_SKIN_PACK_ENTRIES = 1200;
    private static final long MAX_MOD_UNPACKED_BYTES = 1024L * 1024L * 1024L;
    private static final long MAX_PLUGIN_UNPACKED_BYTES = 256L * 1024L * 1024L;
    private static final long MAX_SKIN_PACK_UNPACKED_BYTES = 512L * 1024L * 1024L;
    private static final long MAX_SINGLE_PLUGIN_DLL_BYTES = 16L * 1024L * 1024L;
    private static final long MAX_SINGLE_SKIN_FILE_BYTES = 128L * 1024L * 1024L;
    private static final long MAX_SINGLE_MOD_BUNDLE_BYTES = 256L * 1024L * 1024L;
    private static final Pattern XSPKG_MODULE_TARGET_PATTERN = Pattern.compile(
        "^xingshu/plugins/xingshu\\.launcher\\.[a-z0-9-]{1,64}\\.module$"
    );
    private static final Pattern HEX32_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");
    private static final String[] RESERVED_PLUGIN_DLL_PREFIXES = new String[] {
        "XingShu.Runtime",
        "XingShu.live2d",
        "XingShu.spine",
        "XingShu.dynamic",
        "AstralParty.",
        "Assembly-CSharp",
        "UnityEngine",
        "Unity.",
        "System.",
        "mscorlib.",
        "FairyGUI",
        "Google.",
        "Newtonsoft.",
        "HybridCLR",
        "DOTween",
        "UniTask",
        "EasySave3",
        "spine-",
        "Cinemachine",
        "0Harmony",
        "BepInEx",
        "MelonLoader",
    };
    private static final String[] RESERVED_PLUGIN_DLL_EXACT_STEMS = new String[] {
        "system",
        "mscorlib",
    };
    private static final Set<String> ALLOWED_PLUGIN_EXTS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
        ".dll", ".mp3", ".ogg", ".wav", ".m4a", ".flac",
        ".png", ".jpg", ".jpeg", ".webp",
        ".json", ".txt", ".ini", ".cfg", ".xml", ".bytes", ".ttf", ".otf", ".md"
    )));
    private static final Set<String> ALLOWED_SKIN_PACK_EXTS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
        ".json", ".png", ".jpg", ".jpeg", ".webp",
        ".wav", ".ogg", ".mp3", ".m4a", ".flac",
        ".usm", ".mp4", ".txt", ".md"
    )));
    private static final Set<String> FORBIDDEN_PLUGIN_EXTS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
        ".exe", ".bat", ".cmd", ".ps1", ".vbs", ".js", ".jse", ".wsf",
        ".msi", ".msp", ".sh", ".so", ".dex", ".apk", ".jar",
        ".scr", ".com", ".pif", ".lnk", ".module"
    )));

    String installModPack(String packageName, String metaJson, InputStream modZip) {
        File stagedZip = null;
        try {
            if (modZip == null) throw new IOException("缺少 Mod 压缩包输入流");
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            Map<String, Object> metaMap = MiniJson.parseObject(metaJson);
            String modId = MiniJson.stringField(metaMap, "id");
            if (!AndroidWorkshopClient.isSafeModId(modId)) throw new IllegalArgumentException("模组 ID 无效");
            String expectedSha = MiniJson.stringField(metaMap, "sha256").toLowerCase(Locale.ROOT);
            if (!PayloadDownloadManager.isValidSha256(expectedSha)) throw new IllegalArgumentException("缺少有效的 Mod SHA-256");

            File backups = GamePackageCatalog.backupRoot(pkg);
            if (!backups.isDirectory() && !backups.mkdirs()) throw new IOException("无法创建模组备份目录");
            try (RandomAccessFile lockFile = new RandomAccessFile(new File(backups, "install.lock"), "rw");
                 FileLock ignored = lockFile.getChannel().lock()) {
                File filesRoot = GamePackageCatalog.filesRoot(pkg);
                if (!filesRoot.isDirectory()) {
                    throw new IOException("未找到该渠道游戏数据目录，请先打开一次游戏后再安装 Mod。");
                }
                stagedZip = new File(backups, "mod.staging.zip");
                receive(modZip, stagedZip, expectedSha);
                return installModPackForRoot(filesRoot, backups, this.activeSpec, running(pkg), metaJson, stagedZip);
            }
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        } finally {
            if (stagedZip != null) stagedZip.delete();
        }
    }

    static final class ModBundleRecord {
        final String rel;
        final String sha256;
        final long size;
        final String backupName;
        final String originalSha256;
        final boolean existedBefore;

        ModBundleRecord(String rel, String sha256, long size, String backupName, String originalSha256, boolean existedBefore) {
            this.rel = rel;
            this.sha256 = sha256;
            this.size = size;
            this.backupName = backupName;
            this.originalSha256 = originalSha256;
            this.existedBefore = existedBefore;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("rel", rel);
            m.put("sha256", sha256);
            m.put("size", size);
            m.put("backupName", backupName);
            m.put("originalSha256", originalSha256);
            m.put("existedBefore", existedBefore);
            return m;
        }

        static ModBundleRecord fromMap(Map<String, Object> m) {
            if (m == null) return null;
            String rel = sanitizeAssetBundleEntry(MiniJson.stringField(m, "rel"));
            if (rel == null) return null;
            String sha = MiniJson.stringField(m, "sha256").toLowerCase(Locale.ROOT);
            long sz = MiniJson.longField(m, "size", 0L);
            String backupName = sanitizeSingleSegmentName(MiniJson.stringField(m, "backupName"));
            String origSha = MiniJson.stringField(m, "originalSha256").toLowerCase(Locale.ROOT);
            Object exObj = m.get("existedBefore");
            boolean existed = exObj == null || Boolean.TRUE.equals(exObj);
            return new ModBundleRecord(rel, sha, sz, backupName == null ? "" : backupName, origSha, existed);
        }
    }

    private static final class StagedBundleItem {
        final String rel;
        final File stagedFile;
        final String sha256;
        final long size;

        StagedBundleItem(String rel, File stagedFile, String sha256, long size) {
            this.rel = rel;
            this.stagedFile = stagedFile;
            this.sha256 = sha256;
            this.size = size;
        }
    }

    private static final class AppliedBundleRollback {
        final File target;
        final File rollbackFile;
        final boolean existedBeforeWrite;
        final File newlyCreatedBackup;

        AppliedBundleRollback(File target, File rollbackFile, boolean existedBeforeWrite, File newlyCreatedBackup) {
            this.target = target;
            this.rollbackFile = rollbackFile;
            this.existedBeforeWrite = existedBeforeWrite;
            this.newlyCreatedBackup = newlyCreatedBackup;
        }
    }

    String installModPackForRoot(
            File filesRoot,
            File backups,
            CoreRuntimeSpec spec,
            boolean gameRunning,
            String metaJson,
            File stagedZip) {
        File stagingDir = null;
        try {
            if (filesRoot == null || !filesRoot.isDirectory()) {
                throw new IOException("未找到该渠道游戏数据目录，请先打开一次游戏后再安装 Mod。");
            }
            if (stagedZip == null || !stagedZip.isFile()) {
                throw new IOException("缺少待安装的 Mod 压缩包");
            }
            Map<String, Object> metaMap = MiniJson.parseObject(metaJson);
            String modId = MiniJson.stringField(metaMap, "id");
            if (!AndroidWorkshopClient.isSafeModId(modId)) throw new IllegalArgumentException("模组 ID 无效");
            String expectedSha = MiniJson.stringField(metaMap, "sha256").toLowerCase(Locale.ROOT);
            if (!PayloadDownloadManager.isValidSha256(expectedSha)) throw new IllegalArgumentException("缺少有效的 Mod SHA-256");

            File receiptsDir = new File(backups, "mods");
            if (!receiptsDir.isDirectory() && !receiptsDir.mkdirs()) {
                throw new IOException("无法创建模组记录目录");
            }

            String requestedKind = MiniJson.stringField(metaMap, "installKind");
            boolean isXspkg = "xspkg".equalsIgnoreCase(requestedKind) || hasXspkgManifest(stagedZip);
            if (isXspkg) {
                List<String> installedFiles = installXspkgArchive(stagedZip, filesRoot);
                Map<String, Object> receipt = new LinkedHashMap<>();
                receipt.put("id", modId);
                receipt.put("name", MiniJson.stringField(metaMap, "name"));
                receipt.put("version", MiniJson.stringField(metaMap, "version"));
                receipt.put("sha256", expectedSha);
                receipt.put("installKind", "xspkg");
                receipt.put("installedAt", System.currentTimeMillis());
                receipt.put("files", installedFiles);
                receipt.put("modImgCount", 0);
                receipt.put("bundleCount", 0);
                writeTextFileAtomic(new File(receiptsDir, modId + ".json"), MiniJson.stringify(receipt));

                Map<String, Object> resp = new LinkedHashMap<>();
                resp.put("ok", Boolean.TRUE);
                resp.put("modId", modId);
                resp.put("installKind", "xspkg");
                resp.put("fileCount", installedFiles.size());
                resp.put("modImgCount", 0);
                resp.put("bundleCount", 0);
                resp.put("pluginCount", 0);
                resp.put("modImgDir", new File(filesRoot, "xingshu/plugins").getAbsolutePath());
                return MiniJson.stringify(resp);
            }

            // Community external C# plugin archive (.dll + companion assets -> xingshu/plugins/<PluginDir>/)
            Map<String, String> pluginEntryNames;
            try (ZipFile pluginScanZip = openModZip(stagedZip)) {
                pluginEntryNames = collectPluginArchiveEntries(pluginScanZip, modId);
            }
            if (!pluginEntryNames.isEmpty() || "plugin_mod".equalsIgnoreCase(requestedKind)) {
                if (pluginEntryNames.isEmpty()) {
                    throw new IOException("压缩包中未检测到有效的星枢外部插件 (.dll)");
                }
                if (gameRunning) {
                    throw new IOException("游戏仍在运行，请先彻底退出游戏后再安装或更新外部插件。");
                }

                File existingPluginReceipt = new File(receiptsDir, modId + ".json");
                Set<String> prevPluginFiles = new LinkedHashSet<>();
                if (existingPluginReceipt.isFile()) {
                    try {
                        Map<String, Object> oldRec = MiniJson.parseObject(readUtf8File(existingPluginReceipt, 2 * 1024 * 1024));
                        if ("plugin_mod".equalsIgnoreCase(MiniJson.stringField(oldRec, "installKind"))) {
                            Object rawPrev = oldRec.get("files");
                            if (rawPrev instanceof List<?>) {
                                for (Object rf : (List<?>) rawPrev) {
                                    String safe = sanitizePluginRelative(rf == null ? "" : String.valueOf(rf).replace('\\', '/'));
                                    if (safe != null) prevPluginFiles.add(safe);
                                }
                            }
                        }
                    } catch (Exception ignored) { }
                }

                Map<String, String> otherPluginOwners = collectActivePluginOwners(receiptsDir, modId);
                for (String rel : pluginEntryNames.keySet()) {
                    String owner = otherPluginOwners.get(rel.toLowerCase(Locale.ROOT));
                    if (owner != null) {
                        throw new IOException("目标插件文件与已安装插件「" + owner + "」冲突（" + rel + "），请先卸载冲突项。");
                    }
                }

                stagingDir = new File(new File(backups, "mod-staging"), modId + "-plugin-" + System.nanoTime());
                if (!stagingDir.isDirectory() && !stagingDir.mkdirs()) {
                    throw new IOException("无法创建插件临时校验目录");
                }

                File pluginsDir = new File(filesRoot, "xingshu/plugins");
                if (!pluginsDir.isDirectory() && !pluginsDir.mkdirs()) {
                    throw new IOException("无法创建游戏插件目录：" + pluginsDir.getAbsolutePath());
                }
                ensureWorldReadableTreeUpTo(pluginsDir, filesRoot);
                String canonPluginsRoot = pluginsDir.getCanonicalPath() + File.separator;

                List<Map.Entry<String, File>> stagedPluginFiles = new ArrayList<>(pluginEntryNames.size());
                int dllCount = 0;
                long totalPluginBytes = 0L;
                byte[] buf = new byte[65536];
                try (ZipFile zip = openModZip(stagedZip)) {
                    int idx = 0;
                    for (Map.Entry<String, String> pe : pluginEntryNames.entrySet()) {
                        String rel = pe.getKey();
                        ZipEntry ze = zip.getEntry(pe.getValue());
                        if (ze == null || ze.isDirectory()) {
                            throw new IOException("压缩包缺少插件文件：" + pe.getValue());
                        }
                        File target = new File(pluginsDir, rel).getCanonicalFile();
                        if (!target.getPath().startsWith(canonPluginsRoot)) {
                            throw new SecurityException("拦截越界插件路径：" + pe.getValue());
                        }
                        boolean isDll = rel.toLowerCase(Locale.ROOT).endsWith(".dll");
                        File stagedFile = new File(stagingDir, "plugin_" + (idx++) + ".bin");
                        long entryBytes = 0L;
                        try (InputStream in = zip.getInputStream(ze);
                             FileOutputStream out = new FileOutputStream(stagedFile)) {
                            int n;
                            while ((n = in.read(buf)) != -1) {
                                entryBytes += n;
                                totalPluginBytes += n;
                                if (isDll && entryBytes > MAX_SINGLE_PLUGIN_DLL_BYTES) {
                                    throw new IOException("单个插件 DLL 超过 32 MB 上限：" + rel);
                                }
                                if (totalPluginBytes > MAX_PLUGIN_UNPACKED_BYTES) {
                                    throw new IOException("插件压缩包解压总大小超出 256 MB 安全上限");
                                }
                                out.write(buf, 0, n);
                            }
                            out.flush();
                            try { out.getFD().sync(); } catch (IOException ignored) { }
                        }
                        if (isDll) {
                            validatePluginDllHeader(stagedFile, rel);
                            dllCount++;
                        }
                        stagedPluginFiles.add(new java.util.AbstractMap.SimpleEntry<>(rel, stagedFile));
                    }
                }
                if (dllCount <= 0) {
                    throw new IOException("压缩包中未检测到有效的星枢插件程序集 (.dll)");
                }

                List<String> installedPluginRels = new ArrayList<>(stagedPluginFiles.size());
                List<AppliedBundleRollback> pluginRollbacks = new ArrayList<>();
                try {
                    int rbIdx = 0;
                    for (Map.Entry<String, File> item : stagedPluginFiles) {
                        String rel = item.getKey();
                        File target = new File(pluginsDir, rel).getCanonicalFile();
                        boolean existed = target.isFile();
                        File rbFile = null;
                        if (existed) {
                            rbFile = new File(stagingDir, "prb_" + (rbIdx++) + ".bin");
                            copy(target, rbFile);
                        } else {
                            File parent = target.getParentFile();
                            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                                throw new IOException("无法创建插件子目录：" + parent.getAbsolutePath());
                            }
                            ensureWorldReadableTreeUpTo(parent, filesRoot);
                        }
                        copy(item.getValue(), target);
                        ensureWorldReadableWritableFile(target);
                        pluginRollbacks.add(new AppliedBundleRollback(target, rbFile, existed, null));
                        installedPluginRels.add(rel);
                    }
                } catch (Exception applyErr) {
                    for (int i = pluginRollbacks.size() - 1; i >= 0; i--) {
                        AppliedBundleRollback rb = pluginRollbacks.get(i);
                        try {
                            if (rb.existedBeforeWrite && rb.rollbackFile != null && rb.rollbackFile.isFile()) {
                                copy(rb.rollbackFile, rb.target);
                            } else if (!rb.existedBeforeWrite && rb.target.isFile()) {
                                rb.target.delete();
                            }
                        } catch (Exception ignored) { }
                    }
                    throw applyErr;
                }

                // Clean up stale plugin files from previous version of this same modId
                if (!prevPluginFiles.isEmpty()) {
                    Set<String> newRelLower = new LinkedHashSet<>();
                    for (String nr : installedPluginRels) newRelLower.add(nr.toLowerCase(Locale.ROOT));
                    for (String oldRel : prevPluginFiles) {
                        String lowerOld = oldRel.toLowerCase(Locale.ROOT);
                        if (newRelLower.contains(lowerOld) || otherPluginOwners.containsKey(lowerOld)) continue;
                        File oldDisk = new File(pluginsDir, oldRel).getCanonicalFile();
                        if (oldDisk.getPath().startsWith(canonPluginsRoot)) {
                            if (oldDisk.isFile()) oldDisk.delete();
                            if (lowerOld.endsWith(".dll")) {
                                File dis = new File(oldDisk.getPath() + ".disabled");
                                if (dis.isFile()) dis.delete();
                            }
                            pruneEmptyDirsUpTo(oldDisk.getParentFile(), pluginsDir);
                        }
                    }
                }

                Map<String, Object> receipt = new LinkedHashMap<>();
                receipt.put("id", modId);
                receipt.put("name", MiniJson.stringField(metaMap, "name"));
                receipt.put("version", MiniJson.stringField(metaMap, "version"));
                receipt.put("sha256", expectedSha);
                receipt.put("installKind", "plugin_mod");
                receipt.put("installedAt", System.currentTimeMillis());
                receipt.put("files", installedPluginRels);
                receipt.put("modImgCount", 0);
                receipt.put("bundleCount", 0);
                receipt.put("pluginCount", dllCount);
                writeTextFileAtomic(existingPluginReceipt, MiniJson.stringify(receipt));

                Map<String, Object> resp = new LinkedHashMap<>();
                resp.put("ok", Boolean.TRUE);
                resp.put("modId", modId);
                resp.put("installKind", "plugin_mod");
                resp.put("fileCount", installedPluginRels.size());
                resp.put("modImgCount", 0);
                resp.put("bundleCount", 0);
                resp.put("pluginCount", dllCount);
                resp.put("modImgDir", pluginsDir.getAbsolutePath());
                return MiniJson.stringify(resp);
            }

            // XingShu Fine Skin Pack archive (skin.json or manifest.json + content.json -> xingshu/skins/<PackDir>/)
            Map<String, String> skinEntryNames;
            try (ZipFile skinScanZip = openModZip(stagedZip)) {
                skinEntryNames = collectSkinPackArchiveEntries(skinScanZip, modId);
            }
            if (!skinEntryNames.isEmpty() || "skin_pack".equalsIgnoreCase(requestedKind)) {
                if (skinEntryNames.isEmpty()) {
                    throw new IOException("压缩包中未检测到有效的精细皮肤包清单（skin.json 或 content.json）");
                }

                File existingSkinReceipt = new File(receiptsDir, modId + ".json");
                Set<String> prevSkinFiles = new LinkedHashSet<>();
                if (existingSkinReceipt.isFile()) {
                    try {
                        Map<String, Object> oldRec = MiniJson.parseObject(readUtf8File(existingSkinReceipt, 2 * 1024 * 1024));
                        if ("skin_pack".equalsIgnoreCase(MiniJson.stringField(oldRec, "installKind"))) {
                            Object rawPrev = oldRec.get("files");
                            if (rawPrev instanceof List<?>) {
                                for (Object rf : (List<?>) rawPrev) {
                                    String safe = sanitizeSkinPackRelative(rf == null ? "" : String.valueOf(rf).replace('\\', '/'));
                                    if (safe != null) prevSkinFiles.add(safe);
                                }
                            }
                        }
                    } catch (Exception ignored) { }
                }

                Map<String, String> otherSkinOwners = collectActiveSkinPackOwners(receiptsDir, modId);
                for (String rel : skinEntryNames.keySet()) {
                    String owner = otherSkinOwners.get(rel.toLowerCase(Locale.ROOT));
                    if (owner != null) {
                        throw new IOException("目标皮肤文件与已安装皮肤包「" + owner + "」冲突（" + rel + "），请先卸载冲突项。");
                    }
                }

                stagingDir = new File(new File(backups, "mod-staging"), modId + "-skin-" + System.nanoTime());
                if (!stagingDir.isDirectory() && !stagingDir.mkdirs()) {
                    throw new IOException("无法创建皮肤包临时校验目录");
                }

                File skinsDir = new File(filesRoot, "xingshu/skins");
                if (!skinsDir.isDirectory() && !skinsDir.mkdirs()) {
                    throw new IOException("无法创建游戏精细皮肤目录：" + skinsDir.getAbsolutePath());
                }
                ensureWorldReadableTreeUpTo(skinsDir, filesRoot);
                String canonSkinsRoot = skinsDir.getCanonicalPath() + File.separator;

                List<Map.Entry<String, File>> stagedSkinFiles = new ArrayList<>(skinEntryNames.size());
                long totalSkinBytes = 0L;
                byte[] buf = new byte[65536];
                try (ZipFile zip = openModZip(stagedZip)) {
                    int idx = 0;
                    for (Map.Entry<String, String> se : skinEntryNames.entrySet()) {
                        String rel = se.getKey();
                        ZipEntry ze = zip.getEntry(se.getValue());
                        if (ze == null || ze.isDirectory()) {
                            throw new IOException("压缩包缺少皮肤文件：" + se.getValue());
                        }
                        File target = new File(skinsDir, rel).getCanonicalFile();
                        if (!target.getPath().startsWith(canonSkinsRoot)) {
                            throw new SecurityException("拦截越界皮肤路径：" + se.getValue());
                        }
                        File stagedFile = new File(stagingDir, "skin_" + (idx++) + ".bin");
                        long entryBytes = 0L;
                        try (InputStream in = zip.getInputStream(ze);
                             FileOutputStream out = new FileOutputStream(stagedFile)) {
                            int n;
                            while ((n = in.read(buf)) != -1) {
                                entryBytes += n;
                                totalSkinBytes += n;
                                if (entryBytes > MAX_SINGLE_SKIN_FILE_BYTES) {
                                    throw new IOException("单个皮肤文件超过 128 MB 上限：" + rel);
                                }
                                if (totalSkinBytes > MAX_SKIN_PACK_UNPACKED_BYTES) {
                                    throw new IOException("皮肤包解压总大小超出 512 MB 安全上限");
                                }
                                out.write(buf, 0, n);
                            }
                            out.flush();
                            try { out.getFD().sync(); } catch (IOException ignored) { }
                        }
                        stagedSkinFiles.add(new java.util.AbstractMap.SimpleEntry<>(rel, stagedFile));
                    }
                }

                List<String> installedSkinRels = new ArrayList<>(stagedSkinFiles.size());
                List<AppliedBundleRollback> skinRollbacks = new ArrayList<>();
                try {
                    int rbIdx = 0;
                    for (Map.Entry<String, File> item : stagedSkinFiles) {
                        String rel = item.getKey();
                        File target = new File(skinsDir, rel).getCanonicalFile();
                        boolean existed = target.isFile();
                        File rbFile = null;
                        if (existed) {
                            rbFile = new File(stagingDir, "srb_" + (rbIdx++) + ".bin");
                            copy(target, rbFile);
                        } else {
                            File parent = target.getParentFile();
                            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                                throw new IOException("无法创建皮肤子目录：" + parent.getAbsolutePath());
                            }
                            ensureWorldReadableTreeUpTo(parent, filesRoot);
                        }
                        copy(item.getValue(), target);
                        ensureWorldReadableWritableFile(target);
                        skinRollbacks.add(new AppliedBundleRollback(target, rbFile, existed, null));
                        installedSkinRels.add(rel);
                    }
                } catch (Exception applyErr) {
                    for (int i = skinRollbacks.size() - 1; i >= 0; i--) {
                        AppliedBundleRollback rb = skinRollbacks.get(i);
                        try {
                            if (rb.existedBeforeWrite && rb.rollbackFile != null && rb.rollbackFile.isFile()) {
                                copy(rb.rollbackFile, rb.target);
                            } else if (!rb.existedBeforeWrite && rb.target.isFile()) {
                                rb.target.delete();
                            }
                        } catch (Exception ignored) { }
                    }
                    throw applyErr;
                }

                if (!prevSkinFiles.isEmpty()) {
                    Set<String> newRelLower = new LinkedHashSet<>();
                    for (String nr : installedSkinRels) newRelLower.add(nr.toLowerCase(Locale.ROOT));
                    for (String oldRel : prevSkinFiles) {
                        String lowerOld = oldRel.toLowerCase(Locale.ROOT);
                        if (newRelLower.contains(lowerOld) || otherSkinOwners.containsKey(lowerOld)) continue;
                        File oldDisk = new File(skinsDir, oldRel).getCanonicalFile();
                        if (oldDisk.getPath().startsWith(canonSkinsRoot)) {
                            if (oldDisk.isFile()) oldDisk.delete();
                            pruneEmptyDirsUpTo(oldDisk.getParentFile(), skinsDir);
                        }
                    }
                }

                Map<String, Object> receipt = new LinkedHashMap<>();
                receipt.put("id", modId);
                receipt.put("name", MiniJson.stringField(metaMap, "name"));
                receipt.put("version", MiniJson.stringField(metaMap, "version"));
                receipt.put("sha256", expectedSha);
                receipt.put("installKind", "skin_pack");
                receipt.put("installedAt", System.currentTimeMillis());
                receipt.put("files", installedSkinRels);
                receipt.put("modImgCount", 0);
                receipt.put("bundleCount", 0);
                receipt.put("pluginCount", 0);
                writeTextFileAtomic(existingSkinReceipt, MiniJson.stringify(receipt));
                boolean autoEnabledStatic = ensureStaticPortraitsModuleEnabled(filesRoot);

                Map<String, Object> resp = new LinkedHashMap<>();
                resp.put("ok", Boolean.TRUE);
                resp.put("modId", modId);
                resp.put("installKind", "skin_pack");
                resp.put("fileCount", installedSkinRels.size());
                resp.put("modImgCount", 0);
                resp.put("bundleCount", 0);
                resp.put("pluginCount", 0);
                resp.put("autoEnabledStaticPortraits", autoEnabledStatic);
                resp.put("gameRunning", gameRunning);
                resp.put("modImgDir", skinsDir.getAbsolutePath());
                return MiniJson.stringify(resp);
            }

            // Scan ZIP once for both modimg/*.png and com.unity.addressables/AssetBundles/<group>/<hash>/__data
            List<Map.Entry<String, String>> modImgEntryNames = new ArrayList<>();
            Map<String, String> bundleEntryNames = new LinkedHashMap<>();
            boolean hasDesktopStandaloneEntries = false;
            int skippedDesktopBundles = 0;
            try (ZipFile zip = openModZip(stagedZip)) {
                Enumeration<? extends ZipEntry> scan = zip.entries();
                int seen = 0;
                while (scan.hasMoreElements()) {
                    seen++;
                    if (seen > MAX_MOD_ENTRIES * 2) throw new IOException("压缩包内文件过多");
                    ZipEntry entry = scan.nextElement();
                    if (entry.isDirectory()) continue;
                    if (isDesktopStandaloneBundleEntry(entry.getName())) {
                        hasDesktopStandaloneEntries = true;
                    }
                    String bundleRel = sanitizeAssetBundleEntry(entry.getName());
                    if (bundleRel != null) {
                        if (isDesktopOnlyBundleEntryPath(entry.getName())) {
                            skippedDesktopBundles++;
                            continue;
                        }
                        if (bundleEntryNames.containsKey(bundleRel)) {
                            throw new IOException("压缩包内包含重复的资源目标：" + shortBundleRel(bundleRel));
                        }
                        bundleEntryNames.put(bundleRel, entry.getName());
                        continue;
                    }
                    String modImgRel = sanitizeModImgEntry(entry.getName());
                    if (modImgRel != null) {
                        modImgEntryNames.add(new java.util.AbstractMap.SimpleEntry<>(entry.getName(), modImgRel));
                    }
                }
                if (modImgEntryNames.isEmpty() && bundleEntryNames.isEmpty() && !hasDesktopStandaloneEntries && skippedDesktopBundles == 0) {
                    Enumeration<? extends ZipEntry> fb = zip.entries();
                    while (fb.hasMoreElements()) {
                        ZipEntry entry = fb.nextElement();
                        if (entry.isDirectory()) continue;
                        String rel = sanitizeModImgRootFallback(entry.getName());
                        if (rel != null) {
                            modImgEntryNames.add(new java.util.AbstractMap.SimpleEntry<>(entry.getName(), rel));
                        }
                    }
                }
            }

            // Dual-platform archives (e.g. PC StandaloneWindows64 + Windows __data + PE modimg/*.png)
            // must NEVER overwrite Android Unity Addressables with Windows-compiled __data bundles.
            if (hasDesktopStandaloneEntries && !bundleEntryNames.isEmpty()) {
                skippedDesktopBundles += bundleEntryNames.size();
                bundleEntryNames.clear();
            }
            if ((hasDesktopStandaloneEntries || skippedDesktopBundles > 0) && modImgEntryNames.isEmpty()) {
                throw new IOException("检测到该压缩包仅包含电脑端资源（PC / StandaloneWindows64），不适用于手机端；请在工坊安装手机端 (PE) 版本或导入含 modimg/*.png 的手机版压缩包。");
            }

            if (modImgEntryNames.isEmpty() && bundleEntryNames.isEmpty()) {
                throw new IOException("压缩包中未检测到可用的 modimg/*.png 贴图、星枢外部插件 (.dll) 或安卓 AssetBundles 资源（__data）");
            }
            if (modImgEntryNames.size() > MAX_MOD_ENTRIES) {
                throw new IOException("Mod 贴图数量超出上限（" + MAX_MOD_ENTRIES + "）");
            }

            // Load previous receipt for self-update / version switching cleanup
            File existingReceiptFile = new File(receiptsDir, modId + ".json");
            Map<String, ModBundleRecord> prevBundles = new LinkedHashMap<>();
            Set<String> prevModImgs = new LinkedHashSet<>();
            if (existingReceiptFile.isFile()) {
                try {
                    Map<String, Object> oldRec = MiniJson.parseObject(readUtf8File(existingReceiptFile, 2 * 1024 * 1024));
                    if (!"xspkg".equalsIgnoreCase(MiniJson.stringField(oldRec, "installKind"))) {
                        for (ModBundleRecord br : parseReceiptBundleRecords(oldRec)) {
                            prevBundles.put(br.rel, br);
                        }
                        Object rawPrevFiles = oldRec.get("files");
                        if (rawPrevFiles instanceof List<?>) {
                            for (Object rf : (List<?>) rawPrevFiles) {
                                String safe = sanitizeModImgRelative(rf == null ? "" : String.valueOf(rf).replace('\\', '/'));
                                if (safe != null) prevModImgs.add(safe);
                            }
                        }
                    }
                } catch (Exception ignored) { }
            }

            boolean touchesBundles = !bundleEntryNames.isEmpty() || !prevBundles.isEmpty();
            if (touchesBundles && gameRunning) {
                throw new IOException("游戏仍在运行，请先彻底退出游戏后再安装或更新含模型/动画的整合包。");
            }

            // Validate AssetBundles security, conflicts, and stage outside game directory
            String canonFilesRoot = filesRoot.getCanonicalPath() + File.separator;
            List<StagedBundleItem> stagedBundles = new ArrayList<>();
            if (!bundleEntryNames.isEmpty()) {
                Set<String> protectedRels = collectProtectedCoreBundleRels(filesRoot, spec);
                Set<String> protectedGroups = collectProtectedCoreBundleGroups(protectedRels);
                for (String rel : bundleEntryNames.keySet()) {
                    if (isProtectedBundleRel(rel, protectedRels, protectedGroups)) {
                        throw new SecurityException("拦截危险路径：模组不允许覆盖星枢核心框架资源（" + shortBundleRel(rel) + "）");
                    }
                }

                // Cross-mod bundle conflict check (explicitly excluding modId itself for safe self-update)
                Map<String, String> otherOwners = collectActiveBundleOwners(receiptsDir, modId);
                for (String rel : bundleEntryNames.keySet()) {
                    String owner = otherOwners.get(rel);
                    if (owner != null) {
                        throw new IOException("目标资源与已安装模组「" + owner + "」冲突（"
                            + shortBundleRel(rel) + "），请先卸载冲突模组后再安装。");
                    }
                }

                stagingDir = new File(new File(backups, "mod-staging"), modId + "-" + System.nanoTime());
                if (!stagingDir.isDirectory() && !stagingDir.mkdirs()) {
                    throw new IOException("无法创建模组临时校验目录");
                }

                long totalStaged = 0L;
                byte[] buf = new byte[65536];
                try (ZipFile zip = openModZip(stagedZip)) {
                    int idx = 0;
                    for (Map.Entry<String, String> be : bundleEntryNames.entrySet()) {
                        String rel = be.getKey();
                        ZipEntry ze = zip.getEntry(be.getValue());
                        if (ze == null || ze.isDirectory()) {
                            throw new IOException("压缩包缺少资源条目：" + be.getValue());
                        }
                        File target = new File(filesRoot, rel).getCanonicalFile();
                        if (!target.getPath().startsWith(canonFilesRoot)) {
                            throw new SecurityException("拦截越界资源路径：" + be.getValue());
                        }
                        File stagedFile = new File(stagingDir, "bundle_" + (idx++) + ".__data");
                        MessageDigest md = MessageDigest.getInstance("SHA-256");
                        long entryBytes = 0L;
                        try (InputStream in = zip.getInputStream(ze);
                             FileOutputStream out = new FileOutputStream(stagedFile)) {
                            int n;
                            while ((n = in.read(buf)) != -1) {
                                entryBytes += n;
                                totalStaged += n;
                                if (entryBytes > MAX_SINGLE_MOD_BUNDLE_BYTES) {
                                    throw new IOException("单个资源包超过 256 MB 上限：" + shortBundleRel(rel));
                                }
                                if (totalStaged > MAX_MOD_UNPACKED_BYTES) {
                                    throw new IOException("整合包解压总大小超出安全上限");
                                }
                                md.update(buf, 0, n);
                                out.write(buf, 0, n);
                            }
                            out.flush();
                            try { out.getFD().sync(); } catch (IOException ignored) { }
                        }
                        validateModUnityFsHeader(stagedFile, shortBundleRel(rel));
                        String sha = PayloadDownloadManager.hex(md.digest());
                        if (target.isFile()) {
                            probe(target);
                        }
                        stagedBundles.add(new StagedBundleItem(rel, stagedFile, sha, entryBytes));
                    }
                }
            }

            // Apply staged AssetBundles with vanilla backup preservation + in-place inode overwrite + rollback
            File modBackupDir = new File(new File(backups, "mod-backups"), modId);
            List<ModBundleRecord> newBundleRecords = new ArrayList<>();
            List<AppliedBundleRollback> appliedRollbacks = new ArrayList<>();
            if (!stagedBundles.isEmpty()) {
                if (!modBackupDir.isDirectory() && !modBackupDir.mkdirs()) {
                    throw new IOException("无法创建模组原版备份目录");
                }
                try {
                    int snapIdx = 0;
                    for (StagedBundleItem item : stagedBundles) {
                        File target = new File(filesRoot, item.rel).getCanonicalFile();
                        boolean targetExistedNow = target.isFile();
                        ModBundleRecord prev = prevBundles.get(item.rel);
                        boolean reusePrevVanilla = prev != null
                            && (!prev.existedBefore || (!prev.backupName.isEmpty() && new File(modBackupDir, prev.backupName).isFile()));

                        String backupName;
                        String origSha;
                        boolean existedBefore;
                        File newlyCreatedBackup = null;
                        File rollbackFile = null;

                        if (reusePrevVanilla) {
                            backupName = prev.backupName;
                            origSha = prev.originalSha256;
                            existedBefore = prev.existedBefore;
                            if (targetExistedNow) {
                                rollbackFile = new File(stagingDir, "rb_" + (snapIdx++) + ".__data");
                                copy(target, rollbackFile);
                            }
                        } else if (targetExistedNow) {
                            origSha = hash(target);
                            backupName = bundleBackupFileName(item.rel);
                            File backupFile = new File(modBackupDir, backupName);
                            copy(target, backupFile);
                            if (!hash(backupFile).equals(origSha)) {
                                backupFile.delete();
                                throw new IOException("备份游戏原版资源时校验失败：" + shortBundleRel(item.rel));
                            }
                            existedBefore = true;
                            newlyCreatedBackup = backupFile;
                            rollbackFile = backupFile;
                        } else {
                            existedBefore = false;
                            backupName = "";
                            origSha = "";
                        }

                        if (!targetExistedNow) {
                            File parent = target.getParentFile();
                            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                                throw new IOException(uncachedBundleWriteHint(item.rel));
                            }
                        }
                        try {
                            // Overwrite existing inode in-place to preserve game UID ownership & SELinux label.
                            copy(item.stagedFile, target);
                        } catch (IOException writeErr) {
                            String msg = String.valueOf(writeErr.getMessage());
                            if (!targetExistedNow && (msg.contains("Permission denied") || msg.contains("EACCES") || msg.contains("Operation not permitted"))) {
                                throw new IOException(uncachedBundleWriteHint(item.rel), writeErr);
                            }
                            throw writeErr;
                        }
                        appliedRollbacks.add(new AppliedBundleRollback(target, rollbackFile, targetExistedNow, newlyCreatedBackup));
                        if (!hash(target).equals(item.sha256)) {
                            throw new IOException("写入后资源 SHA-256 校验未通过：" + shortBundleRel(item.rel));
                        }
                        newBundleRecords.add(new ModBundleRecord(item.rel, item.sha256, item.size, backupName, origSha, existedBefore));
                    }
                } catch (Exception applyErr) {
                    for (int i = appliedRollbacks.size() - 1; i >= 0; i--) {
                        AppliedBundleRollback rb = appliedRollbacks.get(i);
                        try {
                            if (rb.existedBeforeWrite && rb.rollbackFile != null && rb.rollbackFile.isFile()) {
                                copy(rb.rollbackFile, rb.target);
                            } else if (!rb.existedBeforeWrite && rb.target.isFile()) {
                                rb.target.delete();
                            }
                        } catch (Exception ignored) { }
                        if (rb.newlyCreatedBackup != null && rb.newlyCreatedBackup.isFile()) {
                            rb.newlyCreatedBackup.delete();
                        }
                    }
                    throw applyErr;
                }
            }

            // Restore any bundles owned by previous version of this mod that are no longer in the new archive
            if (!prevBundles.isEmpty()) {
                Set<String> newRels = new LinkedHashSet<>();
                for (ModBundleRecord r : newBundleRecords) newRels.add(r.rel);
                for (ModBundleRecord oldBr : prevBundles.values()) {
                    if (newRels.contains(oldBr.rel)) continue;
                    restoreSingleBundleRecord(filesRoot, canonFilesRoot, modBackupDir, oldBr);
                }
                if (newBundleRecords.isEmpty() && modBackupDir.isDirectory()) {
                    deleteDirQuietly(modBackupDir);
                }
            }

            // Extract modimg/*.png entries if present
            File modImgDir = new File(filesRoot, "modimg");
            List<String> installedModImgs = new ArrayList<>();
            boolean autoEnabledStatic = false;
            if (!modImgEntryNames.isEmpty()) {
                if (!modImgDir.isDirectory() && !modImgDir.mkdirs()) {
                    throw new IOException("无法创建游戏 modimg 目录：" + modImgDir.getAbsolutePath());
                }
                installedModImgs = extractModImgEntries(stagedZip, modImgDir, modImgEntryNames);
                autoEnabledStatic = ensureStaticPortraitsModuleEnabled(filesRoot);
            }

            // Clean up stale modimg files from previous version of this mod that are not kept by other mods
            if (!prevModImgs.isEmpty() && modImgDir.isDirectory()) {
                Set<String> newImgSet = new LinkedHashSet<>(installedModImgs);
                Set<String> keepByOthers = collectOtherModImgPaths(receiptsDir, existingReceiptFile);
                String canonModImg = modImgDir.getCanonicalPath() + File.separator;
                for (String oldRel : prevModImgs) {
                    if (newImgSet.contains(oldRel) || keepByOthers.contains(oldRel)) continue;
                    File oldFile = new File(modImgDir, oldRel).getCanonicalFile();
                    if (oldFile.getPath().startsWith(canonModImg) && oldFile.isFile()) {
                        oldFile.delete();
                    }
                }
            }

            String actualKind = !newBundleRecords.isEmpty() ? "bundle_mod" : "modimg";
            List<Map<String, Object>> bundleMaps = new ArrayList<>(newBundleRecords.size());
            for (ModBundleRecord r : newBundleRecords) {
                bundleMaps.add(r.toMap());
            }

            Map<String, Object> receipt = new LinkedHashMap<>();
            receipt.put("id", modId);
            receipt.put("name", MiniJson.stringField(metaMap, "name"));
            receipt.put("version", MiniJson.stringField(metaMap, "version"));
            receipt.put("sha256", expectedSha);
            receipt.put("installKind", actualKind);
            receipt.put("installedAt", System.currentTimeMillis());
            receipt.put("files", installedModImgs);
            receipt.put("bundleFiles", bundleMaps);
            receipt.put("modImgCount", installedModImgs.size());
            receipt.put("bundleCount", newBundleRecords.size());
            writeTextFileAtomic(existingReceiptFile, MiniJson.stringify(receipt));

            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("ok", Boolean.TRUE);
            resp.put("modId", modId);
            resp.put("installKind", actualKind);
            resp.put("fileCount", installedModImgs.size() + newBundleRecords.size());
            resp.put("modImgCount", installedModImgs.size());
            resp.put("bundleCount", newBundleRecords.size());
            resp.put("skippedDesktopBundles", skippedDesktopBundles);
            resp.put("autoEnabledStaticPortraits", autoEnabledStatic);
            resp.put("gameRunning", gameRunning);
            resp.put("modImgDir", modImgDir.getAbsolutePath());
            return MiniJson.stringify(resp);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        } finally {
            if (stagingDir != null) deleteDirQuietly(stagingDir);
        }
    }

    String listInstalledMods(String packageName) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            return listInstalledModsForRoot(GamePackageCatalog.filesRoot(pkg), GamePackageCatalog.backupRoot(pkg));
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String listInstalledModsForRoot(File filesRoot, File backups) {
        try {
            File modImgDir = new File(filesRoot, "modimg");
            File pluginsDir = new File(filesRoot, "xingshu/plugins");
            File skinsDir = new File(filesRoot, "xingshu/skins");
            File receiptsDir = new File(backups, "mods");

            List<Map<String, Object>> mods = new ArrayList<>();
            int totalBundleCount = 0;
            if (receiptsDir.isDirectory()) {
                File[] entries = receiptsDir.listFiles();
                if (entries != null) {
                    Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                    for (File f : entries) {
                        if (!f.isFile() || !f.getName().endsWith(".json")) continue;
                        try {
                            Map<String, Object> rec = MiniJson.parseObject(readUtf8File(f, 2 * 1024 * 1024));
                            String modId = MiniJson.stringField(rec, "id");
                            if (!AndroidWorkshopClient.isSafeModId(modId)) continue;
                            String kind = MiniJson.stringField(rec, "installKind");
                            boolean isXspkg = "xspkg".equalsIgnoreCase(kind);
                            boolean isPluginMod = "plugin_mod".equalsIgnoreCase(kind);
                            boolean isSkinPack = "skin_pack".equalsIgnoreCase(kind);
                            List<ModBundleRecord> bundleRecs = (isXspkg || isPluginMod || isSkinPack) ? Collections.emptyList() : parseReceiptBundleRecords(rec);
                            boolean isBundleMod = !isXspkg && !isPluginMod && !isSkinPack && ("bundle_mod".equalsIgnoreCase(kind) || !bundleRecs.isEmpty());

                            int modImgDeclared = 0;
                            int modImgPresent = 0;
                            int pluginDllCount = (int) MiniJson.longField(rec, "pluginCount", 0L);
                            Object rawFiles = rec.get("files");
                            if (rawFiles instanceof List<?>) {
                                int scannedDlls = 0;
                                for (Object rf : (List<?>) rawFiles) {
                                    if (rf == null) continue;
                                    modImgDeclared++;
                                    String rel = String.valueOf(rf).replace('\\', '/');
                                    if (isXspkg) {
                                        if (isSafeXspkgTarget(rel) && new File(filesRoot, rel).isFile()) {
                                            modImgPresent++;
                                        }
                                    } else if (isPluginMod) {
                                        String safePlug = sanitizePluginRelative(rel);
                                        if (safePlug != null) {
                                            if (safePlug.toLowerCase(Locale.ROOT).endsWith(".dll")) scannedDlls++;
                                            if (new File(pluginsDir, safePlug).isFile()) {
                                                modImgPresent++;
                                            }
                                        }
                                    } else if (isSkinPack) {
                                        String safeSkin = sanitizeSkinPackRelative(rel);
                                        if (safeSkin != null && new File(skinsDir, safeSkin).isFile()) {
                                            modImgPresent++;
                                        }
                                    } else {
                                        String safeMod = sanitizeModImgRelative(rel);
                                        if (safeMod != null && new File(modImgDir, safeMod).isFile()) {
                                            modImgPresent++;
                                        }
                                    }
                                }
                                if (isPluginMod && pluginDllCount <= 0) {
                                    pluginDllCount = scannedDlls;
                                }
                            }

                            int bundleDeclared = bundleRecs.size();
                            int bundlePresent = 0;
                            for (ModBundleRecord br : bundleRecs) {
                                File bf = new File(filesRoot, br.rel);
                                if (bf.isFile() && (br.size <= 0L || bf.length() == br.size)) {
                                    bundlePresent++;
                                }
                            }
                            totalBundleCount += bundlePresent;

                            Map<String, Object> summary = new LinkedHashMap<>();
                            summary.put("id", modId);
                            summary.put("name", MiniJson.stringField(rec, "name"));
                            summary.put("version", MiniJson.stringField(rec, "version"));
                            summary.put("sha256", MiniJson.stringField(rec, "sha256"));
                            summary.put("installKind", isXspkg ? "xspkg" : (isPluginMod ? "plugin_mod" : (isSkinPack ? "skin_pack" : (isBundleMod ? "bundle_mod" : "modimg"))));
                            summary.put("declaredCount", modImgDeclared + bundleDeclared);
                            summary.put("presentCount", modImgPresent + bundlePresent);
                            summary.put("modImgCount", (isXspkg || isPluginMod || isSkinPack) ? 0 : modImgDeclared);
                            summary.put("bundleCount", bundleDeclared);
                            summary.put("pluginCount", isPluginMod ? pluginDllCount : 0);
                            mods.add(summary);
                        } catch (Exception ignored) { }
                    }
                }
            }

            File disabledDir = new File(filesRoot, ".xingshu-mods/disabled-modules");
            // Self-heal POSIX permissions on xingshu/plugins and .module files (fixes Android 17 / Root umask issues).
            healPluginsDirectoryPermissions(pluginsDir, filesRoot);
            Map<String, String> officialModules = scanOfficialModulesStatus(pluginsDir, disabledDir);
            File apcFile = new File(filesRoot, "Temp/bootstrap.apc");
            boolean apcEnabled = NativeAntiCensorCodec.readEnabled(apcFile);
            int fuiState = NativeSettingFuiPatcher.inspectInFilesRoot(filesRoot);
            boolean nativeAntiCensor = apcEnabled && (fuiState == NativeSettingFuiPatcher.STATE_NONE || fuiState == NativeSettingFuiPatcher.STATE_VISIBLE);
            if (nativeAntiCensor) {
                officialModules.put(NATIVE_ANTI_CENSOR_ID, "enabled");
            }

            int totalPng = countPngFiles(modImgDir);
            int activeModules = countModuleFiles(pluginsDir) + (nativeAntiCensor ? 1 : 0);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", Boolean.TRUE);
            out.put("mods", mods);
            out.put("officialModules", officialModules);
            out.put("nativeAntiCensor", nativeAntiCensor);
            out.put("nativeAntiCensorFileExists", apcFile.isFile());
            out.put("totalPngCount", totalPng);
            out.put("totalBundleCount", totalBundleCount);
            out.put("activeModuleCount", activeModules);
            out.put("modImgDir", modImgDir.getAbsolutePath());
            return MiniJson.stringify(out);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String removeModPack(String packageName, String modId) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (!AndroidWorkshopClient.isSafeModId(modId)) throw new IllegalArgumentException("模组标识无效");
            File backups = GamePackageCatalog.backupRoot(pkg);
            if (!backups.isDirectory() && !backups.mkdirs()) throw new IOException("无法访问备份目录");
            try (RandomAccessFile lockFile = new RandomAccessFile(new File(backups, "install.lock"), "rw");
                 FileLock ignored = lockFile.getChannel().lock()) {
                return removeModPackForRoot(GamePackageCatalog.filesRoot(pkg), backups, running(pkg), modId);
            }
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String removeModPackForRoot(File filesRoot, File backups, boolean gameRunning, String modId) {
        try {
            if (!AndroidWorkshopClient.isSafeModId(modId)) throw new IllegalArgumentException("模组标识无效");
            File modImgDir = new File(filesRoot, "modimg");
            File receiptsDir = new File(backups, "mods");
            File targetReceipt = new File(receiptsDir, modId + ".json");
            if (!targetReceipt.isFile()) {
                return MiniJson.stringify(Collections.singletonMap("error", "未找到该模组的安装记录"));
            }

            Map<String, Object> rec = MiniJson.parseObject(readUtf8File(targetReceipt, 2 * 1024 * 1024));
            String kind = MiniJson.stringField(rec, "installKind");
            boolean isXspkg = "xspkg".equalsIgnoreCase(kind);
            boolean isPluginMod = "plugin_mod".equalsIgnoreCase(kind);
            boolean isSkinPack = "skin_pack".equalsIgnoreCase(kind);
            List<ModBundleRecord> bundleRecs = (isXspkg || isPluginMod || isSkinPack) ? Collections.emptyList() : parseReceiptBundleRecords(rec);
            if (!bundleRecs.isEmpty() && gameRunning) {
                throw new IOException("游戏仍在运行，请先彻底退出游戏后再卸载含模型/动画的整合包。");
            }
            if (isPluginMod && gameRunning) {
                throw new IOException("游戏仍在运行，请先彻底退出游戏后再卸载外部插件。");
            }

            // Restore replaced AssetBundles back to exact vanilla backups (preserving inode!)
            int restoredBundles = 0;
            int removedBundles = 0;
            int missingBackups = 0;
            File modBackupDir = new File(new File(backups, "mod-backups"), modId);
            if (!bundleRecs.isEmpty() && filesRoot.isDirectory()) {
                String canonFilesRoot = filesRoot.getCanonicalPath() + File.separator;
                for (ModBundleRecord br : bundleRecs) {
                    int status = restoreSingleBundleRecord(filesRoot, canonFilesRoot, modBackupDir, br);
                    if (status == 1) restoredBundles++;
                    else if (status == 2) removedBundles++;
                    else if (status == -1) missingBackups++;
                }
            }
            if (modBackupDir.isDirectory()) {
                deleteDirQuietly(modBackupDir);
            }

            Set<String> keepByOthers = new LinkedHashSet<>();
            File[] all = receiptsDir.listFiles();
            if (all != null) {
                for (File other : all) {
                    if (!other.isFile() || !other.getName().endsWith(".json") || other.equals(targetReceipt)) continue;
                    try {
                        Map<String, Object> oRec = MiniJson.parseObject(readUtf8File(other, 2 * 1024 * 1024));
                        String oKind = MiniJson.stringField(oRec, "installKind");
                        boolean oXspkg = "xspkg".equalsIgnoreCase(oKind);
                        boolean oPlugin = "plugin_mod".equalsIgnoreCase(oKind);
                        boolean oSkin = "skin_pack".equalsIgnoreCase(oKind);
                        if (oXspkg != isXspkg || oPlugin != isPluginMod || oSkin != isSkinPack) continue;
                        Object oFiles = oRec.get("files");
                        if (oFiles instanceof List<?>) {
                            for (Object rf : (List<?>) oFiles) {
                                String raw = rf == null ? "" : String.valueOf(rf).replace('\\', '/');
                                String safe = isXspkg
                                    ? (isSafeXspkgTarget(raw) ? raw : null)
                                    : (isPluginMod ? sanitizePluginRelative(raw)
                                        : (isSkinPack ? sanitizeSkinPackRelative(raw) : sanitizeModImgRelative(raw)));
                                if (safe != null) keepByOthers.add((isPluginMod || isSkinPack) ? safe.toLowerCase(Locale.ROOT) : safe);
                            }
                        }
                    } catch (Exception ignoredEx) { }
                }
            }

            Object rawFiles = rec.get("files");
            int removed = 0;
            File pluginsDir = new File(filesRoot, "xingshu/plugins");
            File skinsDir = new File(filesRoot, "xingshu/skins");
            File baseDir = isXspkg ? filesRoot : (isPluginMod ? pluginsDir : (isSkinPack ? skinsDir : modImgDir));
            if (rawFiles instanceof List<?> && baseDir.isDirectory()) {
                String canonRoot = baseDir.getCanonicalPath() + File.separator;
                for (Object rf : (List<?>) rawFiles) {
                    String raw = rf == null ? "" : String.valueOf(rf).replace('\\', '/');
                    String safe = isXspkg
                        ? (isSafeXspkgTarget(raw) ? raw : null)
                        : (isPluginMod ? sanitizePluginRelative(raw)
                            : (isSkinPack ? sanitizeSkinPackRelative(raw) : sanitizeModImgRelative(raw)));
                    String keepKey = (safe != null && (isPluginMod || isSkinPack)) ? safe.toLowerCase(Locale.ROOT) : safe;
                    if (safe == null || keepByOthers.contains(keepKey)) continue;
                    File disk = new File(baseDir, safe).getCanonicalFile();
                    if (disk.getPath().startsWith(canonRoot)) {
                        if (disk.isFile() && disk.delete()) {
                            removed++;
                        }
                        if (isPluginMod) {
                            if (safe.toLowerCase(Locale.ROOT).endsWith(".dll")) {
                                File dis = new File(disk.getPath() + ".disabled");
                                if (dis.isFile()) dis.delete();
                            }
                            pruneEmptyDirsUpTo(disk.getParentFile(), pluginsDir);
                        } else if (isSkinPack) {
                            pruneEmptyDirsUpTo(disk.getParentFile(), skinsDir);
                        }
                    }
                }
            }
            targetReceipt.delete();

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", Boolean.TRUE);
            out.put("modId", modId);
            out.put("installKind", isXspkg ? "xspkg" : (isPluginMod ? "plugin_mod" : (isSkinPack ? "skin_pack" : (!bundleRecs.isEmpty() ? "bundle_mod" : "modimg"))));
            out.put("removedFiles", removed);
            out.put("restoredBundles", restoredBundles);
            out.put("removedBundles", removedBundles);
            out.put("missingBackups", missingBackups);
            return MiniJson.stringify(out);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    static final Set<String> RETIRED_OFFICIAL_MODULE_IDS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "monster-targeting",
            "monster-cooldown",
            "battle-card-points",
            "card-points",
            "quick-thanks",
            "avatar-praise",
            "star-coin-shop",
            "settlement-capture",
            "settlement-screenshot",
            "custom-lobby-bg"
    )));

    static List<String> legacyAliasesForCanonical(String id) {
        if ("monster-action".equals(id)) {
            return Arrays.asList("monster-targeting", "monster-cooldown");
        }
        if ("defense-hint".equals(id)) {
            return Arrays.asList("battle-card-points", "card-points");
        }
        if ("auto-social".equals(id)) {
            return Arrays.asList("quick-thanks", "avatar-praise", "star-coin-shop", "settlement-capture", "settlement-screenshot");
        }
        if ("lazy-helper".equals(id)) {
            return Arrays.asList("star-coin-shop");
        }
        return Collections.emptyList();
    }

    static final String NATIVE_ANTI_CENSOR_ID = "original-artwork";
    /** Comma separated module ids as passed to app_process; the full catalog is already longer than 512 characters. */
    static final String MODULE_IDS_PATTERN = "[a-z0-9,-]{1,4096}";

    String setOfficialModules(String packageName, String moduleIdsCsv, boolean enable, boolean remove) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (moduleIdsCsv == null || moduleIdsCsv.trim().isEmpty()) {
                throw new IllegalArgumentException("请选择要操作的官方功能模块");
            }
            File backups = GamePackageCatalog.backupRoot(pkg);
            if (!backups.isDirectory() && !backups.mkdirs()) throw new IOException("无法访问备份目录");
            try (RandomAccessFile lockFile = new RandomAccessFile(new File(backups, "install.lock"), "rw");
                 FileLock ignored = lockFile.getChannel().lock()) {
                File filesRoot = GamePackageCatalog.filesRoot(pkg);
                File pluginsDir = new File(filesRoot, "xingshu/plugins");
                File disabledDir = new File(filesRoot, ".xingshu-mods/disabled-modules");
                File apcFile = new File(filesRoot, "Temp/bootstrap.apc");

                String trimmedCsv = moduleIdsCsv.trim().toLowerCase(Locale.ROOT);
                boolean wipeAll = remove && ("all".equals(trimmedCsv) || "*".equals(trimmedCsv));
                boolean purgeLegacyOnly = remove && "legacy".equals(trimmedCsv);

                boolean touchNative = false;
                StringBuilder pluginCsv = new StringBuilder();
                if (wipeAll) {
                    touchNative = true;
                    pluginCsv.append(trimmedCsv);
                } else if (purgeLegacyOnly) {
                    pluginCsv.append(trimmedCsv);
                } else {
                    for (String raw : moduleIdsCsv.split(",")) {
                        String clean = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
                        if (clean.isEmpty()) continue;
                        if (NATIVE_ANTI_CENSOR_ID.equals(clean)) {
                            touchNative = true;
                        } else {
                            if (pluginCsv.length() > 0) pluginCsv.append(',');
                            pluginCsv.append(clean);
                        }
                    }
                }

                // Only block while game is running when mutating native UnityFS / bootstrap.apc files.
                // Modular `.module` markers take effect on next game start (same as Desktop Hub).
                if (touchNative && running(pkg)) {
                    throw new IOException("游戏仍在运行，请先退出游戏再修改原版立绘反和谐设置。");
                }

                Map<String, Object> resultMap;
                if (pluginCsv.length() > 0) {
                    String pluginResp = applyOfficialModulesToDirs(pluginsDir, disabledDir, pluginCsv.toString(), enable, remove);
                    resultMap = MiniJson.parseObject(pluginResp);
                } else {
                    resultMap = new LinkedHashMap<>();
                    resultMap.put("ok", Boolean.TRUE);
                    resultMap.put("officialModules", scanOfficialModulesStatus(pluginsDir, disabledDir));
                    resultMap.put("activeModuleCount", countModuleFiles(pluginsDir));
                }

                @SuppressWarnings("unchecked")
                Map<String, Object> modsMap = resultMap.get("officialModules") instanceof Map<?, ?>
                    ? new LinkedHashMap<>((Map<String, Object>) resultMap.get("officialModules"))
                    : new LinkedHashMap<String, Object>(scanOfficialModulesStatus(pluginsDir, disabledDir));

                if (touchNative) {
                    boolean nextNative = enable && !remove;
                    boolean actualNativeEnabled;
                    if (!nextNative && wipeAll && !apcFile.isFile()) {
                        actualNativeEnabled = false;
                    } else {
                        actualNativeEnabled = NativeAntiCensorCodec.applyToFile(apcFile, nextNative);
                    }
                    NativeSettingFuiPatcher.syncInFilesRoot(filesRoot, backups, nextNative);
                    if (actualNativeEnabled) {
                        modsMap.put(NATIVE_ANTI_CENSOR_ID, "enabled");
                    } else {
                        modsMap.remove(NATIVE_ANTI_CENSOR_ID);
                    }
                    resultMap.put("nativeAntiCensor", actualNativeEnabled);
                    resultMap.put("nativeAntiCensorFileExists", apcFile.isFile());
                    long baseActive = MiniJson.longField(resultMap, "activeModuleCount", countModuleFiles(pluginsDir));
                    resultMap.put("activeModuleCount", baseActive + (actualNativeEnabled ? 1L : 0L));
                } else {
                    // Never scan hundreds of AssetBundles just to toggle a 30-byte `.module` marker.
                    resultMap.put("nativeAntiCensorUnchanged", Boolean.TRUE);
                }
                resultMap.put("officialModules", modsMap);
                return MiniJson.stringify(resultMap);
            }
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    static String applyOfficialModulesToDirs(
            File pluginsDir, File disabledDir, String moduleIdsCsv, boolean enable, boolean remove) throws IOException {
        if (moduleIdsCsv == null || moduleIdsCsv.trim().isEmpty()) {
            throw new IllegalArgumentException("请选择要操作的官方功能模块");
        }
        String trimmedCsv = moduleIdsCsv.trim().toLowerCase(Locale.ROOT);
        boolean wipeAll = remove && ("all".equals(trimmedCsv) || "*".equals(trimmedCsv));
        boolean purgeLegacyOnly = remove && "legacy".equals(trimmedCsv);

        List<String> ids = new ArrayList<>();
        if (!wipeAll && !purgeLegacyOnly) {
            for (String raw : moduleIdsCsv.split(",")) {
                String clean = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
                if (clean.isEmpty()) continue;
                if (!clean.matches("[a-z0-9-]{2,48}")) {
                    throw new IllegalArgumentException("包含无效的模块标识：" + clean);
                }
                if (!ids.contains(clean)) ids.add(clean);
            }
            if (ids.isEmpty()) {
                throw new IllegalArgumentException("未指定有效的功能模块");
            }
        }

        if (!remove) {
            if (enable && !pluginsDir.isDirectory() && !pluginsDir.mkdirs()) {
                throw new IOException("无法创建插件目录：" + pluginsDir.getAbsolutePath());
            }
            if (enable && pluginsDir.isDirectory()) {
                ensureWorldReadableDir(pluginsDir.getParentFile());
                ensureWorldReadableDir(pluginsDir);
            }
            if (!enable && !disabledDir.isDirectory() && !disabledDir.mkdirs()) {
                throw new IOException("无法创建停用缓存目录：" + disabledDir.getAbsolutePath());
            }
        }

        int changed = 0;
        if (wipeAll) {
            changed += deleteAllLauncherModuleFiles(pluginsDir);
            changed += deleteAllLauncherModuleFiles(disabledDir);
        } else if (purgeLegacyOnly) {
            for (String retiredId : RETIRED_OFFICIAL_MODULE_IDS) {
                changed += deleteModuleDescriptor(pluginsDir, disabledDir, retiredId);
            }
        } else {
            for (String id : ids) {
                String fileName = "xingshu.launcher." + id + ".module";
                File activeFile = new File(pluginsDir, fileName);
                File disabledFile = new File(disabledDir, fileName);
                String expectedContent = "xingshu-module-v1:" + id + "\n";

                if (remove) {
                    if (activeFile.isFile() && activeFile.delete()) changed++;
                    if (disabledFile.isFile() && disabledFile.delete()) changed++;
                } else if (enable) {
                    boolean needsWrite = !activeFile.isFile()
                        || !expectedContent.equals(safeReadSmallUtf8(activeFile));
                    if (needsWrite) {
                        writeTextFileAtomic(activeFile, expectedContent);
                        changed++;
                    } else {
                        ensureWorldReadableWritableFile(activeFile);
                    }
                    if (disabledFile.isFile()) {
                        disabledFile.delete();
                    }
                } else {
                    boolean needsWrite = !disabledFile.isFile()
                        || !expectedContent.equals(safeReadSmallUtf8(disabledFile));
                    if (needsWrite) {
                        writeTextFileAtomic(disabledFile, expectedContent);
                        changed++;
                    }
                    if (activeFile.isFile()) {
                        activeFile.delete();
                        if (!needsWrite) changed++;
                    }
                }
                for (String legacyId : legacyAliasesForCanonical(id)) {
                    changed += deleteModuleDescriptor(pluginsDir, disabledDir, legacyId);
                }
            }
            if (enable && ids.size() >= 10) {
                for (String retiredId : RETIRED_OFFICIAL_MODULE_IDS) {
                    changed += deleteModuleDescriptor(pluginsDir, disabledDir, retiredId);
                }
            }
        }

        Map<String, String> statusMap = scanOfficialModulesStatus(pluginsDir, disabledDir);
        List<String> enabledIds = new ArrayList<>();
        List<String> disabledIds = new ArrayList<>();
        for (Map.Entry<String, String> entry : statusMap.entrySet()) {
            if ("enabled".equals(entry.getValue())) enabledIds.add(entry.getKey());
            else disabledIds.add(entry.getKey());
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", Boolean.TRUE);
        out.put("changedCount", changed);
        out.put("activeModuleCount", countModuleFiles(pluginsDir));
        out.put("officialModules", statusMap);
        out.put("enabledIds", enabledIds);
        out.put("disabledIds", disabledIds);
        return MiniJson.stringify(out);
    }

    private static int deleteModuleDescriptor(File pluginsDir, File disabledDir, String id) {
        int deleted = 0;
        String fileName = "xingshu.launcher." + id + ".module";
        File a = new File(pluginsDir, fileName);
        if (a.isFile() && a.delete()) deleted++;
        File d = new File(disabledDir, fileName);
        if (d.isFile() && d.delete()) deleted++;
        return deleted;
    }

    private static int deleteAllLauncherModuleFiles(File dir) {
        if (dir == null || !dir.isDirectory()) return 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int deleted = 0;
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            if (name.startsWith("xingshu.launcher.") && name.endsWith(".module") && f.delete()) {
                deleted++;
            }
        }
        return deleted;
    }

    private static String safeReadSmallUtf8(File file) {
        try {
            if (!file.isFile() || file.length() > 4096) return "";
            return readUtf8File(file, 4096);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String normalizeModuleMarkerText(String raw) {
        if (raw == null) return "";
        String s = raw;
        if (!s.isEmpty() && s.charAt(0) == '\uFEFF') {
            s = s.substring(1);
        }
        return s.trim();
    }

    private static boolean hasValidModuleMarker(File file, String id) {
        if (file == null || !file.isFile() || id == null || id.isEmpty()) return false;
        return ("xingshu-module-v1:" + id).equals(normalizeModuleMarkerText(safeReadSmallUtf8(file)));
    }

    static Map<String, String> scanOfficialModulesStatus(File pluginsDir, File disabledDir) {
        Map<String, String> status = new LinkedHashMap<>();
        collectModuleDir(disabledDir, "disabled", status);
        collectModuleDir(pluginsDir, "enabled", status);
        return status;
    }

    private static void collectModuleDir(File dir, String state, Map<String, String> out) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        String prefix = "xingshu.launcher.";
        String suffix = ".module";
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            if (name.startsWith(prefix) && name.endsWith(suffix) && name.length() > prefix.length() + suffix.length()) {
                String id = name.substring(prefix.length(), name.length() - suffix.length());
                if (id.matches("[a-z0-9-]{2,48}") && hasValidModuleMarker(f, id)) {
                    out.put(id, state);
                }
            }
        }
    }

    static boolean isSafeXspkgTarget(String target) {
        if (target == null || target.isEmpty()) return false;
        String norm = target.replace('\\', '/');
        return XSPKG_MODULE_TARGET_PATTERN.matcher(norm).matches();
    }

    private static boolean hasXspkgManifest(File zipFile) {
        try (ZipFile zip = openModZip(zipFile)) {
            return zip.getEntry("manifest.json") != null;
        } catch (Exception ignored) {
            return false;
        }
    }

    static boolean ensureStaticPortraitsModuleEnabled(File filesRoot) {
        try {
            File target = new File(filesRoot, "xingshu/plugins/xingshu.launcher.static-portraits.module");
            if (target.isFile() && hasValidModuleMarker(target, "static-portraits")) {
                ensureWorldReadableTreeUpTo(target.getParentFile(), filesRoot);
                ensureWorldReadableWritableFile(target);
                return false;
            }
            File dir = target.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            ensureWorldReadableTreeUpTo(dir, filesRoot);
            writeTextFileAtomic(target, "xingshu-module-v1:static-portraits\n");
            ensureWorldReadableWritableFile(target);
            File disabled = new File(filesRoot, ".xingshu-mods/disabled-modules/xingshu.launcher.static-portraits.module");
            if (disabled.isFile()) {
                disabled.delete();
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Verifies manifest.json inside an official .xspkg optimization archive (schemaVersion, target allowlist,
     * declared file size, and SHA-256 digest) and atomically writes validated .module descriptors to filesRoot.
     */
    static List<String> installXspkgArchive(File xspkgFile, File filesRoot) throws Exception {
        if (!filesRoot.isDirectory() && !filesRoot.mkdirs()) {
            throw new IOException("无法创建游戏数据根目录：" + filesRoot.getAbsolutePath());
        }
        String canonPluginsRoot = new File(filesRoot, "xingshu/plugins").getCanonicalPath() + File.separator;
        List<String> writtenTargets = new ArrayList<>();
        try (ZipFile zip = openModZip(xspkgFile)) {
            ZipEntry manifestEntry = zip.getEntry("manifest.json");
            if (manifestEntry == null || manifestEntry.isDirectory()) {
                throw new IOException(".xspkg 缺少 manifest.json");
            }
            byte[] manifestBytes = readZipEntryBounded(zip, manifestEntry, 256 * 1024);
            Map<String, Object> manifest = MiniJson.parseObject(new String(manifestBytes, StandardCharsets.UTF_8));
            if (MiniJson.longField(manifest, "schemaVersion", 0L) != 1L) {
                throw new IOException("不支持的 .xspkg 清单版本");
            }
            Object rawFiles = manifest.get("files");
            if (!(rawFiles instanceof List<?>) || ((List<?>) rawFiles).isEmpty()) {
                throw new IOException(".xspkg 清单缺少 files 条目");
            }
            List<?> filesList = (List<?>) rawFiles;
            if (filesList.size() > 32) {
                throw new IOException(".xspkg 包含文件数过多");
            }
            for (Object obj : filesList) {
                if (!(obj instanceof Map<?, ?>)) throw new IOException(".xspkg files 条目格式无效");
                @SuppressWarnings("unchecked")
                Map<String, Object> entry = (Map<String, Object>) obj;
                String srcRel = MiniJson.stringField(entry, "source").replace('\\', '/').replaceFirst("^\\./", "");
                String targetRel = MiniJson.stringField(entry, "target").replace('\\', '/');
                String sha = MiniJson.stringField(entry, "sha256").toLowerCase(Locale.ROOT);
                long declaredSize = MiniJson.longField(entry, "size", 0L);

                if (srcRel.isEmpty() || srcRel.contains("..") || srcRel.startsWith("/")) {
                    throw new SecurityException("非法的 .xspkg source 路径：" + srcRel);
                }
                if (!isSafeXspkgTarget(targetRel)) {
                    throw new SecurityException("非法的 .xspkg 目标路径（仅允许官方模块白名单）：" + targetRel);
                }
                if (!PayloadDownloadManager.isValidSha256(sha)) {
                    throw new IOException(".xspkg 缺少有效的目标 SHA-256");
                }
                if (declaredSize <= 0L || declaredSize > 16384L) {
                    throw new IOException(".xspkg 文件声明大小超出限制：" + declaredSize);
                }

                ZipEntry payloadEntry = zip.getEntry(srcRel);
                if (payloadEntry == null || payloadEntry.isDirectory()) {
                    throw new IOException(".xspkg 缺少源载荷：" + srcRel);
                }
                byte[] payloadBytes = readZipEntryBounded(zip, payloadEntry, 16384);
                if (payloadBytes.length != declaredSize) {
                    throw new IOException(".xspkg 文件实际大小与清单不符");
                }
                String actualSha = PayloadDownloadManager.hex(MessageDigest.getInstance("SHA-256").digest(payloadBytes));
                if (!sha.equals(actualSha)) {
                    throw new SecurityException(".xspkg 载荷 SHA-256 校验未通过");
                }

                File outFile = new File(filesRoot, targetRel).getCanonicalFile();
                if (!outFile.getPath().startsWith(canonPluginsRoot)) {
                    throw new SecurityException("目标路径越界：" + targetRel);
                }
                File parent = outFile.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IOException("无法创建插件目录：" + parent.getAbsolutePath());
                }
                ensureWorldReadableTreeUpTo(parent, filesRoot);
                writeBytesAtomic(outFile, payloadBytes);
                writtenTargets.add(targetRel);
            }
        }
        return writtenTargets;
    }

    private static byte[] readZipEntryBounded(ZipFile zip, ZipEntry entry, int maxBytes) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > maxBytes) throw new IOException("压缩包内条目超出安全大小上限");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    static int countModuleFiles(File pluginsDir) {
        if (pluginsDir == null || !pluginsDir.isDirectory()) return 0;
        File[] files = pluginsDir.listFiles();
        if (files == null) return 0;
        String prefix = "xingshu.launcher.";
        String suffix = ".module";
        int n = 0;
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName();
            if (!name.endsWith(suffix)) continue;
            if (name.startsWith(prefix) && name.length() > prefix.length() + suffix.length()) {
                String id = name.substring(prefix.length(), name.length() - suffix.length());
                if (id.matches("[a-z0-9-]{2,48}") && hasValidModuleMarker(f, id)) {
                    n++;
                }
            } else {
                n++;
            }
        }
        return n;
    }

    private static void writeBytesAtomic(File target, byte[] bytes) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(bytes);
            out.flush();
            try { out.getFD().sync(); } catch (IOException ignored) { }
        }
        if (target.exists()) target.delete();
        if (!tmp.renameTo(target)) {
            copy(tmp, target);
            tmp.delete();
        }
        ensureWorldReadableWritableFile(target);
    }

    static ZipFile openModZip(File zipFile) throws IOException {
        ZipFile utf8 = null;
        boolean needsGbk = false;
        try {
            utf8 = new ZipFile(zipFile, StandardCharsets.UTF_8);
            Enumeration<? extends ZipEntry> en = utf8.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.getName().indexOf('\uFFFD') >= 0) {
                    needsGbk = true;
                    break;
                }
            }
            if (!needsGbk) return utf8;
        } catch (ZipException | IllegalArgumentException malformed) {
            needsGbk = true;
        }
        if (utf8 != null) {
            try { utf8.close(); } catch (IOException ignored) { }
        }
        return new ZipFile(zipFile, Charset.forName("GBK"));
    }

    /**
     * Normalizes an archive entry name such as "PE手机端(星枢)/modimg/UT_Event_30002.png"
     * to a safe path relative to modimg/ ("UT_Event_30002.png"). Rejects Zip-Slip traversal,
     * macOS metadata, and entries outside a modimg/ directory.
     */
    static String sanitizeModImgEntry(String rawEntryName) {
        if (rawEntryName == null || rawEntryName.isEmpty()) return null;
        if (rawEntryName.indexOf('\0') >= 0 || rawEntryName.indexOf(':') >= 0
                || rawEntryName.indexOf('\r') >= 0 || rawEntryName.indexOf('\n') >= 0) {
            return null;
        }
        String norm = rawEntryName.replace('\\', '/');
        if (norm.endsWith("/")) return null;
        String[] parts = norm.split("/");
        int modimgIdx = -1;
        for (int i = 0; i < parts.length; i++) {
            String seg = parts[i];
            if (seg.equals("..") || "__MACOSX".equalsIgnoreCase(seg)) return null;
            if (seg.isEmpty() || seg.equals(".")) continue;
            if ("modimg".equalsIgnoreCase(seg)) {
                modimgIdx = i;
            }
        }
        if (modimgIdx < 0 || modimgIdx >= parts.length - 1) return null;
        StringBuilder rel = new StringBuilder();
        int count = 0;
        for (int i = modimgIdx + 1; i < parts.length; i++) {
            String seg = parts[i];
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..") || seg.startsWith("._")) return null;
            if (rel.length() > 0) rel.append('/');
            rel.append(seg);
            count++;
        }
        if (count == 0 || count > 4 || rel.length() > 200) return null;
        String res = rel.toString();
        if (!res.toLowerCase(Locale.ROOT).endsWith(".png")) return null;
        return res;
    }

    static String sanitizeModImgRootFallback(String rawEntryName) {
        if (rawEntryName == null || rawEntryName.isEmpty()) return null;
        if (rawEntryName.indexOf('\0') >= 0 || rawEntryName.indexOf(':') >= 0
                || rawEntryName.indexOf('\r') >= 0 || rawEntryName.indexOf('\n') >= 0) {
            return null;
        }
        String norm = rawEntryName.replace('\\', '/');
        if (norm.endsWith("/")) return null;
        String[] parts = norm.split("/");
        List<String> clean = new ArrayList<>();
        for (String seg : parts) {
            if (seg.equals("..") || "__MACOSX".equalsIgnoreCase(seg)) return null;
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.startsWith("._")) return null;
            clean.add(seg);
        }
        if (clean.isEmpty() || clean.size() > 2) return null;
        String leaf = clean.get(clean.size() - 1);
        if (!leaf.toLowerCase(Locale.ROOT).endsWith(".png") || leaf.length() > 160) return null;
        return leaf;
    }

    private static String sanitizeModImgRelative(String rel) {
        if (rel == null || rel.isEmpty() || rel.indexOf('\0') >= 0 || rel.indexOf(':') >= 0) return null;
        String norm = rel.replace('\\', '/');
        String[] parts = norm.split("/");
        if (parts.length == 0 || parts.length > 4) return null;
        for (String seg : parts) {
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..") || seg.startsWith("._")) return null;
        }
        return norm.toLowerCase(Locale.ROOT).endsWith(".png") ? norm : null;
    }

    static List<String> extractModPackArchive(File zipFile, File modImgDir) throws IOException {
        if (!modImgDir.isDirectory() && !modImgDir.mkdirs()) {
            throw new IOException("无法创建目标目录：" + modImgDir.getAbsolutePath());
        }
        String canonRoot = modImgDir.getCanonicalPath() + File.separator;
        List<String> extracted = new ArrayList<>();
        try (ZipFile zip = openModZip(zipFile)) {
            List<Map.Entry<ZipEntry, String>> chosen = new ArrayList<>();
            Enumeration<? extends ZipEntry> scan = zip.entries();
            int seen = 0;
            while (scan.hasMoreElements()) {
                seen++;
                if (seen > MAX_MOD_ENTRIES * 2) throw new IOException("压缩包内文件过多");
                ZipEntry entry = scan.nextElement();
                String rel = sanitizeModImgEntry(entry.getName());
                if (rel != null) {
                    chosen.add(new java.util.AbstractMap.SimpleEntry<>(entry, rel));
                }
            }
            if (chosen.isEmpty()) {
                Enumeration<? extends ZipEntry> fb = zip.entries();
                while (fb.hasMoreElements()) {
                    ZipEntry entry = fb.nextElement();
                    String rel = sanitizeModImgRootFallback(entry.getName());
                    if (rel != null) {
                        chosen.add(new java.util.AbstractMap.SimpleEntry<>(entry, rel));
                    }
                }
            }
            if (chosen.isEmpty()) {
                throw new IOException("压缩包中未检测到可用的 modimg/*.png 贴图");
            }
            if (chosen.size() > MAX_MOD_ENTRIES) {
                throw new IOException("Mod 贴图数量超出上限（" + MAX_MOD_ENTRIES + "）");
            }

            long totalBytes = 0L;
            byte[] buf = new byte[32768];
            for (Map.Entry<ZipEntry, String> item : chosen) {
                ZipEntry entry = item.getKey();
                String rel = item.getValue();
                File outFile = new File(modImgDir, rel).getCanonicalFile();
                if (!outFile.getPath().startsWith(canonRoot)) {
                    throw new SecurityException("拦截非法压缩包路径：" + entry.getName());
                }
                File parent = outFile.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IOException("无法创建子目录：" + parent.getAbsolutePath());
                }
                try (InputStream in = zip.getInputStream(entry);
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        totalBytes += n;
                        if (totalBytes > MAX_MOD_UNPACKED_BYTES) {
                            throw new IOException("Mod 解压总大小超出 256 MB 安全上限");
                        }
                        out.write(buf, 0, n);
                    }
                    out.flush();
                }
                ensureWorldReadableTreeUpTo(parent, modImgDir.getParentFile());
                ensureWorldReadableWritableFile(outFile);
                extracted.add(rel);
            }
        }
        return extracted;
    }

    /**
     * Identifies ZIP paths explicitly scoped to desktop/Windows distributions (e.g. "PC端(Steam直接覆盖)/...",
     * "StandaloneWindows64/...") so dual-platform community archives never overwrite Android bundles with PC data.
     */
    static boolean isDesktopOnlyBundleEntryPath(String rawEntryName) {
        if (rawEntryName == null || rawEntryName.isEmpty()) return false;
        String norm = rawEntryName.replace('\\', '/');
        String[] parts = norm.split("/");
        for (String seg : parts) {
            if (seg.isEmpty()) continue;
            String lower = seg.toLowerCase(Locale.ROOT);
            if ("standalonewindows64".equals(lower)
                    || "pc".equals(lower)
                    || "windows".equals(lower)
                    || lower.contains("pc端")
                    || lower.contains("pc版")
                    || lower.contains("电脑端")
                    || lower.contains("steam直接覆盖")) {
                return true;
            }
        }
        return false;
    }

    static boolean isDesktopStandaloneBundleEntry(String rawEntryName) {
        if (rawEntryName == null || rawEntryName.isEmpty()) return false;
        String norm = rawEntryName.replace('\\', '/');
        String[] parts = norm.split("/");
        for (String seg : parts) {
            if ("standalonewindows64".equalsIgnoreCase(seg)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Normalizes an Android Addressables cache bundle entry such as
     * {@code com.unity.addressables/AssetBundles/<32hex>/<32hex>/__data} or
     * {@code wrapper/AssetBundles/<32hex>/<32hex>/__data} to its canonical path relative to
     * {@code filesRoot}. Rejects traversal, macOS metadata, non-hex hashes, or non-__data leaves.
     */
    static String sanitizeAssetBundleEntry(String rawEntryName) {
        if (rawEntryName == null || rawEntryName.isEmpty()) return null;
        if (rawEntryName.indexOf('\0') >= 0 || rawEntryName.indexOf(':') >= 0
                || rawEntryName.indexOf('\r') >= 0 || rawEntryName.indexOf('\n') >= 0) {
            return null;
        }
        String norm = rawEntryName.replace('\\', '/');
        if (norm.endsWith("/")) return null;
        String[] parts = norm.split("/");
        List<String> clean = new ArrayList<>();
        for (String seg : parts) {
            if (seg.equals("..") || "__MACOSX".equalsIgnoreCase(seg) || seg.startsWith("._")) {
                return null;
            }
            if (seg.isEmpty() || seg.equals(".")) continue;
            clean.add(seg);
        }
        int abIdx = -1;
        for (int i = 0; i < clean.size(); i++) {
            if ("AssetBundles".equalsIgnoreCase(clean.get(i))) {
                abIdx = i;
            }
        }
        if (abIdx < 0 || abIdx + 3 != clean.size() - 1) return null;
        String group = clean.get(abIdx + 1);
        String hash = clean.get(abIdx + 2);
        String leaf = clean.get(abIdx + 3);
        if (!HEX32_PATTERN.matcher(group).matches() || !HEX32_PATTERN.matcher(hash).matches()) {
            return null;
        }
        if (!"__data".equals(leaf)) return null;
        return "com.unity.addressables/AssetBundles/"
            + group.toLowerCase(Locale.ROOT) + "/"
            + hash.toLowerCase(Locale.ROOT) + "/__data";
    }

    static void validateModUnityFsHeader(File file, String displayName) throws IOException {
        if (file == null || !file.isFile()) {
            throw new IOException("资源包不存在：" + displayName);
        }
        long len = file.length();
        if (len < 32L || len > MAX_SINGLE_MOD_BUNDLE_BYTES) {
            throw new IOException("资源包体积异常（" + displayName + "）");
        }
        byte[] head = new byte[8];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0;
            while (offset < head.length) {
                int n = in.read(head, offset, head.length - offset);
                if (n < 0) break;
                offset += n;
            }
            if (offset < head.length) {
                throw new IOException("资源包头部不完整：" + displayName);
            }
        }
        byte[] expected = new byte[] { 'U', 'n', 'i', 't', 'y', 'F', 'S', 0 };
        if (!Arrays.equals(head, expected)) {
            throw new IOException("资源包不是有效的 UnityFS 格式：" + displayName);
        }
    }

    private static List<String> extractModImgEntries(
            File zipFile,
            File modImgDir,
            List<Map.Entry<String, String>> entries) throws IOException {
        String canonRoot = modImgDir.getCanonicalPath() + File.separator;
        List<String> extracted = new ArrayList<>(entries.size());
        long totalBytes = 0L;
        byte[] buf = new byte[32768];
        try (ZipFile zip = openModZip(zipFile)) {
            for (Map.Entry<String, String> item : entries) {
                ZipEntry ze = zip.getEntry(item.getKey());
                if (ze == null || ze.isDirectory()) continue;
                String rel = item.getValue();
                File outFile = new File(modImgDir, rel).getCanonicalFile();
                if (!outFile.getPath().startsWith(canonRoot)) {
                    throw new SecurityException("拦截非法压缩包路径：" + item.getKey());
                }
                File parent = outFile.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IOException("无法创建子目录：" + parent.getAbsolutePath());
                }
                try (InputStream in = zip.getInputStream(ze);
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        totalBytes += n;
                        if (totalBytes > MAX_MOD_UNPACKED_BYTES) {
                            throw new IOException("Mod 解压总大小超出安全上限");
                        }
                        out.write(buf, 0, n);
                    }
                    out.flush();
                }
                ensureWorldReadableTreeUpTo(parent, modImgDir.getParentFile());
                ensureWorldReadableWritableFile(outFile);
                extracted.add(rel);
            }
        }
        return extracted;
    }

    private static Set<String> collectProtectedCoreBundleRels(File filesRoot, CoreRuntimeSpec spec) {
        Set<String> out = new LinkedHashSet<>();
        if (spec != null && spec.bundleRelativePath != null && !spec.bundleRelativePath.isEmpty()) {
            String norm = sanitizeAssetBundleEntry(spec.bundleRelativePath);
            if (norm != null) out.add(norm);
            if (filesRoot != null && spec.catalogRelativePath != null && !spec.catalogRelativePath.isEmpty()) {
                try {
                    File catalog = new File(filesRoot, spec.catalogRelativePath);
                    if (catalog.isFile()) {
                        String resolved = AddressablesCatalog.resolveManagedRuntimeRelativePath(
                            filesRoot, catalog, spec.bundleRelativePath);
                        String normResolved = sanitizeAssetBundleEntry(resolved);
                        if (normResolved != null) out.add(normResolved);
                    }
                } catch (Exception ignored) { }
            }
        }
        return out;
    }

    private static Set<String> collectProtectedCoreBundleGroups(Set<String> protectedRels) {
        Set<String> groups = new LinkedHashSet<>();
        // Known managed runtime assembly groups (never valid targets for community cosmetic mods)
        groups.add("4da1f23c112208b0f8df2a1327b4e4ce");
        for (String rel : protectedRels) {
            String g = extractBundleGroup(rel);
            if (!g.isEmpty()) groups.add(g);
        }
        return groups;
    }

    private static boolean isProtectedBundleRel(String rel, Set<String> protectedRels, Set<String> protectedGroups) {
        if (rel == null) return true;
        String lower = rel.toLowerCase(Locale.ROOT);
        if (protectedRels.contains(lower)) return true;
        String group = extractBundleGroup(lower);
        return !group.isEmpty() && protectedGroups.contains(group);
    }

    private static String extractBundleGroup(String canonicalRel) {
        if (canonicalRel == null) return "";
        String[] parts = canonicalRel.split("/");
        // com.unity.addressables / AssetBundles / <group> / <hash> / __data
        return parts.length == 5 ? parts[2].toLowerCase(Locale.ROOT) : "";
    }

    private static String bundleBackupFileName(String canonicalRel) {
        String[] parts = canonicalRel.split("/");
        if (parts.length == 5) {
            return parts[2].toLowerCase(Locale.ROOT) + "_" + parts[3].toLowerCase(Locale.ROOT) + ".__data";
        }
        return "bundle_" + Math.abs(canonicalRel.hashCode()) + ".__data";
    }

    private static String shortBundleRel(String canonicalRel) {
        String[] parts = canonicalRel.split("/");
        if (parts.length == 5) {
            return parts[2].substring(0, 8) + "/" + parts[3].substring(0, 8) + "/__data";
        }
        return canonicalRel;
    }

    private static String uncachedBundleWriteHint(String rel) {
        return "目标游戏资源尚未在本地缓存（" + shortBundleRel(rel)
            + "），当前无线调试模式禁止新建资源目录。请先进入游戏下载完整资源或查看一次该角色并彻底退出游戏后再试，或切换 Shizuku / Root 模式。";
    }

    @SuppressWarnings("unchecked")
    private static List<ModBundleRecord> parseReceiptBundleRecords(Map<String, Object> rec) {
        List<ModBundleRecord> out = new ArrayList<>();
        if (rec == null) return out;
        Object raw = rec.get("bundleFiles");
        if (!(raw instanceof List<?>)) return out;
        for (Object obj : (List<?>) raw) {
            if (obj instanceof Map<?, ?>) {
                ModBundleRecord br = ModBundleRecord.fromMap((Map<String, Object>) obj);
                if (br != null) out.add(br);
            }
        }
        return out;
    }

    private static Map<String, String> collectActiveBundleOwners(File receiptsDir, String excludeModId) {
        Map<String, String> owners = new LinkedHashMap<>();
        if (receiptsDir == null || !receiptsDir.isDirectory()) return owners;
        File[] files = receiptsDir.listFiles();
        if (files == null) return owners;
        for (File f : files) {
            if (!f.isFile() || !f.getName().endsWith(".json")) continue;
            try {
                Map<String, Object> rec = MiniJson.parseObject(readUtf8File(f, 2 * 1024 * 1024));
                String id = MiniJson.stringField(rec, "id");
                if (id.isEmpty() || id.equals(excludeModId)) continue;
                String name = MiniJson.stringField(rec, "name");
                String label = name.isEmpty() ? id : name;
                for (ModBundleRecord br : parseReceiptBundleRecords(rec)) {
                    owners.putIfAbsent(br.rel, label);
                }
            } catch (Exception ignored) { }
        }
        return owners;
    }

    private static Set<String> collectOtherModImgPaths(File receiptsDir, File excludeReceiptFile) {
        Set<String> keep = new LinkedHashSet<>();
        if (receiptsDir == null || !receiptsDir.isDirectory()) return keep;
        File[] files = receiptsDir.listFiles();
        if (files == null) return keep;
        for (File f : files) {
            if (!f.isFile() || !f.getName().endsWith(".json") || f.equals(excludeReceiptFile)) continue;
            try {
                Map<String, Object> rec = MiniJson.parseObject(readUtf8File(f, 2 * 1024 * 1024));
                String oKind = MiniJson.stringField(rec, "installKind");
                if ("xspkg".equalsIgnoreCase(oKind) || "plugin_mod".equalsIgnoreCase(oKind)) continue;
                Object rawFiles = rec.get("files");
                if (rawFiles instanceof List<?>) {
                    for (Object rf : (List<?>) rawFiles) {
                        String safe = sanitizeModImgRelative(rf == null ? "" : String.valueOf(rf).replace('\\', '/'));
                        if (safe != null) keep.add(safe);
                    }
                }
            } catch (Exception ignored) { }
        }
        return keep;
    }

    static boolean isReservedPluginDllName(String fileName) {
        if (fileName == null) return true;
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) return true;
        String stem = lower.endsWith(".dll") ? lower.substring(0, lower.length() - 4) : lower;
        for (String exact : RESERVED_PLUGIN_DLL_EXACT_STEMS) {
            if (stem.equals(exact)) return true;
        }
        for (String prefix : RESERVED_PLUGIN_DLL_PREFIXES) {
            String p = prefix.toLowerCase(Locale.ROOT);
            if (lower.startsWith(p) || stem.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    static String extractLowerExtension(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot >= fileName.length() - 1) return "";
        return fileName.substring(dot).toLowerCase(Locale.ROOT);
    }

    static String sanitizeSkinPackRelative(String rel) {
        if (rel == null || rel.isEmpty() || rel.length() > 240) return null;
        if (rel.indexOf('\0') >= 0 || rel.indexOf(':') >= 0
                || rel.indexOf('\r') >= 0 || rel.indexOf('\n') >= 0) {
            return null;
        }
        String norm = rel.replace('\\', '/');
        if (norm.startsWith("/") || norm.endsWith("/")) return null;
        String[] parts = norm.split("/");
        if (parts.length < 2 || parts.length > 6) return null;
        for (int i = 0; i < parts.length; i++) {
            String seg = parts[i];
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")
                    || seg.startsWith("._") || "__MACOSX".equalsIgnoreCase(seg)) {
                return null;
            }
            if (i == 0 && (seg.startsWith(".") || "xingshu".equalsIgnoreCase(seg))) {
                return null;
            }
        }
        String leaf = parts[parts.length - 1];
        String ext = extractLowerExtension(leaf);
        if (ext.isEmpty() || ".dll".equals(ext) || FORBIDDEN_PLUGIN_EXTS.contains(ext) || !ALLOWED_SKIN_PACK_EXTS.contains(ext)) {
            return null;
        }
        return String.join("/", parts);
    }

    static Map<String, String> collectSkinPackArchiveEntries(ZipFile zip, String modId) throws IOException {
        List<Map.Entry<String, List<String>>> allEntries = new ArrayList<>();
        List<List<String>> manifestDirs = new ArrayList<>();
        Enumeration<? extends ZipEntry> scan = zip.entries();
        int seen = 0;
        while (scan.hasMoreElements()) {
            seen++;
            if (seen > MAX_MOD_ENTRIES * 2) throw new IOException("压缩包内文件过多");
            ZipEntry entry = scan.nextElement();
            if (entry.isDirectory()) continue;
            String raw = entry.getName();
            if (raw != null && (raw.contains("..") || raw.indexOf('\0') >= 0 || raw.indexOf(':') >= 0)) {
                throw new SecurityException("拦截非法压缩包路径：" + raw);
            }
            List<String> segs = splitCleanZipSegments(raw);
            if (segs == null) continue;
            allEntries.add(new java.util.AbstractMap.SimpleEntry<>(raw, segs));
            String leaf = segs.get(segs.size() - 1).toLowerCase(Locale.ROOT);
            if ("skin.json".equals(leaf) || "content.json".equals(leaf)) {
                manifestDirs.add(segs.subList(0, segs.size() - 1));
            }
        }
        if (manifestDirs.isEmpty()) {
            return Collections.emptyMap();
        }

        // Prefer shortest manifest prefix (pack root containing skin.json / content.json)
        manifestDirs.sort((a, b) -> Integer.compare(a.size(), b.size()));
        List<String> rootPrefix = manifestDirs.get(0);

        String fallbackFolder = (modId == null ? "skin_pack" : modId).replaceAll("[^A-Za-z0-9._-]", "_");
        while (fallbackFolder.startsWith(".")) fallbackFolder = fallbackFolder.substring(1);
        if (fallbackFolder.isEmpty() || "xingshu".equalsIgnoreCase(fallbackFolder)) fallbackFolder = "skin_pack";

        String packFolder;
        if (rootPrefix.isEmpty()) {
            packFolder = fallbackFolder;
        } else {
            String candidate = rootPrefix.get(rootPrefix.size() - 1).replaceAll("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]", "_");
            while (candidate.startsWith(".")) candidate = candidate.substring(1);
            packFolder = (candidate.isEmpty() || "xingshu".equalsIgnoreCase(candidate) || "skins".equalsIgnoreCase(candidate))
                ? fallbackFolder : candidate;
        }

        Map<String, String> mapped = new LinkedHashMap<>();
        Set<String> seenLower = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> item : allEntries) {
            String raw = item.getKey();
            List<String> segs = item.getValue();
            if (segs.size() <= rootPrefix.size()) continue;
            boolean matchPrefix = true;
            for (int i = 0; i < rootPrefix.size(); i++) {
                if (!segs.get(i).equalsIgnoreCase(rootPrefix.get(i))) {
                    matchPrefix = false;
                    break;
                }
            }
            if (!matchPrefix) continue;

            List<String> relSegs = new ArrayList<>(1 + (segs.size() - rootPrefix.size()));
            relSegs.add(packFolder);
            relSegs.addAll(segs.subList(rootPrefix.size(), segs.size()));

            String leaf = relSegs.get(relSegs.size() - 1);
            String ext = extractLowerExtension(leaf);
            if (".dll".equals(ext) || FORBIDDEN_PLUGIN_EXTS.contains(ext)) {
                throw new SecurityException("安全拦截：精细皮肤包禁止包含可执行程序或原生库（" + leaf + "）");
            }
            if (!ALLOWED_SKIN_PACK_EXTS.contains(ext)) {
                continue;
            }
            String rel = sanitizeSkinPackRelative(String.join("/", relSegs));
            if (rel == null) {
                throw new SecurityException("皮肤文件路径不符合安全规范：" + raw);
            }
            if (!seenLower.add(rel.toLowerCase(Locale.ROOT))) {
                throw new IOException("皮肤压缩包内包含重复的目标文件：" + rel);
            }
            mapped.put(rel, raw);
            if (mapped.size() > MAX_SKIN_PACK_ENTRIES) {
                throw new IOException("精细皮肤包内文件数超出上限（" + MAX_SKIN_PACK_ENTRIES + "）");
            }
        }
        return mapped;
    }

    private static Map<String, String> collectActiveSkinPackOwners(File receiptsDir, String excludeModId) {
        Map<String, String> owners = new LinkedHashMap<>();
        if (receiptsDir == null || !receiptsDir.isDirectory()) return owners;
        File[] files = receiptsDir.listFiles();
        if (files == null) return owners;
        for (File f : files) {
            if (!f.isFile() || !f.getName().endsWith(".json")) continue;
            try {
                Map<String, Object> rec = MiniJson.parseObject(readUtf8File(f, 2 * 1024 * 1024));
                String id = MiniJson.stringField(rec, "id");
                if (id.isEmpty() || id.equals(excludeModId)) continue;
                if (!"skin_pack".equalsIgnoreCase(MiniJson.stringField(rec, "installKind"))) continue;
                String name = MiniJson.stringField(rec, "name");
                String label = name.isEmpty() ? id : name;
                Object rawFiles = rec.get("files");
                if (rawFiles instanceof List<?>) {
                    for (Object rf : (List<?>) rawFiles) {
                        String safe = sanitizeSkinPackRelative(rf == null ? "" : String.valueOf(rf).replace('\\', '/'));
                        if (safe != null) owners.putIfAbsent(safe.toLowerCase(Locale.ROOT), label);
                    }
                }
            } catch (Exception ignored) { }
        }
        return owners;
    }

    static String sanitizePluginRelative(String rel) {
        if (rel == null || rel.isEmpty() || rel.length() > 200) return null;
        if (rel.indexOf('\0') >= 0 || rel.indexOf(':') >= 0
                || rel.indexOf('\r') >= 0 || rel.indexOf('\n') >= 0) {
            return null;
        }
        String norm = rel.replace('\\', '/');
        if (norm.startsWith("/") || norm.endsWith("/")) return null;
        String[] parts = norm.split("/");
        if (parts.length < 2 || parts.length > 4) return null;
        for (int i = 0; i < parts.length; i++) {
            String seg = parts[i];
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")
                    || seg.startsWith("._") || "__MACOSX".equalsIgnoreCase(seg)) {
                return null;
            }
            if (i == 0 && (seg.startsWith(".") || "xingshu".equalsIgnoreCase(seg)
                    || "disabled-modules".equalsIgnoreCase(seg))) {
                return null;
            }
        }
        String leaf = parts[parts.length - 1];
        String ext = extractLowerExtension(leaf);
        if (ext.isEmpty() || FORBIDDEN_PLUGIN_EXTS.contains(ext) || !ALLOWED_PLUGIN_EXTS.contains(ext)) {
            return null;
        }
        if (".dll".equals(ext)) {
            // XingShuPluginEngine.CollectCandidateDlls loads xingshu/plugins/*.dll and xingshu/plugins/*/*.dll
            if (parts.length != 2 || isReservedPluginDllName(leaf)) {
                return null;
            }
        }
        return String.join("/", parts);
    }

    private static List<String> splitCleanZipSegments(String rawName) {
        if (rawName == null || rawName.isEmpty()) return null;
        if (rawName.indexOf('\0') >= 0 || rawName.indexOf(':') >= 0
                || rawName.indexOf('\r') >= 0 || rawName.indexOf('\n') >= 0) {
            return null;
        }
        String norm = rawName.replace('\\', '/');
        if (norm.endsWith("/")) return null;
        String[] rawParts = norm.split("/");
        List<String> segs = new ArrayList<>(rawParts.length);
        for (String seg : rawParts) {
            if (seg.equals("..") || "__MACOSX".equalsIgnoreCase(seg) || seg.startsWith("._")) {
                return null;
            }
            if (seg.isEmpty() || seg.equals(".")) continue;
            segs.add(seg);
        }
        return segs.isEmpty() ? null : segs;
    }

    private static String deriveFallbackPluginFolder(List<List<String>> dllSegsList, String modId) {
        if (dllSegsList != null && !dllSegsList.isEmpty()) {
            List<String> first = dllSegsList.get(0);
            String leaf = first.get(first.size() - 1);
            String stem = leaf.length() > 4 ? leaf.substring(0, leaf.length() - 4) : leaf;
            String clean = stem.replaceAll("[^A-Za-z0-9._-]", "_");
            while (clean.startsWith(".")) clean = clean.substring(1);
            if (!clean.isEmpty() && !"xingshu".equalsIgnoreCase(clean)) {
                return clean.length() > 64 ? clean.substring(0, 64) : clean;
            }
        }
        String safeId = modId == null ? "CommunityPlugin" : modId.replaceAll("[^A-Za-z0-9._-]", "_");
        while (safeId.startsWith(".")) safeId = safeId.substring(1);
        return safeId.isEmpty() ? "CommunityPlugin" : safeId;
    }

    /**
     * Scans a community ZIP archive for XingShu Core Engine v2 external plugins (.dll + companion assets)
     * and normalizes every target path relative to {@code xingshu/plugins/} (always isolated inside a plugin subfolder).
     * Returns an empty map if the archive contains no {@code .dll} files (allowing modimg/bundle_mod handling).
     */
    static Map<String, String> collectPluginArchiveEntries(ZipFile zip, String modId) throws IOException {
        List<Map.Entry<String, List<String>>> allEntries = new ArrayList<>();
        List<List<String>> dllSegsList = new ArrayList<>();
        Enumeration<? extends ZipEntry> scan = zip.entries();
        int seen = 0;
        while (scan.hasMoreElements()) {
            seen++;
            if (seen > MAX_MOD_ENTRIES * 2) throw new IOException("压缩包内文件过多");
            ZipEntry entry = scan.nextElement();
            if (entry.isDirectory()) continue;
            String raw = entry.getName();
            if (raw != null && (raw.contains("..") || raw.indexOf('\0') >= 0 || raw.indexOf(':') >= 0)) {
                throw new SecurityException("拦截非法压缩包路径：" + raw);
            }
            List<String> segs = splitCleanZipSegments(raw);
            if (segs == null) continue;
            allEntries.add(new java.util.AbstractMap.SimpleEntry<>(raw, segs));
            String leaf = segs.get(segs.size() - 1);
            if (leaf.toLowerCase(Locale.ROOT).endsWith(".dll")) {
                dllSegsList.add(segs);
            }
        }
        if (dllSegsList.isEmpty()) {
            return Collections.emptyMap();
        }

        for (List<String> dsegs : dllSegsList) {
            String dllLeaf = dsegs.get(dsegs.size() - 1);
            if (isReservedPluginDllName(dllLeaf)) {
                throw new SecurityException("拦截危险插件：禁止覆盖或伪装核心/系统程序集（" + dllLeaf + "）");
            }
        }

        // Check if entries are explicitly nested under xingshu/plugins/
        int explicitPluginsAnchor = -1;
        for (List<String> dsegs : dllSegsList) {
            for (int i = 0; i + 1 < dsegs.size(); i++) {
                if ("xingshu".equalsIgnoreCase(dsegs.get(i)) && "plugins".equalsIgnoreCase(dsegs.get(i + 1))) {
                    explicitPluginsAnchor = i + 2;
                    break;
                }
            }
            if (explicitPluginsAnchor >= 0) break;
        }

        String fallbackFolder = deriveFallbackPluginFolder(dllSegsList, modId);
        // If not under xingshu/plugins/, determine plugin root folders containing the DLLs
        Set<String> dllFolderPrefixes = new LinkedHashSet<>();
        boolean hasRootLevelDll = false;
        if (explicitPluginsAnchor < 0) {
            for (List<String> dsegs : dllSegsList) {
                if (dsegs.size() == 1) {
                    hasRootLevelDll = true;
                } else {
                    // Folder containing the DLL (e.g. "XingShu.LowHpMusic" or "Release/XingShu.LowHpMusic")
                    String folderKey = String.join("/", dsegs.subList(0, dsegs.size() - 1)).toLowerCase(Locale.ROOT);
                    dllFolderPrefixes.add(folderKey);
                }
            }
        }

        Map<String, String> mapped = new LinkedHashMap<>();
        Set<String> seenLowerTargets = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> item : allEntries) {
            String raw = item.getKey();
            List<String> segs = item.getValue();
            List<String> relSegs = null;

            if (explicitPluginsAnchor >= 0) {
                if (segs.size() > explicitPluginsAnchor
                        && "xingshu".equalsIgnoreCase(segs.get(explicitPluginsAnchor - 2))
                        && "plugins".equalsIgnoreCase(segs.get(explicitPluginsAnchor - 1))) {
                    List<String> sub = segs.subList(explicitPluginsAnchor, segs.size());
                    if (sub.size() == 1) {
                        relSegs = Arrays.asList(fallbackFolder, sub.get(0));
                    } else {
                        relSegs = new ArrayList<>(sub);
                    }
                }
            } else if (hasRootLevelDll && dllFolderPrefixes.isEmpty()) {
                relSegs = new ArrayList<>(segs.size() + 1);
                relSegs.add(fallbackFolder);
                relSegs.addAll(segs);
            } else {
                // Match entries inside any discovered plugin folder (strip outer wrapper if any, keep plugin folder name)
                for (int endIdx = segs.size() - 1; endIdx >= 1; endIdx--) {
                    String prefixKey = String.join("/", segs.subList(0, endIdx)).toLowerCase(Locale.ROOT);
                    if (dllFolderPrefixes.contains(prefixKey)) {
                        relSegs = new ArrayList<>(segs.subList(endIdx - 1, segs.size()));
                        break;
                    }
                }
                if (relSegs == null && hasRootLevelDll && segs.size() == 1) {
                    relSegs = Arrays.asList(fallbackFolder, segs.get(0));
                }
            }

            if (relSegs == null) {
                // Loose outer docs outside plugin folder (e.g. root 安装说明.txt) are skipped safely
                continue;
            }

            String leaf = relSegs.get(relSegs.size() - 1);
            String ext = extractLowerExtension(leaf);
            if (FORBIDDEN_PLUGIN_EXTS.contains(ext)) {
                throw new SecurityException("安全拦截：社区插件包禁止包含可执行脚本、原生库或官方模块标记（" + leaf + "）");
            }
            if (!ALLOWED_PLUGIN_EXTS.contains(ext)) {
                throw new SecurityException("插件目录包含不支持的文件类型：" + leaf);
            }

            String rel = sanitizePluginRelative(String.join("/", relSegs));
            if (rel == null) {
                throw new SecurityException("插件文件路径不符合安全规范：" + raw);
            }
            if (!seenLowerTargets.add(rel.toLowerCase(Locale.ROOT))) {
                throw new IOException("插件压缩包内包含重复的目标文件：" + rel);
            }
            mapped.put(rel, raw);
            if (mapped.size() > MAX_PLUGIN_ENTRIES) {
                throw new IOException("社区插件包内文件数超出上限（" + MAX_PLUGIN_ENTRIES + "）");
            }
        }

        return mapped;
    }

    private static int readU16Le(byte[] data, int off) {
        return (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8);
    }

    private static long readU32Le(byte[] data, int off) {
        return (data[off] & 0xFFL)
            | ((data[off + 1] & 0xFFL) << 8)
            | ((data[off + 2] & 0xFFL) << 16)
            | ((data[off + 3] & 0xFFL) << 24);
    }

    private static long readU64Le(byte[] data, int off) {
        return readU32Le(data, off) | (readU32Le(data, off + 4) << 32);
    }

    private static int rvaToFileOffset(byte[] data, int secTableOff, int numSections, long rva) {
        for (int i = 0; i < numSections; i++) {
            int sOff = secTableOff + i * 40;
            if (sOff + 40 > data.length) break;
            long vSize = readU32Le(data, sOff + 8);
            long vAddr = readU32Le(data, sOff + 12);
            long rawSize = readU32Le(data, sOff + 16);
            long rawPtr = readU32Le(data, sOff + 20);
            long span = Math.max(vSize, rawSize);
            if (rva >= vAddr && rva < vAddr + span) {
                long fOff = rawPtr + (rva - vAddr);
                if (fOff >= 0 && fOff < data.length) return (int) fOff;
                return -1;
            }
        }
        return -1;
    }

    private static int computeCliMetadataRowSize(int tid, int[] rc, int sIdx, int gIdx, int bIdx) {
        int cTypeDefOrRef = (Math.max(Math.max(rc[0x02], rc[0x01]), rc[0x1B]) < (1 << 14)) ? 2 : 4;
        int cHasConst = (Math.max(Math.max(rc[0x04], rc[0x08]), rc[0x17]) < (1 << 14)) ? 2 : 4;
        int cHasCustAttr = (maxOf(rc, 0x06, 0x04, 0x01, 0x02, 0x08, 0x09, 0x0A, 0x00, 0x0E, 0x17, 0x14, 0x11, 0x1A, 0x1B, 0x20, 0x23, 0x26, 0x27, 0x28, 0x2A, 0x2C, 0x2B) < (1 << 11)) ? 2 : 4;
        int cHasFieldMarshal = (Math.max(rc[0x04], rc[0x08]) < (1 << 15)) ? 2 : 4;
        int cHasDeclSec = (Math.max(Math.max(rc[0x02], rc[0x06]), rc[0x20]) < (1 << 14)) ? 2 : 4;
        int cMemberRefParent = (maxOf(rc, 0x02, 0x01, 0x1A, 0x06, 0x1B) < (1 << 13)) ? 2 : 4;
        int cHasSemantics = (Math.max(rc[0x14], rc[0x17]) < (1 << 15)) ? 2 : 4;
        int cMethodDefOrRef = (Math.max(rc[0x06], rc[0x0A]) < (1 << 15)) ? 2 : 4;
        int cMemberForwarded = (Math.max(rc[0x04], rc[0x06]) < (1 << 15)) ? 2 : 4;
        int cCustAttrType = (Math.max(rc[0x06], rc[0x0A]) < (1 << 13)) ? 2 : 4;
        int cResScope = (maxOf(rc, 0x00, 0x1A, 0x23, 0x01) < (1 << 14)) ? 2 : 4;
        int fieldIdx = rc[0x04] < 65536 ? 2 : 4;
        int methodIdx = rc[0x06] < 65536 ? 2 : 4;
        int paramIdx = rc[0x08] < 65536 ? 2 : 4;
        int typeDefIdx = rc[0x02] < 65536 ? 2 : 4;
        int eventIdx = rc[0x14] < 65536 ? 2 : 4;
        int propIdx = rc[0x17] < 65536 ? 2 : 4;
        int modRefIdx = rc[0x1A] < 65536 ? 2 : 4;
        switch (tid) {
            case 0x00: return 2 + sIdx + gIdx * 3;
            case 0x01: return cResScope + sIdx * 2;
            case 0x02: return 4 + sIdx * 2 + cTypeDefOrRef + fieldIdx + methodIdx;
            case 0x03: return fieldIdx;
            case 0x04: return 2 + sIdx + bIdx;
            case 0x05: return methodIdx;
            case 0x06: return 4 + 2 + 2 + sIdx + bIdx + paramIdx;
            case 0x07: return paramIdx;
            case 0x08: return 2 + 2 + sIdx;
            case 0x09: return typeDefIdx + cTypeDefOrRef;
            case 0x0A: return cMemberRefParent + sIdx + bIdx;
            case 0x0B: return 2 + cHasConst + bIdx;
            case 0x0C: return cHasCustAttr + cCustAttrType + bIdx;
            case 0x0D: return cHasFieldMarshal + bIdx;
            case 0x0E: return 2 + cHasDeclSec + bIdx;
            case 0x0F: return 2 + 4 + typeDefIdx;
            case 0x10: return 4 + fieldIdx;
            case 0x11: return bIdx;
            case 0x12: return typeDefIdx + eventIdx;
            case 0x13: return eventIdx;
            case 0x14: return 2 + sIdx + cTypeDefOrRef;
            case 0x15: return typeDefIdx + propIdx;
            case 0x16: return propIdx;
            case 0x17: return 2 + sIdx + bIdx;
            case 0x18: return 2 + methodIdx + cHasSemantics;
            case 0x19: return typeDefIdx + cMethodDefOrRef * 2;
            case 0x1A: return sIdx;
            case 0x1B: return bIdx;
            case 0x1C: return 2 + cMemberForwarded + sIdx + modRefIdx;
            case 0x1D: return 4 + fieldIdx;
            case 0x1E: case 0x1F: return 4;
            default: return -1;
        }
    }

    private static int maxOf(int[] arr, int... indices) {
        int m = 0;
        for (int idx : indices) {
            if (arr[idx] > m) m = arr[idx];
        }
        return m;
    }

    private static String tryReadCliAssemblyName(byte[] pe, int metaOff) {
        if (metaOff < 0 || metaOff + 16 > pe.length) return null;
        if (readU32Le(pe, metaOff) != 0x424A5342L) return null;
        long verLen = readU32Le(pe, metaOff + 12);
        long pos = (long) metaOff + 16L + verLen;
        if ((pos & 3L) != 0L) pos += 4L - (pos & 3L);
        if (pos + 4L > pe.length) return null;
        int streamCount = readU16Le(pe, (int) pos + 2);
        int cur = (int) pos + 4;
        int tildeOff = -1, stringsOff = -1, stringsSize = 0;
        for (int s = 0; s < streamCount; s++) {
            if (cur + 8 > pe.length) return null;
            long sOff = readU32Le(pe, cur);
            long sSize = readU32Le(pe, cur + 4);
            int nameStart = cur + 8;
            int nameEnd = nameStart;
            while (nameEnd < pe.length && pe[nameEnd] != 0) nameEnd++;
            if (nameEnd >= pe.length) return null;
            String sName = new String(pe, nameStart, nameEnd - nameStart, StandardCharsets.US_ASCII);
            int nextCur = nameEnd + 1;
            if ((nextCur & 3) != 0) nextCur += 4 - (nextCur & 3);
            cur = nextCur;
            if ("#~".equals(sName) || "#-".equals(sName)) {
                tildeOff = metaOff + (int) sOff;
            } else if ("#Strings".equals(sName)) {
                stringsOff = metaOff + (int) sOff;
                stringsSize = (int) sSize;
            }
        }
        if (tildeOff < 0 || stringsOff < 0 || tildeOff + 24 > pe.length || stringsOff + stringsSize > pe.length) {
            return null;
        }
        int heapSizes = pe[tildeOff + 6] & 0xFF;
        int sIdx = (heapSizes & 0x01) != 0 ? 4 : 2;
        int gIdx = (heapSizes & 0x02) != 0 ? 4 : 2;
        int bIdx = (heapSizes & 0x04) != 0 ? 4 : 2;
        long validMask = readU64Le(pe, tildeOff + 8);
        if ((validMask & (1L << 0x20)) == 0L) return null;
        int[] rowCounts = new int[64];
        int p = tildeOff + 24;
        for (int tid = 0; tid < 64; tid++) {
            if ((validMask & (1L << tid)) != 0L) {
                if (p + 4 > pe.length) return null;
                rowCounts[tid] = (int) readU32Le(pe, p);
                p += 4;
            }
        }
        if (rowCounts[0x20] < 1) return null;
        for (int tid = 0; tid < 0x20; tid++) {
            if (rowCounts[tid] == 0) continue;
            int rowSize = computeCliMetadataRowSize(tid, rowCounts, sIdx, gIdx, bIdx);
            if (rowSize <= 0) return null;
            long advance = (long) rowCounts[tid] * (long) rowSize;
            if (advance > pe.length - p) return null;
            p += (int) advance;
        }
        int nameIdxOff = p + 16 + bIdx;
        if (nameIdxOff + sIdx > pe.length) return null;
        long strIdx = sIdx == 4 ? readU32Le(pe, nameIdxOff) : readU16Le(pe, nameIdxOff);
        if (strIdx == 0L || strIdx >= stringsSize) return null;
        int start = stringsOff + (int) strIdx;
        int end = start;
        int limit = Math.min(pe.length, stringsOff + stringsSize);
        while (end < limit && pe[end] != 0) end++;
        if (end <= start) return null;
        String asmName = new String(pe, start, end - start, StandardCharsets.UTF_8).trim();
        return asmName.isEmpty() ? null : asmName;
    }

    static void validatePluginDllHeader(File file, String displayName) throws IOException {
        if (file == null || !file.isFile()) {
            throw new IOException("插件程序集不存在：" + displayName);
        }
        long len = file.length();
        if (len < 256L || len > MAX_SINGLE_PLUGIN_DLL_BYTES) {
            throw new IOException("插件 DLL 体积异常（" + displayName + "）");
        }
        byte[] raw = readAllBytesCapped(file, (int) MAX_SINGLE_PLUGIN_DLL_BYTES);
        if (raw.length < 256 || raw[0] != 'M' || raw[1] != 'Z') {
            throw new IOException("插件 DLL 格式无效（缺少有效 PE/MZ 头）：" + displayName);
        }
        long peOffL = readU32Le(raw, 0x3C);
        if (peOffL < 0x40L || peOffL + 24L > raw.length) {
            throw new IOException("插件 DLL 的 PE 偏移损坏：" + displayName);
        }
        int peOff = (int) peOffL;
        if (readU32Le(raw, peOff) != 0x00004550L) {
            throw new IOException("插件 DLL 缺少 PE 签名：" + displayName);
        }
        int numSections = readU16Le(raw, peOff + 6);
        int optHeaderSize = readU16Le(raw, peOff + 20);
        int characteristics = readU16Le(raw, peOff + 22);
        if ((characteristics & 0x2000) == 0) {
            throw new IOException("插件文件不是有效 DLL（缺少 IMAGE_FILE_DLL 标志）：" + displayName);
        }
        if (numSections < 1 || numSections > 96) {
            throw new IOException("插件 DLL 节表数量异常：" + displayName);
        }
        int optOff = peOff + 24;
        if (optOff + optHeaderSize > raw.length || optHeaderSize < 112) {
            throw new IOException("插件 DLL 可选头不完整：" + displayName);
        }
        int magic = readU16Le(raw, optOff);
        int numRvaOff, ddOff;
        if (magic == 0x010B) {
            numRvaOff = optOff + 92;
            ddOff = optOff + 96;
        } else if (magic == 0x020B) {
            numRvaOff = optOff + 108;
            ddOff = optOff + 112;
        } else {
            throw new IOException("不支持的插件 DLL PE 架构头：" + displayName);
        }
        if (ddOff + 15 * 8 > optOff + optHeaderSize || readU32Le(raw, numRvaOff) <= 14L) {
            throw new IOException("插件 DLL 不是托管 .NET 程序集（缺少 CLR 数据目录）：" + displayName);
        }
        long clrRva = readU32Le(raw, ddOff + 14 * 8);
        long clrSize = readU32Le(raw, ddOff + 14 * 8 + 4);
        if (clrRva == 0L || clrSize < 72L) {
            throw new IOException("仅允许托管 C#/.NET 插件 DLL，拒绝原生二进制库：" + displayName);
        }
        int secTableOff = optOff + optHeaderSize;
        int clrOff = rvaToFileOffset(raw, secTableOff, numSections, clrRva);
        if (clrOff < 0 || clrOff + 72 > raw.length || readU32Le(raw, clrOff) < 72L) {
            throw new IOException("插件 DLL 的 CLR 元数据头无效：" + displayName);
        }
        long metaRva = readU32Le(raw, clrOff + 8);
        long metaSize = readU32Le(raw, clrOff + 12);
        if (metaRva == 0L || metaSize < 32L) {
            throw new IOException("插件 DLL 缺少 .NET 元数据流：" + displayName);
        }
        int metaOff = rvaToFileOffset(raw, secTableOff, numSections, metaRva);
        if (metaOff < 0 || metaOff + 16 > raw.length || readU32Le(raw, metaOff) != 0x424A5342L) {
            throw new IOException("插件 DLL 缺少有效 .NET CLI 元数据（BSJB）：" + displayName);
        }
        String asmName = tryReadCliAssemblyName(raw, metaOff);
        if (asmName == null || asmName.isEmpty()) {
            throw new IOException("插件 DLL 缺少有效的 .NET Assembly 元数据程序集名称：" + displayName);
        }
        if (isReservedPluginDllName(asmName)) {
            throw new SecurityException("拦截伪装插件：内部程序集名称命中系统保留名单（" + asmName + "）");
        }
    }

    private static byte[] readAllBytesCapped(File file, int maxBytes) throws IOException {
        long len = file.length();
        if (len > maxBytes) throw new IOException("文件体积超出限制");
        byte[] buf = new byte[(int) len];
        try (FileInputStream in = new FileInputStream(file)) {
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            if (off != buf.length) throw new IOException("文件读取不完整");
        }
        return buf;
    }

    private static Map<String, String> collectActivePluginOwners(File receiptsDir, String excludeModId) {
        Map<String, String> owners = new LinkedHashMap<>();
        if (receiptsDir == null || !receiptsDir.isDirectory()) return owners;
        File[] files = receiptsDir.listFiles();
        if (files == null) return owners;
        for (File f : files) {
            if (!f.isFile() || !f.getName().endsWith(".json")) continue;
            try {
                Map<String, Object> rec = MiniJson.parseObject(readUtf8File(f, 2 * 1024 * 1024));
                String id = MiniJson.stringField(rec, "id");
                if (id.isEmpty() || id.equals(excludeModId)) continue;
                if (!"plugin_mod".equalsIgnoreCase(MiniJson.stringField(rec, "installKind"))) continue;
                String name = MiniJson.stringField(rec, "name");
                String label = name.isEmpty() ? id : name;
                Object rawFiles = rec.get("files");
                if (rawFiles instanceof List<?>) {
                    for (Object rf : (List<?>) rawFiles) {
                        String safe = sanitizePluginRelative(rf == null ? "" : String.valueOf(rf).replace('\\', '/'));
                        if (safe != null) owners.putIfAbsent(safe.toLowerCase(Locale.ROOT), label);
                    }
                }
            } catch (Exception ignored) { }
        }
        return owners;
    }

    private static void pruneEmptyDirsUpTo(File dir, File stopExclusive) {
        if (dir == null || stopExclusive == null) return;
        try {
            String stopCanon = stopExclusive.getCanonicalPath();
            File cur = dir.getCanonicalFile();
            while (cur != null && cur.isDirectory() && !cur.getPath().equals(stopCanon)
                    && cur.getPath().startsWith(stopCanon + File.separator)) {
                String[] list = cur.list();
                if (list != null && list.length > 0) break;
                if (!cur.delete()) break;
                cur = cur.getParentFile();
            }
        } catch (IOException ignored) { }
    }

    /**
     * Restores a single replaced AssetBundle record back to vanilla.
     * Returns 1 if restored from backup, 2 if newly created mod bundle deleted,
     * 0 if nothing needed (e.g. game cache cleared), -1 if backup was missing.
     */
    private static int restoreSingleBundleRecord(
            File filesRoot,
            String canonFilesRoot,
            File modBackupDir,
            ModBundleRecord br) throws Exception {
        File target = new File(filesRoot, br.rel).getCanonicalFile();
        if (!target.getPath().startsWith(canonFilesRoot)) {
            return 0;
        }
        if (br.existedBefore) {
            File backupFile = br.backupName.isEmpty() ? null : new File(modBackupDir, br.backupName);
            if (!target.isFile()) {
                if (backupFile != null && backupFile.isFile()) backupFile.delete();
                return 0;
            }
            if (backupFile == null || !backupFile.isFile()) {
                return -1;
            }
            copy(backupFile, target);
            if (PayloadDownloadManager.isValidSha256(br.originalSha256)
                    && !hash(target).equals(br.originalSha256)) {
                throw new IOException("还原原版资源后 SHA-256 校验未通过：" + shortBundleRel(br.rel));
            }
            backupFile.delete();
            return 1;
        } else {
            if (target.isFile() && target.delete()) {
                return 2;
            }
            return 0;
        }
    }

    private static void deleteDirQuietly(File dir) {
        if (dir == null || !dir.exists()) return;
        if (dir.isDirectory()) {
            File[] children = dir.listFiles();
            if (children != null) {
                for (File c : children) deleteDirQuietly(c);
            }
        }
        dir.delete();
    }

    // ---- Game Customize (lobbybg & xingshu_customize_debug.json) ----

    private static final Set<String> LOBBY_BG_IMAGE_EXTS = new LinkedHashSet<>(Arrays.asList(
            ".png", ".jpg", ".jpeg", ".bmp", ".webp"));
    private static final Set<String> CARD_ART_IMAGE_EXTS = new LinkedHashSet<>(Arrays.asList(
            ".png", ".jpg", ".jpeg", ".webp"));
    private static final Set<String> LOBBY_BG_VIDEO_EXTS = new LinkedHashSet<>(Arrays.asList(
            ".mp4", ".mov", ".webm", ".mkv", ".avi", ".m4v", ".xsvid"));
    private static final Set<String> LOBBY_BG_USM_EXTS = new LinkedHashSet<>(Arrays.asList(
            ".usm"));
    private static final Set<String> CUSTOM_FONT_EXTS = new LinkedHashSet<>(Arrays.asList(
            ".ttf", ".otf", ".ttc"));

    String manageCustomize(String packageName, String op, String payloadJson) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            return manageCustomizeForRoot(GamePackageCatalog.filesRoot(pkg), op, payloadJson);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String importCustomizeFile(String packageName, String targetKind, String fileName, InputStream dataIn) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            return importCustomizeFileForRoot(GamePackageCatalog.filesRoot(pkg), targetKind, fileName, dataIn);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String manageCustomizeForRoot(File filesRoot, String op, String payloadJson) {
        try {
            if (filesRoot == null) throw new IllegalArgumentException("游戏目录无效");
            String action = op == null ? "" : op.trim();
            Map<String, Object> payload = parseOptionalJsonObject(payloadJson);
            switch (action) {
                case "lobbybg_state":
                    return MiniJson.stringify(buildLobbyBgStateMap(filesRoot, null));
                case "lobbybg_save":
                    return MiniJson.stringify(saveLobbyBgConfigMap(filesRoot, payload));
                case "lobbybg_delete":
                    return MiniJson.stringify(deleteLobbyBgFileMap(filesRoot, payload));
                case "tuning_get":
                    return MiniJson.stringify(buildCustomizeTuningStateMap(filesRoot));
                case "tuning_save":
                    return MiniJson.stringify(saveCustomizeTuningMap(filesRoot, payload));
                case "cardart_state":
                    return MiniJson.stringify(buildCardArtStateMap(filesRoot, null));
                case "cardart_save":
                    return MiniJson.stringify(saveCardArtConfigMap(filesRoot, payload));
                case "cardart_delete":
                    return MiniJson.stringify(deleteCardArtFileMap(filesRoot, payload));
                case "diag_log":
                    return MiniJson.stringify(DiagnosticLogs.read(filesRoot, MiniJson.stringField(payload, "name")));
                default:
                    throw new IllegalArgumentException("未知的自定义操作：" + action);
            }
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    String importCustomizeFileForRoot(File filesRoot, String targetKind, String fileName, InputStream dataIn) {
        try {
            if (filesRoot == null) throw new IllegalArgumentException("游戏目录无效");
            if (dataIn == null) throw new IOException("缺少待导入文件数据");
            String kind = targetKind == null ? "" : targetKind.trim().toLowerCase(Locale.ROOT);
            String safeName = sanitizeSingleSegmentName(fileName);
            if (safeName == null) {
                throw new IllegalArgumentException("文件名非法，不允许包含路径分隔符或特殊控制字符");
            }
            File destDir;
            long maxBytes;
            if ("lobbybg".equals(kind)) {
                if (classifyLobbyBgMediaKind(safeName) == null) {
                    throw new IllegalArgumentException("不支持的大厅背景格式（仅支持 png/jpg/webp/bmp 图片或 mp4/mov/webm/mkv/xsvid/usm 视频）");
                }
                destDir = new File(filesRoot, "lobbybg");
                maxBytes = 300L * 1024L * 1024L;
            } else if ("fonts".equals(kind)) {
                if (!hasAllowedExtension(safeName, CUSTOM_FONT_EXTS)) {
                    throw new IllegalArgumentException("不支持的字体格式（仅支持 .ttf / .otf / .ttc）");
                }
                destDir = new File(new File(filesRoot, "xingshu"), "fonts");
                maxBytes = 32L * 1024L * 1024L;
            } else if ("cardart".equals(kind)) {
                if (!hasAllowedExtension(safeName, CARD_ART_IMAGE_EXTS)) {
                    throw new IllegalArgumentException("不支持的手牌图片格式（仅支持 .png / .jpg / .jpeg / .webp）");
                }
                destDir = new File(new File(filesRoot, "xingshu"), "custom_cards");
                maxBytes = 24L * 1024L * 1024L;
            } else {
                throw new IllegalArgumentException("不支持的导入目标：" + kind);
            }

            if (!destDir.isDirectory() && !destDir.mkdirs()) {
                throw new IOException("无法创建目录：" + destDir.getAbsolutePath());
            }
            String canonRoot = destDir.getCanonicalPath() + File.separator;
            File target = new File(destDir, safeName).getCanonicalFile();
            if (!target.getPath().startsWith(canonRoot)) {
                throw new SecurityException("非法目标路径");
            }
            File tmp = new File(destDir, safeName + ".tmp").getCanonicalFile();
            if (!tmp.getPath().startsWith(canonRoot)) {
                throw new SecurityException("非法临时文件路径");
            }

            long written = 0L;
            try (InputStream in = dataIn; FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) {
                    written += n;
                    if (written > maxBytes) {
                        throw new IOException("导入文件超出安全大小上限（" + (maxBytes / (1024L * 1024L)) + " MB）");
                    }
                    out.write(buf, 0, n);
                }
                out.flush();
                try { out.getFD().sync(); } catch (IOException ignored) { }
            } catch (Exception ex) {
                tmp.delete();
                throw ex;
            }
            if (written == 0L) {
                tmp.delete();
                throw new IOException("导入文件为空");
            }
            if (target.exists()) target.delete();
            if (!tmp.renameTo(target)) {
                copy(tmp, target);
                tmp.delete();
            }

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", Boolean.TRUE);
            out.put("targetKind", kind);
            out.put("fileName", safeName);
            out.put("sizeBytes", written);
            if ("lobbybg".equals(kind)) {
                out.put("mediaKind", classifyLobbyBgMediaKind(safeName));
                out.put("state", buildLobbyBgStateMap(filesRoot, null));
            } else if ("cardart".equals(kind)) {
                out.put("cardArtState", buildCardArtStateMap(filesRoot, null));
            } else {
                out.put("tuningState", buildCustomizeTuningStateMap(filesRoot));
            }
            return MiniJson.stringify(out);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    private Map<String, Object> buildLobbyBgStateMap(File filesRoot, String deletedFile) throws IOException {
        File lobbyDir = new File(filesRoot, "lobbybg");
        Map<String, Object> cfg = readLobbyBgConfigMap(lobbyDir);
        List<Map<String, Object>> files = scanLobbyBgFiles(lobbyDir);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", Boolean.TRUE);
        out.put("lobbyBgDir", lobbyDir.getAbsolutePath());
        out.put("config", cfg);
        out.put("files", files);
        if (deletedFile != null && !deletedFile.isEmpty()) {
            out.put("deletedFile", deletedFile);
        }
        return out;
    }

    private Map<String, Object> saveLobbyBgConfigMap(File filesRoot, Map<String, Object> raw) throws IOException {
        File lobbyDir = new File(filesRoot, "lobbybg");
        if (!lobbyDir.isDirectory() && !lobbyDir.mkdirs()) {
            throw new IOException("无法创建大厅背景目录：" + lobbyDir.getAbsolutePath());
        }
        Map<String, Object> normalized = normalizeLobbyBgConfig(raw);
        writeTextFileAtomic(new File(lobbyDir, "xingshu_lobby_bg.json"), MiniJson.stringify(normalized));
        return buildLobbyBgStateMap(filesRoot, null);
    }

    private Map<String, Object> deleteLobbyBgFileMap(File filesRoot, Map<String, Object> payload) throws IOException {
        String safeName = sanitizeSingleSegmentName(MiniJson.stringField(payload, "fileName"));
        if (safeName == null || classifyLobbyBgMediaKind(safeName) == null) {
            throw new IllegalArgumentException("要删除的媒体文件名无效");
        }
        File lobbyDir = new File(filesRoot, "lobbybg");
        if (lobbyDir.isDirectory()) {
            String canonRoot = lobbyDir.getCanonicalPath() + File.separator;
            File target = new File(lobbyDir, safeName).getCanonicalFile();
            if (!target.getPath().startsWith(canonRoot)) {
                throw new SecurityException("拦截越界删除请求");
            }
            if (target.isFile() && !target.delete()) {
                throw new IOException("无法删除背景文件：" + safeName);
            }
        }
        Map<String, Object> cfg = readLobbyBgConfigMap(lobbyDir);
        if (safeName.equals(MiniJson.stringField(cfg, "selectedFile"))) {
            cfg.put("selectedFile", "");
            cfg.put("enabled", Boolean.FALSE);
            cfg.put("updatedAt", System.currentTimeMillis());
            if (lobbyDir.isDirectory()) {
                writeTextFileAtomic(new File(lobbyDir, "xingshu_lobby_bg.json"), MiniJson.stringify(cfg));
            }
        }
        return buildLobbyBgStateMap(filesRoot, safeName);
    }

    private static Map<String, Object> readLobbyBgConfigMap(File lobbyDir) {
        File cfgFile = new File(lobbyDir, "xingshu_lobby_bg.json");
        if (cfgFile.isFile() && cfgFile.length() > 0L && cfgFile.length() <= 256L * 1024L) {
            try {
                Map<String, Object> parsed = MiniJson.parseObject(readUtf8File(cfgFile, 256 * 1024));
                return normalizeLobbyBgConfig(parsed);
            } catch (Exception ignored) { }
        }
        return normalizeLobbyBgConfig(Collections.emptyMap());
    }

    private static Map<String, Object> normalizeLobbyBgConfig(Map<String, Object> raw) {
        String selectedRaw = MiniJson.stringField(raw, "selectedFile");
        String selected = sanitizeSingleSegmentName(selectedRaw);
        if (selected == null || classifyLobbyBgMediaKind(selected) == null) {
            selected = "";
        }
        String fillMode = MiniJson.stringField(raw, "fillMode").trim().toLowerCase(Locale.ROOT);
        if (!"contain".equals(fillMode) && !"stretch".equals(fillMode)) {
            fillMode = "cover";
        }
        double brightness = clampDouble(doubleField(raw, "brightness", 1.0), 0.30, 1.00);
        double speed = clampDouble(doubleField(raw, "speed", 1.0), 0.50, 2.00);
        double volume = clampDouble(doubleField(raw, "volume", 0.70), 0.00, 1.00);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", MiniJson.boolField(raw, "enabled", false));
        out.put("selectedFile", selected);
        out.put("syncSubPanels", MiniJson.boolField(raw, "syncSubPanels", false));
        out.put("randomOnLobby", MiniJson.boolField(raw, "randomOnLobby", false));
        out.put("fillMode", fillMode);
        out.put("brightness", Math.round(brightness * 100.0) / 100.0);
        out.put("speed", Math.round(speed * 100.0) / 100.0);
        out.put("muted", MiniJson.boolField(raw, "muted", true));
        out.put("volume", Math.round(volume * 100.0) / 100.0);
        out.put("muteVanillaBgm", MiniJson.boolField(raw, "muteVanillaBgm", false));
        out.put("updatedAt", System.currentTimeMillis());
        return out;
    }

    private static List<Map<String, Object>> scanLobbyBgFiles(File lobbyDir) {
        if (lobbyDir == null || !lobbyDir.isDirectory()) return Collections.emptyList();
        File[] children = lobbyDir.listFiles();
        if (children == null || children.length == 0) return Collections.emptyList();
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        List<Map<String, Object>> out = new ArrayList<>();
        for (File f : children) {
            if (!f.isFile()) continue;
            String mediaKind = classifyLobbyBgMediaKind(f.getName());
            if (mediaKind == null) continue;
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", f.getName());
            entry.put("kind", mediaKind);
            entry.put("sizeBytes", f.length());
            entry.put("modifiedAt", f.lastModified());
            out.add(entry);
        }
        return out;
    }

    private Map<String, Object> buildCustomizeTuningStateMap(File filesRoot) {
        File cfgFile = new File(filesRoot, "xingshu_customize_debug.json");
        Map<String, Object> parsed = Collections.emptyMap();
        if (cfgFile.isFile() && cfgFile.length() > 0L && cfgFile.length() <= 512L * 1024L) {
            try {
                parsed = MiniJson.parseObject(readUtf8File(cfgFile, 512 * 1024));
            } catch (Exception ignored) { }
        }
        Map<String, Object> tuning = normalizeCustomizeTuning(parsed);
        File fontsDir = new File(new File(filesRoot, "xingshu"), "fonts");
        List<Map<String, Object>> fontFiles = scanCustomFontFiles(fontsDir);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", Boolean.TRUE);
        out.put("tuning", tuning);
        out.put("fontsDir", fontsDir.getAbsolutePath());
        out.put("fontFiles", fontFiles);
        return out;
    }

    private Map<String, Object> saveCustomizeTuningMap(File filesRoot, Map<String, Object> raw) throws IOException {
        if (!filesRoot.isDirectory() && !filesRoot.mkdirs()) {
            throw new IOException("无法访问游戏目录：" + filesRoot.getAbsolutePath());
        }
        Map<String, Object> normalized = normalizeCustomizeTuning(raw);
        writeTextFileAtomic(new File(filesRoot, "xingshu_customize_debug.json"), MiniJson.stringify(normalized));
        return buildCustomizeTuningStateMap(filesRoot);
    }

    private static Map<String, Object> normalizeCustomizeTuning(Map<String, Object> raw) {
        Map<String, Object> rawDebug = MiniJson.objectField(raw, "homeUiDebug");
        Map<String, Object> debugOut = new LinkedHashMap<>();
        debugOut.put("hideVanillaBgAnim", MiniJson.boolField(rawDebug, "hideVanillaBgAnim", false));
        debugOut.put("compactLobbyBadges", MiniJson.boolField(rawDebug, "compactLobbyBadges", false));
        debugOut.put("showDebugOutline", MiniJson.boolField(rawDebug, "showDebugOutline", false));
        long opacity = MiniJson.longField(rawDebug, "customHudOpacity", 100L);
        debugOut.put("customHudOpacity", Math.max(40L, Math.min(100L, opacity)));
        debugOut.put("hideLobbyAds", MiniJson.boolField(rawDebug, "hideLobbyAds", false));

        String fontFile = sanitizeSingleSegmentName(MiniJson.stringField(raw, "selectedFontFile"));
        if (fontFile == null || !hasAllowedExtension(fontFile, CUSTOM_FONT_EXTS)) {
            fontFile = null;
        }
        String fontFamily = MiniJson.stringField(raw, "selectedFontFamily").trim();
        if (fontFamily.length() > 120) fontFamily = fontFamily.substring(0, 120);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("activeCardProfile", nullableTrimmed(MiniJson.stringField(raw, "activeCardProfile")));
        out.put("cardProfiles", copyStringList(MiniJson.listField(raw, "cardProfiles")));
        out.put("activeAudioProfile", nullableTrimmed(MiniJson.stringField(raw, "activeAudioProfile")));
        out.put("audioProfiles", copyStringList(MiniJson.listField(raw, "audioProfiles")));
        out.put("activeCharacterProfile", nullableTrimmed(MiniJson.stringField(raw, "activeCharacterProfile")));
        out.put("characterProfiles", copyStringList(MiniJson.listField(raw, "characterProfiles")));
        out.put("selectedFontFamily", fontFamily.isEmpty() ? null : fontFamily);
        out.put("selectedFontFile", fontFile);
        out.put("fontCjkOnly", MiniJson.boolField(raw, "fontCjkOnly", false));
        out.put("fontReplaceHeadings", MiniJson.boolField(raw, "fontReplaceHeadings", true));
        out.put("homeUiDebug", debugOut);
        out.put("updatedAt", System.currentTimeMillis());
        return out;
    }

    private static List<Map<String, Object>> scanCustomFontFiles(File fontsDir) {
        if (fontsDir == null || !fontsDir.isDirectory()) return Collections.emptyList();
        File[] children = fontsDir.listFiles();
        if (children == null || children.length == 0) return Collections.emptyList();
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        List<Map<String, Object>> out = new ArrayList<>();
        for (File f : children) {
            if (!f.isFile() || !hasAllowedExtension(f.getName(), CUSTOM_FONT_EXTS)) continue;
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", f.getName());
            entry.put("sizeBytes", f.length());
            out.add(entry);
        }
        return out;
    }

    // ---- Custom Card Art (xingshu/custom_cards/xingshu_card_art.json) ----

    private Map<String, Object> buildCardArtStateMap(File filesRoot, String deletedFile) {
        File cardDir = new File(new File(filesRoot, "xingshu"), "custom_cards");
        Map<String, Object> cfg = readCardArtConfigMap(cardDir);
        List<Map<String, Object>> files = scanCardArtFiles(cardDir);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", Boolean.TRUE);
        out.put("cardArtDir", cardDir.getAbsolutePath());
        out.put("config", cfg);
        out.put("files", files);
        if (deletedFile != null && !deletedFile.isEmpty()) {
            out.put("deletedFile", deletedFile);
        }
        return out;
    }

    private Map<String, Object> saveCardArtConfigMap(File filesRoot, Map<String, Object> raw) throws IOException {
        File cardDir = new File(new File(filesRoot, "xingshu"), "custom_cards");
        if (!cardDir.isDirectory() && !cardDir.mkdirs()) {
            throw new IOException("无法创建自定义手牌目录：" + cardDir.getAbsolutePath());
        }
        Map<String, Object> normalized = normalizeCardArtConfig(raw);
        writeTextFileAtomic(new File(cardDir, "xingshu_card_art.json"), MiniJson.stringify(normalized));
        return buildCardArtStateMap(filesRoot, null);
    }

    private Map<String, Object> deleteCardArtFileMap(File filesRoot, Map<String, Object> payload) throws IOException {
        String safeName = sanitizeSingleSegmentName(MiniJson.stringField(payload, "fileName"));
        if (safeName == null || !hasAllowedExtension(safeName, CARD_ART_IMAGE_EXTS)) {
            throw new IllegalArgumentException("要删除的手牌图片名无效");
        }
        File cardDir = new File(new File(filesRoot, "xingshu"), "custom_cards");
        if (cardDir.isDirectory()) {
            String canonRoot = cardDir.getCanonicalPath() + File.separator;
            File target = new File(cardDir, safeName).getCanonicalFile();
            if (!target.getPath().startsWith(canonRoot)) {
                throw new SecurityException("拦截越界删除请求");
            }
            if (target.isFile() && !target.delete()) {
                throw new IOException("无法删除手牌图片：" + safeName);
            }
        }
        return buildCardArtStateMap(filesRoot, safeName);
    }

    private static Map<String, Object> readCardArtConfigMap(File cardDir) {
        File cfgFile = new File(cardDir, "xingshu_card_art.json");
        if (cfgFile.isFile() && cfgFile.length() > 0L && cfgFile.length() <= 512L * 1024L) {
            try {
                Map<String, Object> parsed = MiniJson.parseObject(readUtf8File(cfgFile, 512 * 1024));
                return normalizeCardArtConfig(parsed);
            } catch (Exception ignored) { }
        }
        return normalizeCardArtConfig(Collections.emptyMap());
    }

    private static Map<String, Object> normalizeCardArtConfig(Map<String, Object> raw) {
        long cropMode = MiniJson.longField(raw, "cropMode", 0L);
        if (cropMode != 1L) cropMode = 0L;
        String choices = MiniJson.stringField(raw, "choices");
        if (choices.length() > 128 * 1024) {
            choices = choices.substring(0, 128 * 1024);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", MiniJson.boolField(raw, "enabled", true));
        out.put("cropMode", cropMode);
        out.put("choices", choices);
        out.put("updatedAt", System.currentTimeMillis());
        return out;
    }

    private static List<Map<String, Object>> scanCardArtFiles(File cardDir) {
        if (cardDir == null || !cardDir.isDirectory()) return Collections.emptyList();
        File[] children = cardDir.listFiles();
        if (children == null || children.length == 0) return Collections.emptyList();
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        List<Map<String, Object>> out = new ArrayList<>();
        for (File f : children) {
            if (!f.isFile() || !hasAllowedExtension(f.getName(), CARD_ART_IMAGE_EXTS)) continue;
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", f.getName());
            entry.put("sizeBytes", f.length());
            entry.put("modifiedAt", f.lastModified());
            out.add(entry);
        }
        return out;
    }

    private static Map<String, Object> parseOptionalJsonObject(String json) throws IOException {
        if (json == null || json.trim().isEmpty()) return Collections.emptyMap();
        return MiniJson.parseObject(json);
    }

    private static String nullableTrimmed(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static List<String> copyStringList(List<?> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (Object item : raw) {
            if (item == null) continue;
            String s = String.valueOf(item).trim();
            if (!s.isEmpty() && out.size() < 64) out.add(s);
        }
        return out;
    }

    static String sanitizeSingleSegmentName(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 180) return null;
        if (trimmed.equals(".") || trimmed.equals("..")) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == '/' || c == '\\' || c == ':' || c == '\0') {
                return null;
            }
        }
        if (trimmed.contains("..")) return null;
        return trimmed;
    }

    static String classifyLobbyBgMediaKind(String fileName) {
        if (hasAllowedExtension(fileName, LOBBY_BG_IMAGE_EXTS)) return "image";
        if (hasAllowedExtension(fileName, LOBBY_BG_VIDEO_EXTS)) return "video";
        if (hasAllowedExtension(fileName, LOBBY_BG_USM_EXTS)) return "usm";
        return null;
    }

    private static boolean hasAllowedExtension(String fileName, Set<String> allowed) {
        if (fileName == null) return false;
        int dot = fileName.lastIndexOf('.');
        if (dot < 0) return false;
        return allowed.contains(fileName.substring(dot).toLowerCase(Locale.ROOT));
    }

    // ---- Standalone Cross-Version Pure Speed Micro-Engine ----

    private static File speedMicroBackupDir(File speedRoot, String bundleRelativePath) {
        String norm = bundleRelativePath == null ? "" : bundleRelativePath.replace('\\', '/');
        String key = NativeSpeedMicroBundlePatcher.sha256Hex(norm.getBytes(StandardCharsets.UTF_8)).substring(0, 16);
        return new File(speedRoot, key);
    }

    private static File findSpeedMicroVanillaBackup(String pkg, String bundleRelativePath) {
        try {
            File speedRoot = GamePackageCatalog.speedMicroRoot(pkg);
            File dir = speedMicroBackupDir(speedRoot, bundleRelativePath);
            File metaFile = new File(dir, "meta.json");
            File vanillaFile = new File(dir, "vanilla.__data");
            if (!metaFile.isFile() || !vanillaFile.isFile()) return null;
            Map<String, Object> meta = MiniJson.parseObject(readUtf8File(metaFile, 64 * 1024));
            String expectedSha = MiniJson.stringField(meta, "vanillaSha256");
            if (expectedSha.length() == 64 && hash(vanillaFile).equals(expectedSha)) {
                return vanillaFile;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private boolean isSpeedMicroBundle(String pkg, String bundleRelativePath, File target, String knownTargetSha) {
        if (target == null || !target.isFile()) return false;
        try {
            File speedRoot = GamePackageCatalog.speedMicroRoot(pkg);
            File dir = speedMicroBackupDir(speedRoot, bundleRelativePath);
            File metaFile = new File(dir, "meta.json");
            if (metaFile.isFile()) {
                Map<String, Object> meta = MiniJson.parseObject(readUtf8File(metaFile, 64 * 1024));
                String patchedSha = MiniJson.stringField(meta, "patchedSha256");
                if (patchedSha.length() == 64 && patchedSha.equals(knownTargetSha)) {
                    return true;
                }
            }
        } catch (Exception ignored) { }
        try {
            return NativeSpeedMicroBundlePatcher.inspectBundleFile(target) == NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO;
        } catch (Exception ignored) {
            return false;
        }
    }

    private int detectSpeedBundleStateFast(String pkg, NativeSpeedMicroBundlePatcher.BundleLocation loc, String targetSha) {
        if (loc == null || loc.bundleFile == null || !loc.bundleFile.isFile()) {
            return NativeSpeedMicroBundlePatcher.BUNDLE_MISSING;
        }
        final CoreRuntimeSpec spec = this.activeSpec;
        if (targetSha != null && targetSha.length() == 64) {
            if (targetSha.equals(spec.patchSha256)) {
                return NativeSpeedMicroBundlePatcher.BUNDLE_FULL_XINGSHU;
            }
            if (targetSha.equals(spec.vanillaSha256)) {
                return NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA;
            }
            try {
                File speedRoot = GamePackageCatalog.speedMicroRoot(pkg);
                File metaFile = new File(speedMicroBackupDir(speedRoot, loc.bundleRelativePath), "meta.json");
                if (metaFile.isFile()) {
                    Map<String, Object> meta = MiniJson.parseObject(readUtf8File(metaFile, 64 * 1024));
                    if (targetSha.equals(MiniJson.stringField(meta, "patchedSha256"))) {
                        return NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO;
                    }
                    if (targetSha.equals(MiniJson.stringField(meta, "vanillaSha256"))) {
                        return NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA;
                    }
                }
            } catch (Exception ignored) { }
        }
        return NativeSpeedMicroBundlePatcher.inspectBundleFile(loc.bundleFile);
    }

    private static String bundleStateName(int state) {
        switch (state) {
            case NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA:
                return "vanilla";
            case NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO:
                return "speed_micro";
            case NativeSpeedMicroBundlePatcher.BUNDLE_FULL_XINGSHU:
                return "full_xingshu";
            default:
                return "missing";
        }
    }

    private static void ensureWorldReadableDir(File dir) {
        if (dir == null) return;
        try {
            dir.setReadable(true, false);
            dir.setWritable(true, false);
            dir.setExecutable(true, false);
        } catch (Exception ignored) { }
    }

    private static void ensureWorldReadableFile(File file) {
        if (file == null) return;
        try {
            file.setReadable(true, false);
        } catch (Exception ignored) { }
    }

    private static void ensureWorldReadableWritableFile(File file) {
        if (file == null) return;
        try {
            file.setReadable(true, false);
            file.setWritable(true, false);
        } catch (Exception ignored) { }
    }

    private static void ensureWorldReadableTreeUpTo(File dir, File stopDir) {
        if (dir == null) return;
        String stopPath = null;
        if (stopDir != null) {
            try { stopPath = stopDir.getCanonicalPath(); } catch (Exception ignored) { stopPath = stopDir.getAbsolutePath(); }
        }
        File cur = dir;
        for (int depth = 0; depth < 12 && cur != null; depth++) {
            String curPath;
            try { curPath = cur.getCanonicalPath(); } catch (Exception ignored) { curPath = cur.getAbsolutePath(); }
            if (stopPath != null && curPath.equals(stopPath)) break;
            if (cur.isDirectory()) {
                ensureWorldReadableDir(cur);
            }
            cur = cur.getParentFile();
        }
    }

    private static void healPluginsDirectoryPermissions(File pluginsDir, File filesRoot) {
        if (pluginsDir == null || !pluginsDir.isDirectory()) return;
        try {
            ensureWorldReadableTreeUpTo(pluginsDir, filesRoot);
            File[] files = pluginsDir.listFiles();
            if (files == null) return;
            for (File f : files) {
                if (f.isFile()) {
                    ensureWorldReadableWritableFile(f);
                } else if (f.isDirectory()) {
                    ensureWorldReadableDir(f);
                }
            }
        } catch (Exception ignored) { }
    }

    private static void cleanupSpeedMicroFiles(File filesRoot) {
        if (filesRoot == null) return;
        try { new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_DLL_REL).delete(); } catch (Exception ignored) { }
        try { new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_CONFIG_REL).delete(); } catch (Exception ignored) { }
        try { new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_STATUS_REL).delete(); } catch (Exception ignored) { }
    }

    private String readInstalledGameVersionBestEffort(String pkg) {
        try {
            String dump = command("/system/bin/dumpsys", "package", pkg);
            return GamePackageCatalog.extractVersionName(dump);
        } catch (Exception ignored) {
            return "";
        }
    }

    private Map<String, Object> buildSpeedEngineStatusMap(
            String pkg,
            File filesRoot,
            File speedRoot,
            NativeSpeedMicroBundlePatcher.BundleLocation loc,
            int bundleState,
            boolean isRunning
    ) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", Boolean.TRUE);
        out.put("packageName", pkg);
        out.put("gameVersion", readInstalledGameVersionBestEffort(pkg));
        out.put("gameRunning", isRunning);
        out.put("bundleState", bundleStateName(bundleState));
        out.put("catalogVersion", loc == null ? "" : loc.catalogVersion);
        out.put("bundleRelativePath", loc == null ? "" : loc.bundleRelativePath);

        boolean hasBackup = false;
        if (loc != null) {
            File backupDir = speedMicroBackupDir(speedRoot, loc.bundleRelativePath);
            File metaFile = new File(backupDir, "meta.json");
            File vanillaFile = new File(backupDir, "vanilla.__data");
            hasBackup = metaFile.isFile() && vanillaFile.isFile();
            if (!hasBackup) {
                try {
                    final CoreRuntimeSpec spec = this.activeSpec;
                    if (spec.bundleRelativePath.equals(loc.bundleRelativePath)) {
                        File legacyBackup = new File(GamePackageCatalog.backupRoot(pkg, spec.vanillaSha256), "official.__data");
                        hasBackup = legacyBackup.isFile();
                    }
                } catch (Exception ignored) { }
            }
        }
        out.put("hasBackup", hasBackup);

        File dllFile = new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_DLL_REL);
        boolean dllValid = false;
        if (dllFile.isFile()) {
            try {
                dllValid = hash(dllFile).equals(PayloadSpec.SPEED_MICRO_SHA256);
            } catch (Exception ignored) { }
        }
        out.put("microDllInstalled", dllValid);

        boolean cfgEnabled = false;
        double cfgScale = 3.0;
        boolean cfgProtect = true;
        long cfgUpdatedAt = 0L;
        File cfgFile = new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_CONFIG_REL);
        if (cfgFile.isFile()) {
            try {
                Map<String, Object> cfg = MiniJson.parseObject(readUtf8File(cfgFile, 16 * 1024));
                cfgEnabled = MiniJson.boolField(cfg, "enabled", false);
                cfgScale = clampDouble(doubleField(cfg, "scale", 3.0), 0.5, 10.0);
                cfgProtect = MiniJson.boolField(cfg, "protectThinking", true);
                cfgUpdatedAt = MiniJson.longField(cfg, "updatedAt", 0L);
            } catch (Exception ignored) { }
        }
        out.put("enabled", bundleState == NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO && cfgEnabled);
        out.put("configEnabled", cfgEnabled);
        out.put("scale", Math.round(cfgScale * 100.0) / 100.0);
        out.put("protectThinking", cfgProtect);
        out.put("updatedAt", cfgUpdatedAt);

        boolean runtimeAlive = false;
        boolean runtimeEnabled = false;
        double runtimeScale = 1.0;
        long protectedTimers = 0L;
        String engineVersion = "";
        File statusFile = new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_STATUS_REL);
        if (statusFile.isFile()) {
            try {
                Map<String, Object> st = MiniJson.parseObject(readUtf8File(statusFile, 16 * 1024));
                boolean fileAlive = MiniJson.boolField(st, "alive", false);
                runtimeAlive = isRunning && fileAlive && bundleState == NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO;
                runtimeEnabled = runtimeAlive && MiniJson.boolField(st, "enabled", false);
                runtimeScale = runtimeAlive ? clampDouble(doubleField(st, "scale", 1.0), 0.5, 10.0) : 1.0;
                protectedTimers = runtimeAlive ? Math.max(0L, MiniJson.longField(st, "protectedTimers", 0L)) : 0L;
                engineVersion = MiniJson.stringField(st, "version");
            } catch (Exception ignored) { }
        }
        out.put("runtimeAlive", runtimeAlive);
        out.put("runtimeEnabled", runtimeEnabled);
        out.put("runtimeScale", Math.round(runtimeScale * 100.0) / 100.0);
        out.put("protectedTimers", protectedTimers);
        out.put("engineVersion", engineVersion);
        return out;
    }

    private void ensureMicroDllInstalled(File filesRoot, InputStream microDllStream, File tempDir) throws Exception {
        File xingshuDir = new File(filesRoot, "xingshu");
        if (!xingshuDir.isDirectory() && !xingshuDir.mkdirs() && !xingshuDir.isDirectory()) {
            throw new IOException("无法创建游戏 xingshu 目录：" + xingshuDir.getAbsolutePath());
        }
        ensureWorldReadableDir(xingshuDir);

        File dllTarget = new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_DLL_REL);
        if (dllTarget.isFile()) {
            try {
                if (hash(dllTarget).equals(PayloadSpec.SPEED_MICRO_SHA256)) {
                    ensureWorldReadableFile(dllTarget);
                    return;
                }
            } catch (Exception ignored) { }
        }
        if (microDllStream == null) {
            throw new IOException("缺少极速微内核载荷文件，请重试开启");
        }
        File tmpDll = new File(tempDir, "speed-micro.dll.staging");
        try {
            receive(microDllStream, tmpDll, PayloadSpec.SPEED_MICRO_SHA256);
            copy(tmpDll, dllTarget);
            if (!hash(dllTarget).equals(PayloadSpec.SPEED_MICRO_SHA256)) {
                throw new IOException("写入极速微内核后 SHA-256 校验失败");
            }
            ensureWorldReadableFile(dllTarget);
        } finally {
            tmpDll.delete();
        }
    }

    private void writeSpeedConfig(File filesRoot, boolean enabled, double scale, boolean protectThinking, long updatedAt) throws IOException {
        File xingshuDir = new File(filesRoot, "xingshu");
        if (!xingshuDir.isDirectory() && !xingshuDir.mkdirs() && !xingshuDir.isDirectory()) {
            throw new IOException("无法创建游戏 xingshu 目录：" + xingshuDir.getAbsolutePath());
        }
        ensureWorldReadableDir(xingshuDir);
        double cleanScale = Math.round(clampDouble(scale, 0.5, 10.0) * 100.0) / 100.0;
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("enabled", enabled);
        cfg.put("scale", cleanScale);
        cfg.put("protectThinking", protectThinking);
        cfg.put("updatedAt", updatedAt > 0L ? updatedAt : System.currentTimeMillis());
        File cfgFile = new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_CONFIG_REL);
        writeTextFileAtomic(cfgFile, MiniJson.stringify(cfg));
        ensureWorldReadableFile(cfgFile);
    }

    synchronized String manageSpeedEngine(String packageName, String op, String payloadJson, InputStream microDllStream) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (op == null || !op.matches("status|apply|restore")) {
                throw new IllegalArgumentException("极速引擎操作无效");
            }
            File filesRoot = GamePackageCatalog.filesRoot(pkg);
            File speedRoot = GamePackageCatalog.speedMicroRoot(pkg);
            if (!filesRoot.isDirectory()) {
                if ("status".equals(op)) {
                    Map<String, Object> missing = buildSpeedEngineStatusMap(
                        pkg, filesRoot, speedRoot, null, NativeSpeedMicroBundlePatcher.BUNDLE_MISSING, false
                    );
                    return MiniJson.stringify(missing);
                }
                throw new IOException("未找到该渠道游戏数据目录，请先启动一次游戏进入大厅后再试。");
            }

            boolean isRunning = false;
            try { isRunning = running(pkg); } catch (Exception ignored) { }

            NativeSpeedMicroBundlePatcher.BundleLocation loc = NativeSpeedMicroBundlePatcher.locateActiveAssemblyBundle(filesRoot);
            if (loc == null) {
                if ("status".equals(op)) {
                    Map<String, Object> missing = buildSpeedEngineStatusMap(
                        pkg, filesRoot, speedRoot, null, NativeSpeedMicroBundlePatcher.BUNDLE_MISSING, isRunning
                    );
                    return MiniJson.stringify(missing);
                }
                throw new IOException("未在游戏目录中找到官方热更资源包，请先启动游戏完成资源更新并进入大厅一次后再试。");
            }

            String targetSha = hash(loc.bundleFile);
            int bundleState = detectSpeedBundleStateFast(pkg, loc, targetSha);

            if ("status".equals(op)) {
                Map<String, Object> status = buildSpeedEngineStatusMap(pkg, filesRoot, speedRoot, loc, bundleState, isRunning);
                return MiniJson.stringify(status);
            }

            if (!speedRoot.isDirectory() && !speedRoot.mkdirs() && !speedRoot.isDirectory()) {
                throw new IOException("无法创建极速引擎备份目录");
            }

            if ("apply".equals(op)) {
                Map<String, Object> req = payloadJson == null || payloadJson.trim().isEmpty()
                    ? Collections.emptyMap()
                    : MiniJson.parseObject(payloadJson);
                boolean reqEnabled = MiniJson.boolField(req, "enabled", false);
                double reqScale = clampDouble(doubleField(req, "scale", 3.0), 0.5, 10.0);
                boolean reqProtect = MiniJson.boolField(req, "protectThinking", true);
                long reqUpdatedAt = MiniJson.longField(req, "updatedAt", System.currentTimeMillis());

                if (bundleState == NativeSpeedMicroBundlePatcher.BUNDLE_FULL_XINGSHU) {
                    throw new IOException("当前渠道已安装完整星枢核心框架（已自带游戏变速与 20 项模块），独立极速引擎与之互斥；如需改用无框架纯加速，请先在「模组」页卸载星枢框架还原官方原版。");
                }

                if (bundleState == NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO) {
                    // Live hot-update path: allowed even while the game is running!
                    ensureMicroDllInstalled(filesRoot, microDllStream, speedRoot);
                    writeSpeedConfig(filesRoot, reqEnabled, reqScale, reqProtect, reqUpdatedAt);
                    Map<String, Object> status = buildSpeedEngineStatusMap(pkg, filesRoot, speedRoot, loc, bundleState, isRunning);
                    status.put("liveUpdated", Boolean.TRUE);
                    return MiniJson.stringify(status);
                }

                if (bundleState == NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA) {
                    if (!reqEnabled) {
                        if (new File(filesRoot, NativeSpeedMicroBundlePatcher.SPEED_CONFIG_REL).isFile()) {
                            writeSpeedConfig(filesRoot, false, reqScale, reqProtect, reqUpdatedAt);
                        }
                        Map<String, Object> status = buildSpeedEngineStatusMap(pkg, filesRoot, speedRoot, loc, bundleState, isRunning);
                        return MiniJson.stringify(status);
                    }

                    // First-time on-device cross-version auto-adaptation patch
                    if (running(pkg)) {
                        throw new IOException("首次开启独立极速引擎需要自动适配当前版本热更包，请先完全退出游戏后再开启；适配完成后即可在游戏运行中随时切回本页实时调速。");
                    }

                    try (RandomAccessFile guard = new RandomAccessFile(new File(speedRoot, "transaction.lock"), "rw");
                         FileLock lock = guard.getChannel().tryLock()) {
                        if (lock == null) throw new IOException("另一个极速引擎操作正在进行，请稍后重试");
                        if (running(pkg)) {
                            throw new IOException("游戏已启动，请退出后再开启极速引擎");
                        }
                        probe(loc.bundleFile);

                        byte[] origBytes = NativeSpeedMicroBundlePatcher.readFileLimited(loc.bundleFile, 64 * 1024 * 1024);
                        int verifiedState = NativeSpeedMicroBundlePatcher.inspectBundleBytes(origBytes);
                        if (verifiedState == NativeSpeedMicroBundlePatcher.BUNDLE_FULL_XINGSHU) {
                            throw new IOException("当前渠道已安装完整星枢核心框架，请先还原原版再开启独立极速引擎");
                        }
                        if (verifiedState == NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO) {
                            ensureMicroDllInstalled(filesRoot, microDllStream, speedRoot);
                            writeSpeedConfig(filesRoot, true, reqScale, reqProtect, reqUpdatedAt);
                            Map<String, Object> status = buildSpeedEngineStatusMap(
                                pkg, filesRoot, speedRoot, loc, NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO, false
                            );
                            return MiniJson.stringify(status);
                        }
                        if (verifiedState != NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA) {
                            throw new IOException("未能在当前热更包中识别官方核心程序集，无法启用极速引擎");
                        }

                        File backupDir = speedMicroBackupDir(speedRoot, loc.bundleRelativePath);
                        if (!backupDir.isDirectory() && !backupDir.mkdirs() && !backupDir.isDirectory()) {
                            throw new IOException("无法创建版本备份目录");
                        }
                        ensureMicroDllInstalled(filesRoot, microDllStream, backupDir);

                        NativeSpeedMicroBundlePatcher.PatchResult pr = NativeSpeedMicroBundlePatcher.patchBundleBytes(origBytes);
                        File vanillaBackup = new File(backupDir, "vanilla.__data");
                        NativeSpeedMicroBundlePatcher.writeFileAtomic(vanillaBackup, origBytes);
                        if (!hash(vanillaBackup).equals(pr.originalSha256)) {
                            throw new IOException("原版备份校验失败，未修改游戏文件");
                        }

                        File patchedStaging = new File(backupDir, "patched.staging");
                        try {
                            NativeSpeedMicroBundlePatcher.writeFileAtomic(patchedStaging, pr.patchedBundle);
                            if (!hash(patchedStaging).equals(pr.patchedSha256)) {
                                throw new IOException("适配产物校验失败，未修改游戏文件");
                            }
                            writeSpeedConfig(filesRoot, true, reqScale, reqProtect, reqUpdatedAt);

                            Map<String, Object> meta = new LinkedHashMap<>();
                            meta.put("packageName", pkg);
                            meta.put("bundleRelativePath", loc.bundleRelativePath);
                            meta.put("catalogVersion", loc.catalogVersion);
                            meta.put("gameVersion", readInstalledGameVersionBestEffort(pkg));
                            meta.put("vanillaSha256", pr.originalSha256);
                            meta.put("patchedSha256", pr.patchedSha256);
                            meta.put("patchedAt", System.currentTimeMillis());
                            writeTextFileAtomic(new File(backupDir, "meta.json"), MiniJson.stringify(meta));

                            if (running(pkg)) {
                                throw new IOException("适配期间游戏已启动，已中止写入，未修改游戏文件");
                            }
                            try {
                                // Overwrite existing inode in-place to preserve game UID & SELinux context.
                                copy(patchedStaging, loc.bundleFile);
                                if (!hash(loc.bundleFile).equals(pr.patchedSha256)) {
                                    throw new IOException("写入后 SHA-256 校验失败");
                                }
                            } catch (Exception writeErr) {
                                copy(vanillaBackup, loc.bundleFile);
                                if (!hash(loc.bundleFile).equals(pr.originalSha256)) {
                                    throw new IOException("写入及回滚均失败，请在游戏内执行资源修复");
                                }
                                throw new IOException("写入极速引擎失败，已自动回滚至原版：" + writeErr.getMessage());
                            }
                        } finally {
                            patchedStaging.delete();
                        }

                        Map<String, Object> status = buildSpeedEngineStatusMap(
                            pkg, filesRoot, speedRoot, loc, NativeSpeedMicroBundlePatcher.BUNDLE_SPEED_MICRO, false
                        );
                        status.put("justPatched", Boolean.TRUE);
                        return MiniJson.stringify(status);
                    }
                }

                throw new IOException("当前热更资源包状态异常，无法启用极速引擎");
            }

            // op == "restore"
            if (bundleState == NativeSpeedMicroBundlePatcher.BUNDLE_FULL_XINGSHU) {
                throw new IOException("当前安装的是完整星枢核心框架，请前往「模组」页卸载并还原官方原版。");
            }
            if (bundleState == NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA) {
                cleanupSpeedMicroFiles(filesRoot);
                Map<String, Object> status = buildSpeedEngineStatusMap(
                    pkg, filesRoot, speedRoot, loc, NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA, isRunning
                );
                status.put("restored", Boolean.TRUE);
                return MiniJson.stringify(status);
            }
            if (running(pkg)) {
                throw new IOException("卸载独立极速引擎并还原纯净原版需要先完全退出游戏后再试。");
            }
            try (RandomAccessFile guard = new RandomAccessFile(new File(speedRoot, "transaction.lock"), "rw");
                 FileLock lock = guard.getChannel().tryLock()) {
                if (lock == null) throw new IOException("另一个极速引擎操作正在进行，请稍后重试");
                if (running(pkg)) throw new IOException("游戏已启动，请退出后再还原原版");

                File backupDir = speedMicroBackupDir(speedRoot, loc.bundleRelativePath);
                File metaFile = new File(backupDir, "meta.json");
                File vanillaBackup = new File(backupDir, "vanilla.__data");
                String expectedVanillaSha = "";
                File chosenBackup = null;

                if (metaFile.isFile() && vanillaBackup.isFile()) {
                    try {
                        Map<String, Object> meta = MiniJson.parseObject(readUtf8File(metaFile, 64 * 1024));
                        String sha = MiniJson.stringField(meta, "vanillaSha256");
                        if (sha.length() == 64 && hash(vanillaBackup).equals(sha)
                                && NativeSpeedMicroBundlePatcher.inspectBundleFile(vanillaBackup) == NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA) {
                            chosenBackup = vanillaBackup;
                            expectedVanillaSha = sha;
                        }
                    } catch (Exception ignored) { }
                }
                if (chosenBackup == null) {
                    final CoreRuntimeSpec spec = this.activeSpec;
                    if (spec.bundleRelativePath.equals(loc.bundleRelativePath)) {
                        try {
                            File officialBackup = new File(GamePackageCatalog.backupRoot(pkg, spec.vanillaSha256), "official.__data");
                            if (officialBackup.isFile() && hash(officialBackup).equals(spec.vanillaSha256)) {
                                chosenBackup = officialBackup;
                                expectedVanillaSha = spec.vanillaSha256;
                            }
                        } catch (Exception ignored) { }
                    }
                }
                if (chosenBackup == null) {
                    throw new IOException("未找到该版本的原版热更备份，请在游戏登录界面点击「资源修复」恢复纯净原版。");
                }

                probe(loc.bundleFile);
                copy(chosenBackup, loc.bundleFile);
                if (!hash(loc.bundleFile).equals(expectedVanillaSha)) {
                    throw new IOException("还原原版后 SHA-256 校验失败，请使用游戏内资源修复。");
                }
                cleanupSpeedMicroFiles(filesRoot);
                Map<String, Object> status = buildSpeedEngineStatusMap(
                    pkg, filesRoot, speedRoot, loc, NativeSpeedMicroBundlePatcher.BUNDLE_VANILLA, false
                );
                status.put("restored", Boolean.TRUE);
                return MiniJson.stringify(status);
            }
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", friendly(e)));
        }
    }

    private static double doubleField(Map<String, Object> map, String key, double fallback) {
        if (map == null || key == null) return fallback;
        Object val = map.get(key);
        if (val instanceof Number) return ((Number) val).doubleValue();
        if (val instanceof String) {
            try { return Double.parseDouble((String) val); } catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    private static double clampDouble(double val, double min, double max) {
        if (Double.isNaN(val) || Double.isInfinite(val)) return min;
        return Math.max(min, Math.min(max, val));
    }

    private static int countPngFiles(File dir) {
        if (dir == null || !dir.isDirectory()) return 0;
        File[] children = dir.listFiles();
        if (children == null) return 0;
        int count = 0;
        for (File c : children) {
            if (c.isDirectory()) count += countPngFiles(c);
            else if (c.isFile() && c.getName().toLowerCase(Locale.ROOT).endsWith(".png")) count++;
        }
        return count;
    }

    private static String readUtf8File(File file, int maxBytes) throws IOException {
        if (file.length() > maxBytes) throw new IOException("文件过大");
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void writeTextFileAtomic(File target, String content) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
            try { out.getFD().sync(); } catch (IOException ignored) { }
        }
        if (target.exists()) target.delete();
        if (!tmp.renameTo(target)) {
            copy(tmp, target);
            tmp.delete();
        }
        ensureWorldReadableWritableFile(target);
    }

    private void checkGame(String pkg, GamePackageCatalog.ChannelMeta meta, CoreRuntimeSpec spec) throws Exception {
        String dump = command("/system/bin/dumpsys", "package", pkg);
        String ver = GamePackageCatalog.extractVersionName(dump);
        if (!spec.gameVersion.equals(ver)) {
            throw new IOException("仅适配 " + spec.gameVersion + " 版本（" + meta.label + " " + pkg + " 当前为 "
                + (ver.isEmpty() ? "未安装/未检测到版本" : ver) + "），请勿使用于其他版本或分身目录");
        }
    }

    private void probe(File target) throws Exception {
        try (RandomAccessFile test = new RandomAccessFile(target, "rw")) {
            test.length();
        }
    }

    private boolean running(String pkg) throws Exception {
        String ps = command("/system/bin/ps", "-A");
        // Android 17+ / certain toybox builds may truncate ps -A NAME column to 15-char COMM;
        // cross-check full PID+ARGS (argv[0] only!) and pidof so backgrounded games are never missed,
        // without ever matching LocalInstallerMain's own command-line arguments.
        String psArgs = commandBestEffort(131072, "/system/bin/ps", "-A", "-o", "PID,ARGS");
        String pids = commandBestEffort(4096, "/system/bin/pidof", pkg).trim();
        return isPackageRunning(ps, psArgs, pids, pkg, currentProcessId());
    }

    private static int currentProcessId() {
        try {
            return android.os.Process.myPid();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    static boolean matchesProcessNameToken(String token, String pkg) {
        if (token == null || pkg == null || pkg.isEmpty()) return false;
        if (token.equals(pkg)) return true;
        return token.startsWith(pkg) && token.length() > pkg.length() && token.charAt(pkg.length()) == ':';
    }

    static boolean matchesPsStandardOutput(String psOut, String pkg, int selfPid) {
        if (psOut == null || psOut.isEmpty() || pkg == null || pkg.isEmpty()) return false;
        int cmdCol = -1;
        int pidCol = -1;
        boolean sawHeader = false;
        for (String rawLine : psOut.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            String[] tokens = line.split("\\s+");
            if (!sawHeader) {
                sawHeader = true;
                boolean looksLikeHeader = false;
                for (int i = 0; i < tokens.length; i++) {
                    String h = tokens[i].toUpperCase(Locale.ROOT);
                    if ("PID".equals(h)) {
                        pidCol = i;
                        looksLikeHeader = true;
                    } else if ("NAME".equals(h) || "CMD".equals(h) || "COMMAND".equals(h) || "ARGS".equals(h)) {
                        cmdCol = i;
                        looksLikeHeader = true;
                    }
                }
                if (looksLikeHeader) continue;
            }
            if (selfPid > 0 && pidCol >= 0 && pidCol < tokens.length) {
                if (String.valueOf(selfPid).equals(tokens[pidCol])) continue;
            }
            if (cmdCol >= 0 && cmdCol < tokens.length) {
                if (matchesProcessNameToken(tokens[cmdCol], pkg)) return true;
                continue;
            }
            for (int i = 2; i + 1 < tokens.length; i++) {
                String t = tokens[i];
                if (t.length() == 1 && "RSDZTtIXW".indexOf(t.charAt(0)) >= 0) {
                    if (matchesProcessNameToken(tokens[i + 1], pkg)) return true;
                    break;
                }
            }
        }
        return false;
    }

    static boolean matchesPsArgsOutput(String psArgs, String pkg, int selfPid) {
        if (psArgs == null || psArgs.isEmpty() || pkg == null || pkg.isEmpty()) return false;
        for (String rawLine : psArgs.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            String[] tokens = line.split("\\s+");
            if (tokens.length == 0) continue;
            String first = tokens[0];
            String upper = first.toUpperCase(Locale.ROOT);
            if ("PID".equals(upper) || "ARGS".equals(upper) || "CMD".equals(upper) || "COMMAND".equals(upper) || "NAME".equals(upper)) {
                continue;
            }
            String argv0 = first;
            if (first.matches("\\d+")) {
                if (selfPid > 0 && String.valueOf(selfPid).equals(first)) continue;
                if (tokens.length < 2) continue;
                argv0 = tokens[1];
            }
            if (matchesProcessNameToken(argv0, pkg)) return true;
        }
        return false;
    }

    static boolean matchesPidofOutput(String pids, int selfPid) {
        if (pids == null || pids.isEmpty()) return false;
        for (String tok : pids.trim().split("\\s+")) {
            if (!tok.matches("\\d+")) continue;
            if (selfPid > 0 && String.valueOf(selfPid).equals(tok)) continue;
            return true;
        }
        return false;
    }

    static boolean isPackageRunning(String psOut, String psArgsOut, String pidofOut, String pkg, int selfPid) {
        if (matchesPsStandardOutput(psOut, pkg, selfPid)) return true;
        if (matchesPsArgsOutput(psArgsOut, pkg, selfPid)) return true;
        return matchesPidofOutput(pidofOut, selfPid);
    }

    private static String command(String... args) throws Exception {
        Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try {
                byte[] b = new byte[8192];
                int n;
                while ((n = p.getInputStream().read(b)) != -1) bytes.write(b, 0, n);
            } catch (IOException ignored) { }
        });
        reader.start();
        if (!p.waitFor(15, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IOException("系统检查超时");
        }
        reader.join(2000);
        if (p.exitValue() != 0) throw new IOException("系统拒绝检查游戏权限");
        return bytes.toString("UTF-8");
    }

    private static String commandBestEffort(int maxTailBytes, String... args) {
        try {
            Process p = new ProcessBuilder(args).redirectErrorStream(true).start();
            Deque<byte[]> chunks = new ArrayDeque<>();
            final int[] total = { 0 };
            Thread reader = new Thread(() -> {
                try {
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = p.getInputStream().read(b)) != -1) {
                        chunks.addLast(Arrays.copyOf(b, n));
                        total[0] += n;
                        while (total[0] > maxTailBytes && chunks.size() > 1) {
                            total[0] -= chunks.removeFirst().length;
                        }
                    }
                } catch (IOException ignored) { }
            });
            reader.start();
            if (!p.waitFor(12, TimeUnit.SECONDS)) {
                p.destroyForcibly();
            }
            reader.join(2000);
            if (reader.isAlive()) return "";
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(256, total[0]));
            for (byte[] chunk : chunks) {
                out.write(chunk, 0, chunk.length);
            }
            return out.toString("UTF-8");
        } catch (Exception ignored) {
            return "";
        }
    }

    private static void receive(InputStream fd, File target, String sha) throws Exception {
        if (fd == null) throw new IOException("缺少安装文件");
        try (InputStream in = fd; FileOutputStream out = new FileOutputStream(target)) {
            transfer(in, out);
            out.getFD().sync();
        }
        if (!hash(target).equals(sha)) throw new IOException("安装包损坏，SHA256 不匹配，未修改游戏");
    }

    private static void copy(File source, File destination) throws IOException {
        try (InputStream in = new FileInputStream(source); FileOutputStream out = new FileOutputStream(destination)) {
            transfer(in, out);
            out.getFD().sync();
        }
    }

    private static void transfer(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) != -1) out.write(b, 0, n);
    }

    private static String hash(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) != -1) digest.update(b, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
        return hex.toString();
    }

    private static String friendly(Exception error) {
        String message = String.valueOf(error.getMessage());
        if (message.contains("Permission denied") || message.contains("EACCES") || message.contains("Operation not permitted")) {
            return "系统仍拒绝目录读写。请检查无线调试授权；小米可检查开发者选项的“USB 调试（安全设置）”。未修改游戏，请保留检查结果反馈。\n" + message;
        }
        return message;
    }
}
