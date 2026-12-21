package app.xingshu.installer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Verifies Android PE community external plugin (.dll + companion assets) installation,
 * self-update cleanup, security sandboxing, conflict detection, and clean uninstall.
 */
public final class ExternalPluginInstallerTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private static void putU16Le(byte[] buf, int off, int val) {
        buf[off] = (byte) (val & 0xFF);
        buf[off + 1] = (byte) ((val >>> 8) & 0xFF);
    }

    private static void putU32Le(byte[] buf, int off, long val) {
        buf[off] = (byte) (val & 0xFFL);
        buf[off + 1] = (byte) ((val >>> 8) & 0xFFL);
        buf[off + 2] = (byte) ((val >>> 16) & 0xFFL);
        buf[off + 3] = (byte) ((val >>> 24) & 0xFFL);
    }

    private static void putU64Le(byte[] buf, int off, long val) {
        putU32Le(buf, off, val & 0xFFFFFFFFL);
        putU32Le(buf, off + 4, (val >>> 32) & 0xFFFFFFFFL);
    }

    /**
     * Synthesizes a minimal valid PE32 + .NET CLR + BSJB metadata DLL carrying the
     * given internal Assembly name so InstallerEngine's managed-assembly checks pass.
     */
    private static byte[] fakePeDll(String assemblyName) {
        byte[] out = new byte[1024];
        out[0] = 'M';
        out[1] = 'Z';
        int peOff = 0x80;
        putU32Le(out, 0x3C, peOff);

        // PE\0\0 header
        putU32Le(out, peOff, 0x00004550L);
        putU16Le(out, peOff + 6, 1); // NumberOfSections
        putU16Le(out, peOff + 20, 224); // SizeOfOptionalHeader (PE32)
        putU16Le(out, peOff + 22, 0x2002); // IMAGE_FILE_DLL | IMAGE_FILE_EXECUTABLE_IMAGE

        int optOff = peOff + 24;
        putU16Le(out, optOff, 0x010B); // PE32 magic
        putU32Le(out, optOff + 92, 16L); // NumberOfRvaAndSizes
        // DataDirectory[14] = CLR runtime header at RVA 0x2000, size 72
        putU32Le(out, optOff + 96 + 14 * 8, 0x2000L);
        putU32Le(out, optOff + 96 + 14 * 8 + 4, 72L);

        // Single .text section mapping RVA 0x2000..0x2200 -> file offset 0x200..0x400
        int secOff = optOff + 224;
        out[secOff] = '.';
        out[secOff + 1] = 't';
        out[secOff + 2] = 'e';
        out[secOff + 3] = 'x';
        out[secOff + 4] = 't';
        putU32Le(out, secOff + 8, 0x200L); // VirtualSize
        putU32Le(out, secOff + 12, 0x2000L); // VirtualAddress
        putU32Le(out, secOff + 16, 0x200L); // SizeOfRawData
        putU32Le(out, secOff + 20, 0x200L); // PointerToRawData

        // CLR header at file offset 0x200
        int clrOff = 0x200;
        putU32Le(out, clrOff, 72L); // cb
        putU32Le(out, clrOff + 8, 0x2060L); // MetaData RVA -> file offset 0x260
        putU32Le(out, clrOff + 12, 0x180L); // MetaData Size

        // BSJB metadata root at file offset 0x260
        int metaOff = 0x260;
        putU32Le(out, metaOff, 0x424A5342L); // 'BSJB'
        byte[] ver = "v4.0.30319\0\0".getBytes(StandardCharsets.US_ASCII);
        putU32Le(out, metaOff + 12, ver.length);
        System.arraycopy(ver, 0, out, metaOff + 16, ver.length);

        int hdrPos = metaOff + 16 + ver.length; // 0x27C (4-byte aligned)
        putU16Le(out, hdrPos + 2, 2); // 2 streams: #~ and #Strings
        int cur = hdrPos + 4; // 0x280

        // Stream 0: #~ at metaOff + 0x50 (0x2B0)
        putU32Le(out, cur, 0x50L);
        putU32Le(out, cur + 4, 0x40L);
        byte[] s0 = "#~\0\0".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(s0, 0, out, cur + 8, s0.length);
        cur += 8 + s0.length; // 0x28C

        // Stream 1: #Strings at metaOff + 0x90 (0x2F0)
        putU32Le(out, cur, 0x90L);
        putU32Le(out, cur + 4, 0x80L);
        byte[] s1 = "#Strings\0\0\0\0".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(s1, 0, out, cur + 8, s1.length);

        // #~ table header at 0x2B0: only Assembly table (0x20) with 1 row
        int tildeOff = metaOff + 0x50;
        out[tildeOff + 6] = 0; // small 2-byte heap indices
        putU64Le(out, tildeOff + 8, 1L << 0x20); // validMask
        putU32Le(out, tildeOff + 24, 1L); // rowCounts[0x20] = 1
        // Assembly row starts at tildeOff + 28; Name index sits at +16 + bIdx(2) = +18
        putU16Le(out, tildeOff + 28 + 18, 1);

        // #Strings heap at 0x2F0: index 0 is '\0', index 1 is assemblyName + '\0'
        int stringsOff = metaOff + 0x90;
        byte[] nameBytes = assemblyName.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(nameBytes, 0, out, stringsOff + 1, Math.min(nameBytes.length, 100));
        return out;
    }

    private File writeZip(String name, Map<String, byte[]> entries) throws Exception {
        File z = tmp.newFile(name);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(z))) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return z;
    }

    private static String sha256File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        return PayloadDownloadManager.hex(md.digest());
    }

    private static byte[] readBytes(File f) throws Exception {
        byte[] out = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < out.length) {
                int n = in.read(out, off, out.length - off);
                if (n < 0) break;
                off += n;
            }
        }
        return out;
    }

    private static String metaJson(String id, String name, String version, String sha, String kind) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("version", version);
        m.put("sha256", sha);
        m.put("installKind", kind);
        return MiniJson.stringify(m);
    }

    @Test
    public void installUpdateAndUninstallCommunityPluginArchiveMatchingLowHpMusicLayout() throws Exception {
        File filesRoot = tmp.newFolder("files-lowhp");
        File backups = tmp.newFolder("backups-lowhp");
        InstallerEngine engine = new InstallerEngine();

        byte[] dllV1 = fakePeDll("LOWHP-MUSIC-V1");
        byte[] mp3Low = "ID3-YUAI-DJ-DATA".getBytes(StandardCharsets.UTF_8);
        byte[] mp3Dead = "ID3-GUANYU-DATA".getBytes(StandardCharsets.UTF_8);
        byte[] readme = "安装说明文本".getBytes(StandardCharsets.UTF_8);

        Map<String, byte[]> v1 = new LinkedHashMap<>();
        v1.put("XingShu.LowHpMusic/XingShu.LowHpMusic.dll", dllV1);
        v1.put("XingShu.LowHpMusic/lowhp_yuai_dj.mp3", mp3Low);
        v1.put("XingShu.LowHpMusic/death_guanyu.mp3", mp3Dead);
        v1.put("安装说明.txt", readme);
        File zipV1 = writeZip("xingshu-lowhp-music-v1.0.zip", v1);
        String shaV1 = sha256File(zipV1);

        // 1. Install v1 (declared as external_archive just like Workshop seed!)
        Map<String, Object> r1 = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.community.lowhp-music", "半血雨爱DJ", "1.0.0", shaV1, "external_archive"),
            zipV1));
        assertEquals(Boolean.TRUE, r1.get("ok"));
        assertEquals("plugin_mod", MiniJson.stringField(r1, "installKind"));
        assertEquals(3L, MiniJson.longField(r1, "fileCount", 0L));
        assertEquals(1L, MiniJson.longField(r1, "pluginCount", 0L));

        File pluginsDir = new File(filesRoot, "xingshu/plugins");
        assertArrayEquals(dllV1, readBytes(new File(pluginsDir, "XingShu.LowHpMusic/XingShu.LowHpMusic.dll")));
        assertArrayEquals(mp3Low, readBytes(new File(pluginsDir, "XingShu.LowHpMusic/lowhp_yuai_dj.mp3")));
        assertArrayEquals(mp3Dead, readBytes(new File(pluginsDir, "XingShu.LowHpMusic/death_guanyu.mp3")));
        // Loose root readme outside plugin folder must NOT pollute xingshu/plugins/
        assertFalse(new File(pluginsDir, "安装说明.txt").exists());

        // Verify listInstalledMods reports plugin_mod cleanly
        Map<String, Object> listed = MiniJson.parseObject(engine.listInstalledModsForRoot(filesRoot, backups));
        assertEquals(Boolean.TRUE, listed.get("ok"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mods = (List<Map<String, Object>>) listed.get("mods");
        assertEquals(1, mods.size());
        assertEquals("plugin_mod", MiniJson.stringField(mods.get(0), "installKind"));
        assertEquals(3L, MiniJson.longField(mods.get(0), "declaredCount", 0L));
        assertEquals(3L, MiniJson.longField(mods.get(0), "presentCount", 0L));
        assertEquals(1L, MiniJson.longField(mods.get(0), "pluginCount", 0L));

        // 2. Self-update to v2 (updates DLL, drops death_guanyu.mp3, adds custom.json)
        byte[] dllV2 = fakePeDll("LOWHP-MUSIC-V2");
        byte[] cfgJson = "{\"vol\":0.8}".getBytes(StandardCharsets.UTF_8);
        Map<String, byte[]> v2 = new LinkedHashMap<>();
        v2.put("xingshu/plugins/XingShu.LowHpMusic/XingShu.LowHpMusic.dll", dllV2);
        v2.put("xingshu/plugins/XingShu.LowHpMusic/lowhp_yuai_dj.mp3", mp3Low);
        v2.put("xingshu/plugins/XingShu.LowHpMusic/config.json", cfgJson);
        File zipV2 = writeZip("xingshu-lowhp-music-v2.0.zip", v2);
        String shaV2 = sha256File(zipV2);

        Map<String, Object> r2 = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.community.lowhp-music", "半血雨爱DJ", "2.0.0", shaV2, "external_archive"),
            zipV2));
        assertEquals(Boolean.TRUE, r2.get("ok"));
        assertArrayEquals(dllV2, readBytes(new File(pluginsDir, "XingShu.LowHpMusic/XingShu.LowHpMusic.dll")));
        assertArrayEquals(cfgJson, readBytes(new File(pluginsDir, "XingShu.LowHpMusic/config.json")));
        // Stale file removed on self-update
        assertFalse(new File(pluginsDir, "XingShu.LowHpMusic/death_guanyu.mp3").exists());

        // Simulate runtime .disabled marker created in-game
        File disabledMarker = new File(pluginsDir, "XingShu.LowHpMusic/XingShu.LowHpMusic.dll.disabled");
        try (FileOutputStream fos = new FileOutputStream(disabledMarker)) {
            fos.write("disabled".getBytes(StandardCharsets.UTF_8));
        }

        // 3. Uninstall must reject while game is running
        Map<String, Object> remRunning = MiniJson.parseObject(engine.removeModPackForRoot(
            filesRoot, backups, true, "xingshu.community.lowhp-music"));
        assertFalse(Boolean.TRUE.equals(remRunning.get("ok")));

        // 4. Uninstall cleanly removes plugin files, .disabled marker, and prunes empty folder (keeping xingshu/plugins)
        Map<String, Object> rem = MiniJson.parseObject(engine.removeModPackForRoot(
            filesRoot, backups, false, "xingshu.community.lowhp-music"));
        assertEquals(Boolean.TRUE, rem.get("ok"));
        assertEquals("plugin_mod", MiniJson.stringField(rem, "installKind"));
        assertEquals(3L, MiniJson.longField(rem, "removedFiles", 0L));
        assertFalse(new File(pluginsDir, "XingShu.LowHpMusic").exists());
        assertTrue(pluginsDir.isDirectory());
    }

    @Test
    public void wrapsRootLevelDllIntoIsolatedSubfolderAndProtectsOfficialModules() throws Exception {
        File filesRoot = tmp.newFolder("files-rootdll");
        File backups = tmp.newFolder("backups-rootdll");
        InstallerEngine engine = new InstallerEngine();

        // Pre-install an official module marker to verify community uninstall never touches it
        File officialMod = new File(filesRoot, "xingshu/plugins/xingshu.launcher.hand-monitor.module");
        officialMod.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(officialMod)) {
            fos.write("xingshu-module-v1:hand-monitor\n".getBytes(StandardCharsets.UTF_8));
        }

        Map<String, byte[]> rootPack = new LinkedHashMap<>();
        rootPack.put("MyTacticalAdvisor.dll", fakePeDll("ADVISOR-V1"));
        rootPack.put("rules.json", "{}".getBytes(StandardCharsets.UTF_8));
        File zip = writeZip("advisor.zip", rootPack);

        Map<String, Object> r = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.community.advisor", "战术顾问", "1.0.0", sha256File(zip), "external_archive"),
            zip));
        assertEquals(Boolean.TRUE, r.get("ok"));
        assertEquals("plugin_mod", MiniJson.stringField(r, "installKind"));
        assertTrue(new File(filesRoot, "xingshu/plugins/MyTacticalAdvisor/MyTacticalAdvisor.dll").isFile());
        assertTrue(new File(filesRoot, "xingshu/plugins/MyTacticalAdvisor/rules.json").isFile());

        // Cross-mod conflict on the exact same plugin folder/file must be blocked
        Map<String, Object> conflict = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.community.advisor-clone", "冲突插件", "1.0.0", sha256File(zip), "external_archive"),
            zip));
        assertFalse(Boolean.TRUE.equals(conflict.get("ok")));
        assertTrue(MiniJson.stringField(conflict, "error").contains("冲突"));

        // Uninstall community plugin leaves official module intact
        Map<String, Object> rem = MiniJson.parseObject(engine.removeModPackForRoot(
            filesRoot, backups, false, "xingshu.community.advisor"));
        assertEquals(Boolean.TRUE, rem.get("ok"));
        assertTrue(officialMod.isFile());
    }

    @Test
    public void blocksMaliciousOrInvalidPluginArchives() throws Exception {
        File filesRoot = tmp.newFolder("files-sec");
        File backups = tmp.newFolder("backups-sec");
        InstallerEngine engine = new InstallerEngine();

        // 1. Reserved core DLL spoofing (XingShu.Runtime.dll)
        Map<String, byte[]> spoof = new LinkedHashMap<>();
        spoof.put("Evil/XingShu.Runtime.dll", fakePeDll("SPOOF"));
        File spoofZip = writeZip("spoof.zip", spoof);
        Map<String, Object> rSpoof = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.evil.spoof", "Spoof", "1.0.0", sha256File(spoofZip), "external_archive"),
            spoofZip));
        assertFalse(Boolean.TRUE.equals(rSpoof.get("ok")));

        // 2. Fake non-MZ DLL payload
        Map<String, byte[]> badPe = new LinkedHashMap<>();
        badPe.put("Demo/Demo.dll", "NOT_A_PE_BINARY_PAYLOAD_PADDING_1234567890_PADDING_1234567890_PADDING_1234567890_PADDING_1234567890_PADDING_1234567890".getBytes(StandardCharsets.UTF_8));
        File badPeZip = writeZip("badpe.zip", badPe);
        Map<String, Object> rBadPe = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.evil.badpe", "BadPE", "1.0.0", sha256File(badPeZip), "external_archive"),
            badPeZip));
        assertFalse(Boolean.TRUE.equals(rBadPe.get("ok")));

        // 3. Forbidden companion file (.sh / .so / .module)
        Map<String, byte[]> badExt = new LinkedHashMap<>();
        badExt.put("Demo/Demo.dll", fakePeDll("OK"));
        badExt.put("Demo/exploit.sh", "#!/bin/sh\nrm -rf /".getBytes(StandardCharsets.UTF_8));
        File badExtZip = writeZip("badext.zip", badExt);
        Map<String, Object> rBadExt = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.evil.badext", "BadExt", "1.0.0", sha256File(badExtZip), "external_archive"),
            badExtZip));
        assertFalse(Boolean.TRUE.equals(rBadExt.get("ok")));

        // 4. Running game guard
        Map<String, byte[]> okPack = new LinkedHashMap<>();
        okPack.put("Demo/Demo.dll", fakePeDll("OK"));
        File okZip = writeZip("ok.zip", okPack);
        Map<String, Object> rRun = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), true,
            metaJson("xingshu.ok.run", "RunGuard", "1.0.0", sha256File(okZip), "external_archive"),
            okZip));
        assertFalse(Boolean.TRUE.equals(rRun.get("ok")));

        // 5. Path sanitizer unit checks
        assertNotNull(InstallerEngine.sanitizePluginRelative("XingShu.LowHpMusic/XingShu.LowHpMusic.dll"));
        assertNotNull(InstallerEngine.sanitizePluginRelative("XingShu.LowHpMusic/lowhp_yuai_dj.mp3"));
        assertNull(InstallerEngine.sanitizePluginRelative("LooseRoot.dll"));
        assertNull(InstallerEngine.sanitizePluginRelative("XingShu.LowHpMusic/sub/Deep.dll"));
        assertNull(InstallerEngine.sanitizePluginRelative("XingShu.LowHpMusic/xingshu.launcher.hand-monitor.module"));
        assertNull(InstallerEngine.sanitizePluginRelative("../escape/Evil.dll"));
        assertNull(InstallerEngine.sanitizePluginRelative("xingshu/Evil.dll"));
    }

    @Test
    public void officialModulesAreReadableAndShizukuServiceSupportsNoArgFallback() throws Exception {
        File filesRoot = tmp.newFolder("files-modperm");
        File backups = tmp.newFolder("backups-modperm");
        File pluginsDir = new File(filesRoot, "xingshu/plugins");
        File disabledDir = new File(filesRoot, ".xingshu-mods/disabled-modules");

        Map<String, Object> resp = MiniJson.parseObject(
            InstallerEngine.applyOfficialModulesToDirs(pluginsDir, disabledDir, "game-speed,action-guard", true, false));
        assertEquals(Boolean.TRUE, resp.get("ok"));
        File gs = new File(pluginsDir, "xingshu.launcher.game-speed.module");
        assertTrue(gs.isFile());
        assertTrue(gs.canRead());
        assertEquals("xingshu-module-v1:game-speed\n", new String(readBytes(gs), StandardCharsets.UTF_8));

        InstallerEngine engine = new InstallerEngine();
        Map<String, Object> listed = MiniJson.parseObject(engine.listInstalledModsForRoot(filesRoot, backups));
        assertEquals(Boolean.TRUE, listed.get("ok"));
        assertEquals(2L, MiniJson.longField(listed, "activeModuleCount", 0L));

        // Verify Shizuku transport classes and constructors stay intact for Android 15-17 / HyperOS fallback.
        assertNotNull(InstallerService.class.getConstructor());
        assertNotNull(InstallerService.class.getConstructor(android.content.Context.class));
        assertTrue(IInstaller.class.isAssignableFrom(ShizukuShellInstaller.class));
    }
}
