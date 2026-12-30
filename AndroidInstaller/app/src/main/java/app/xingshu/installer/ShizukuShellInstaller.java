package app.xingshu.installer;

import android.content.Context;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/**
 * Direct Shizuku shell transport backed by {@link IShizukuService#newProcess}.
 *
 * <p>Implements {@link IInstaller} via the same allowlisted {@link LocalInstallerMain}
 * entry point used by {@link LocalAdbInstaller} and {@link RootInstaller}. This completely
 * bypasses Shizuku's {@code UserService} ({@code LoadedApk.makeApplicationInner}) which can
 * hang or crash on HyperOS and Android 15–17 devices while preserving full Shizuku security.
 */
final class ShizukuShellInstaller extends IInstaller.Stub {
    private final Context context;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private volatile boolean connected;
    private volatile int resolvedUid = -1;
    private String lastSyncedSpecJson;

    ShizukuShellInstaller(Context context) {
        this.context = context.getApplicationContext();
    }

    boolean connected() {
        return connected && Shizuku.pingBinder();
    }

    int resolvedUid() {
        return resolvedUid;
    }

    synchronized void connect() throws Exception {
        connected = false;
        resolvedUid = -1;
        lastSyncedSpecJson = null;
        IShizukuService service = requireService();
        ShellResult res = execRemote(service, "id -u", 15000L, null);
        String out = res.stdout.trim();
        if (res.exitCode != 0 || (!"2000".equals(out) && !"0".equals(out))) {
            String detail = out.isEmpty() ? ("退出码 " + res.exitCode) : out.replace('\n', ' ');
            throw new IOException("Shizuku 进程未返回有效特权身份（" + detail + "）");
        }
        resolvedUid = Integer.parseInt(out);
        connected = true;
    }

    void close() {
        connected = false;
        lastSyncedSpecJson = null;
        try {
            timer.shutdownNow();
        } catch (Throwable ignored) { }
    }

    @Override
    public void destroy() {
        close();
    }

    @Override
    public synchronized String setCoreSpec(String specJson) {
        try {
            if (specJson == null || specJson.trim().isEmpty()) {
                return MiniJson.stringify(Collections.singletonMap("error", "核心清单内容为空"));
            }
            CoreRuntimeSpec parsed = CoreRuntimeSpec.parseAndValidate(specJson, "shizuku");
            String canonical = parsed.toCanonicalJson();
            if (!canonical.equals(lastSyncedSpecJson)) {
                File cacheDir = context.getCacheDir();
                if (cacheDir != null && !cacheDir.isDirectory()) cacheDir.mkdirs();
                File tmp = File.createTempFile("xingshu-shizuku-spec-", ".json", cacheDir);
                try {
                    try (FileOutputStream out = new FileOutputStream(tmp)) {
                        out.write(canonical.getBytes(StandardCharsets.UTF_8));
                        out.flush();
                    }
                    pushFile(tmp, "core-spec.json");
                    lastSyncedSpecJson = canonical;
                } finally {
                    tmp.delete();
                }
            }
            return MiniJson.stringify(Collections.singletonMap("ok", Boolean.TRUE));
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "同步核心组件清单失败")));
        }
    }

    @Override
    public synchronized String scanPackages() {
        try {
            return operation("scan", null, null, null);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "扫描渠道失败")));
        }
    }

    @Override
    public synchronized String inspect(String packageName) {
        try {
            return operation("inspect", GamePackageCatalog.requireValidPackageName(packageName), null, null);
        } catch (Exception e) {
            return "检查未通过：" + safeMsg(e, "检查失败");
        }
    }

    @Override
    public synchronized String apply(
            String packageName,
            boolean restore,
            String conflictHash,
            ParcelFileDescriptor candidate,
            ParcelFileDescriptor vanilla
    ) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            shell("mkdir -p " + quote(LocalInstallerMain.STAGING), 20000L);
            try {
                if (vanilla != null) {
                    pushPfd(vanilla, "vanilla.__data");
                }
                if (!restore && candidate != null) {
                    pushPfd(candidate, "candidate.__data");
                } else if (candidate != null) {
                    closeQuietly(candidate);
                }
                String op = restore
                    ? "restore"
                    : (conflictHash == null ? "install" : "install-conflict:" + conflictHash);
                return operation(op, pkg, null, null);
            } finally {
                cleanupStaged("vanilla.__data", "candidate.__data");
            }
        } catch (Exception e) {
            closeQuietly(candidate);
            closeQuietly(vanilla);
            return "未完成：" + safeMsg(e, "安装核心失败");
        }
    }

    @Override
    public synchronized String readChannelLogcat() {
        try {
            return operation("channel-logcat", null, null, null);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "读取日志失败")));
        }
    }

    @Override
    public synchronized String launchGame(String packageName) {
        try {
            return operation("launch", GamePackageCatalog.requireValidPackageName(packageName), null, null);
        } catch (Exception e) {
            return "启动失败：" + safeMsg(e, "启动游戏失败");
        }
    }

    @Override
    public synchronized String writeGameHandoff(String packageName, String payloadJson) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            String b64 = Base64.getEncoder().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            return operation("handoff", pkg, b64, null);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "写入登录同步凭据失败")));
        }
    }

    @Override
    public synchronized String installModPack(String packageName, String metaJson, ParcelFileDescriptor modZip) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (modZip == null) throw new IOException("缺少待安装的 Mod 压缩包");
            String b64 = Base64.getEncoder().encodeToString(metaJson.getBytes(StandardCharsets.UTF_8));
            shell("mkdir -p " + quote(LocalInstallerMain.STAGING), 20000L);
            try {
                pushPfd(modZip, "mod.zip");
                return operation("install-mod", pkg, b64, null);
            } finally {
                cleanupStaged("mod.zip");
            }
        } catch (Exception e) {
            closeQuietly(modZip);
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "安装模组失败")));
        }
    }

    @Override
    public synchronized String listInstalledMods(String packageName) {
        try {
            return operation("list-mods", GamePackageCatalog.requireValidPackageName(packageName), null, null);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "读取已安装模组失败")));
        }
    }

    @Override
    public synchronized String removeModPack(String packageName, String modId) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (modId == null || !modId.matches("[A-Za-z0-9._-]{1,120}")) {
                throw new IllegalArgumentException("模组标识无效");
            }
            return operation("remove-mod", pkg, modId, null);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "卸载模组失败")));
        }
    }

    @Override
    public synchronized String setOfficialModules(String packageName, String moduleIdsCsv, boolean enable, boolean remove) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (moduleIdsCsv == null || !moduleIdsCsv.matches(InstallerEngine.MODULE_IDS_PATTERN)) {
                throw new IllegalArgumentException("官方模块参数无效");
            }
            if (FastModuleShell.canUseFastShell(moduleIdsCsv, remove)) {
                try {
                    String cmd = FastModuleShell.buildToggleCommand(pkg, moduleIdsCsv, enable);
                    String out = shell(cmd, 15000L);
                    String fastJson = FastModuleShell.parseShellOutputToJson(out);
                    if (fastJson != null) return fastJson;
                } catch (Exception ignored) {
                    // Fall through to full app_process engine on any unexpected shell error.
                }
            }
            String mode = remove ? "remove" : (enable ? "enable" : "disable");
            return operation("set-official-modules", pkg, mode, moduleIdsCsv);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "调整官方功能模块失败")));
        }
    }

    @Override
    public synchronized String manageCustomize(String packageName, String op, String payloadJson) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (op == null || !op.matches("[a-z0-9_]{1,40}")) {
                throw new IllegalArgumentException("自定义操作名无效");
            }
            String raw = payloadJson == null || payloadJson.trim().isEmpty() ? "{}" : payloadJson;
            String b64 = Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
            return operation("customize-op", pkg, op, b64);
        } catch (Exception e) {
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "自定义配置操作失败")));
        }
    }

    @Override
    public synchronized String importCustomizeFile(
            String packageName, String targetKind, String fileName, ParcelFileDescriptor dataFd
    ) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (targetKind == null || !targetKind.matches("[a-z0-9_]{1,32}")) {
                throw new IllegalArgumentException("自定义目录类型无效");
            }
            if (dataFd == null) throw new IllegalArgumentException("待导入文件不存在");
            String b64Name = Base64.getEncoder().encodeToString((fileName == null ? "" : fileName).getBytes(StandardCharsets.UTF_8));
            shell("mkdir -p " + quote(LocalInstallerMain.STAGING), 20000L);
            try {
                pushPfd(dataFd, "customize_import.bin");
                return operation("customize-import", pkg, targetKind, b64Name);
            } finally {
                cleanupStaged("customize_import.bin");
            }
        } catch (Exception e) {
            closeQuietly(dataFd);
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "导入自定义文件失败")));
        }
    }

    @Override
    public synchronized String manageSpeedEngine(
            String packageName, String op, String payloadJson, ParcelFileDescriptor microDllFd
    ) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (op == null || !op.matches("status|apply|restore")) {
                throw new IllegalArgumentException("极速引擎操作无效");
            }
            String raw = payloadJson == null || payloadJson.trim().isEmpty() ? "{}" : payloadJson;
            String b64 = Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
            if (!"apply".equals(op) || microDllFd == null) {
                closeQuietly(microDllFd);
                return operation("speed-engine", pkg, op, b64);
            }
            shell("mkdir -p " + quote(LocalInstallerMain.STAGING), 20000L);
            try {
                pushPfd(microDllFd, "speed_micro.bin");
                return operation("speed-engine", pkg, op, b64);
            } finally {
                cleanupStaged("speed_micro.bin");
            }
        } catch (Exception e) {
            closeQuietly(microDllFd);
            return MiniJson.stringify(Collections.singletonMap("error", safeMsg(e, "操作极速引擎失败")));
        }
    }

    @Override
    public synchronized String replaceCoreManual(String packageName, ParcelFileDescriptor bundleFd) {
        try {
            String pkg = GamePackageCatalog.requireValidPackageName(packageName);
            if (bundleFd == null) throw new IOException("缺少待替换的核心插件文件");
            shell("mkdir -p " + quote(LocalInstallerMain.STAGING), 20000L);
            try {
                pushPfd(bundleFd, "manual_core.__data");
                return operation("manual-core", pkg, null, null);
            } finally {
                cleanupStaged("manual_core.__data");
            }
        } catch (Exception e) {
            closeQuietly(bundleFd);
            return "未完成：" + safeMsg(e, "手动替换核心文件失败");
        }
    }

    private String operation(String operation, String packageName, String extraArg, String extraArg2) throws Exception {
        String cmd = "CLASSPATH=" + quote(context.getApplicationInfo().sourceDir)
            + " /system/bin/app_process / app.xingshu.installer.LocalInstallerMain " + quote(operation);
        if (packageName != null && !packageName.isEmpty()) {
            cmd += " " + quote(GamePackageCatalog.requireValidPackageName(packageName));
        }
        if (extraArg != null && !extraArg.isEmpty()) {
            cmd += " " + quote(extraArg);
        }
        if (extraArg2 != null && !extraArg2.isEmpty()) {
            cmd += " " + quote(extraArg2);
        }
        String output = shell(cmd, 180000L);
        String marker = "XINGSHU_RESULT:";
        for (String line : output.split("[\\r\\n]+")) {
            if (line.startsWith(marker)) {
                return new String(Base64.getDecoder().decode(line.substring(marker.length()).trim()), StandardCharsets.UTF_8);
            }
        }
        throw new IOException("Shizuku 授权进程未返回结果：" + output.substring(0, Math.min(output.length(), 1200)));
    }

    private String shell(String command, long timeoutMs) throws Exception {
        IShizukuService service = requireService();
        ShellResult res = execRemote(service, command, timeoutMs, null);
        if (res.exitCode != 0 && res.stdout.trim().isEmpty()) {
            throw new IOException("Shizuku 命令执行失败（退出码 " + res.exitCode + "）");
        }
        return res.stdout;
    }

    private void pushFile(File localFile, String remoteName) throws Exception {
        RootInstaller.validateRemoteFileName(remoteName);
        try (InputStream in = new FileInputStream(localFile)) {
            pushStream(in, remoteName);
        }
    }

    private void pushPfd(ParcelFileDescriptor pfd, String remoteName) throws Exception {
        RootInstaller.validateRemoteFileName(remoteName);
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            pushStream(in, remoteName);
        }
    }

    private void pushStream(InputStream stdinStream, String remoteName) throws Exception {
        IShizukuService service = requireService();
        String dest = LocalInstallerMain.STAGING + "/" + remoteName;
        String cmd = "mkdir -p " + quote(LocalInstallerMain.STAGING)
            + " && cat > " + quote(dest)
            + " && chmod 600 " + quote(dest);
        ShellResult res = execRemote(service, cmd, 120000L, stdinStream);
        if (res.exitCode != 0) {
            throw new IOException("Shizuku 写入暂存文件失败：" + res.stdout.trim());
        }
    }

    private void cleanupStaged(String... names) {
        try {
            StringBuilder sb = new StringBuilder("rm -f");
            for (String n : names) {
                sb.append(' ').append(quote(LocalInstallerMain.STAGING + "/" + n));
            }
            shell(sb.toString(), 15000L);
        } catch (Exception ignored) { }
    }

    private static IShizukuService requireService() throws IOException {
        IBinder binder = Shizuku.getBinder();
        if (binder == null || !binder.pingBinder()) {
            throw new IOException("Shizuku 服务已断开，请确认 Shizuku 正在运行后重试");
        }
        IShizukuService service = IShizukuService.Stub.asInterface(binder);
        if (service == null) {
            throw new IOException("无法获取 Shizuku 服务接口");
        }
        return service;
    }

    private static final class ShellResult {
        final int exitCode;
        final String stdout;

        ShellResult(int exitCode, String stdout) {
            this.exitCode = exitCode;
            this.stdout = stdout;
        }
    }

    private ShellResult execRemote(
            IShizukuService service,
            String command,
            long timeoutMs,
            InputStream stdinStream
    ) throws Exception {
        IRemoteProcess proc = service.newProcess(new String[]{"/system/bin/sh", "-c", command}, null, null);
        if (proc == null) {
            throw new IOException("Shizuku 拒绝创建特权进程");
        }
        final boolean[] timedOut = { false };
        ScheduledFuture<?> deadline = timer.schedule(() -> {
            timedOut[0] = true;
            try { proc.destroy(); } catch (Throwable ignored) { }
        }, timeoutMs, TimeUnit.MILLISECONDS);

        final ByteArrayOutputStream stdoutBuf = new ByteArrayOutputStream();
        final ByteArrayOutputStream stderrBuf = new ByteArrayOutputStream();

        ParcelFileDescriptor inPfd = null;
        ParcelFileDescriptor errPfd = null;
        ParcelFileDescriptor outPfd = null;
        Thread stdoutReader = null;
        Thread stderrReader = null;
        try {
            inPfd = proc.getInputStream();
            errPfd = proc.getErrorStream();
            outPfd = proc.getOutputStream();

            final ParcelFileDescriptor fIn = inPfd;
            stdoutReader = new Thread(() -> drainPfd(fIn, stdoutBuf), "shizuku-stdout");
            stdoutReader.start();

            final ParcelFileDescriptor fErr = errPfd;
            stderrReader = new Thread(() -> drainPfd(fErr, stderrBuf), "shizuku-stderr");
            stderrReader.start();

            if (outPfd != null) {
                try (OutputStream procOut = new ParcelFileDescriptor.AutoCloseOutputStream(outPfd)) {
                    outPfd = null;
                    if (stdinStream != null) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = stdinStream.read(buf)) != -1) {
                            procOut.write(buf, 0, n);
                        }
                        procOut.flush();
                    }
                }
            }

            int code = proc.waitFor();
            stdoutReader.join(5000L);
            stderrReader.join(5000L);
            if (timedOut[0]) {
                throw new IOException("Shizuku 执行超时");
            }
            String combined = stdoutBuf.toString("UTF-8");
            String errText = stderrBuf.toString("UTF-8");
            if (!errText.isEmpty()) {
                combined = combined.isEmpty() ? errText : (combined + "\n" + errText);
            }
            return new ShellResult(code, combined);
        } finally {
            deadline.cancel(false);
            closeQuietly(outPfd);
            try { proc.destroy(); } catch (Throwable ignored) { }
            if (stdoutReader != null) {
                try { stdoutReader.join(1000L); } catch (InterruptedException ignored) { }
            }
            if (stderrReader != null) {
                try { stderrReader.join(1000L); } catch (InterruptedException ignored) { }
            }
        }
    }

    private static void drainPfd(ParcelFileDescriptor pfd, ByteArrayOutputStream target) {
        if (pfd == null) return;
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                target.write(buf, 0, n);
            }
        } catch (Throwable ignored) { }
    }

    private static void closeQuietly(ParcelFileDescriptor pfd) {
        if (pfd == null) return;
        try {
            pfd.close();
        } catch (Throwable ignored) { }
    }

    private static String safeMsg(Exception e, String fallback) {
        String msg = e == null ? null : e.getMessage();
        return (msg == null || msg.trim().isEmpty()) ? fallback : msg.trim();
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
