package app.xingshu.installer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public final class BundleModInstallerTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private static final String HERO_REL =
        "com.unity.addressables/AssetBundles/ecf611749affeeb4069e4c9d743f0abe/bb5926ca5636eb57c02b729173995df8/__data";
    private static final String WALK_REL =
        "com.unity.addressables/AssetBundles/6d8b499b9a2ed2645529239af5083861/a5f8c0e55d3a777942b16334e0488ae4/__data";
    private static final String CORE_REL =
        "com.unity.addressables/AssetBundles/4da1f23c112208b0f8df2a1327b4e4ce/17e1b6d405394b39e7d2b37c32e33ba5/__data";

    @Test
    public void sanitizesValidAssetBundleEntriesAndRejectsInvalidOnes() {
        assertEquals(HERO_REL, InstallerEngine.sanitizeAssetBundleEntry(HERO_REL));
        assertEquals(HERO_REL, InstallerEngine.sanitizeAssetBundleEntry(
            "PE_Full/AssetBundles/ECF611749AFFEEB4069E4C9D743F0ABE/BB5926CA5636EB57C02B729173995DF8/__data"));
        assertEquals(WALK_REL, InstallerEngine.sanitizeAssetBundleEntry(
            "com.unity.addressables\\AssetBundles\\6d8b499b9a2ed2645529239af5083861\\a5f8c0e55d3a777942b16334e0488ae4\\__data"));

        assertNull(InstallerEngine.sanitizeAssetBundleEntry("../AssetBundles/ecf611749affeeb4069e4c9d743f0abe/bb5926ca5636eb57c02b729173995df8/__data"));
        assertNull(InstallerEngine.sanitizeAssetBundleEntry("__MACOSX/com.unity.addressables/AssetBundles/ecf611749affeeb4069e4c9d743f0abe/bb5926ca5636eb57c02b729173995df8/__data"));
        assertNull(InstallerEngine.sanitizeAssetBundleEntry("com.unity.addressables/AssetBundles/not32hex/bb5926ca5636eb57c02b729173995df8/__data"));
        assertNull(InstallerEngine.sanitizeAssetBundleEntry("com.unity.addressables/AssetBundles/ecf611749affeeb4069e4c9d743f0abe/bb5926ca5636eb57c02b729173995df8/__info"));
        assertNull(InstallerEngine.sanitizeAssetBundleEntry("com.unity.addressables/AssetBundles/ecf611749affeeb4069e4c9d743f0abe/bb5926ca5636eb57c02b729173995df8/__data/extra"));
        assertNull(InstallerEngine.sanitizeAssetBundleEntry("C:/AssetBundles/ecf611749affeeb4069e4c9d743f0abe/bb5926ca5636eb57c02b729173995df8/__data"));
    }

    @Test
    public void installsUpdatesAndLosslesslyRestoresHybridBundleMod() throws Exception {
        File filesRoot = tmp.newFolder("files");
        File backups = tmp.newFolder("backups");
        InstallerEngine engine = new InstallerEngine();

        byte[] vanHero = fakeUnityFs("VANILLA-HERO-115-DATA");
        byte[] vanWalk = fakeUnityFs("VANILLA-WALK-115-DATA");
        File heroTarget = writeTarget(filesRoot, HERO_REL, vanHero);
        File walkTarget = writeTarget(filesRoot, WALK_REL, vanWalk);

        byte[] modHeroV1 = fakeUnityFs("MODDED-HERO-115-03-V1-LONGER-PAYLOAD");
        byte[] modWalkV1 = fakeUnityFs("MODDED-WALK-115-03-V1");
        byte[] png1 = fakePng("CARD-V1");
        byte[] png2 = fakePng("BUST-V1");

        Map<String, byte[]> v1Entries = new LinkedHashMap<>();
        v1Entries.put(HERO_REL, modHeroV1);
        v1Entries.put(WALK_REL, modWalkV1);
        v1Entries.put("modimg/UT_Hero_Card_115.png", png1);
        v1Entries.put("modimg/UT_Hero_Bust_115_0.png", png2);
        File zipV1 = writeZip("misaki-v1.zip", v1Entries);
        String shaV1 = sha256File(zipV1);

        // 1. Install v1 hybrid bundle_mod
        Map<String, Object> r1 = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.community.misaki-jp-collab", "太刀日服联动皮", "3.3.0-r1", shaV1, "bundle_mod"),
            zipV1));
        assertEquals(Boolean.TRUE, r1.get("ok"));
        assertEquals("bundle_mod", MiniJson.stringField(r1, "installKind"));
        assertEquals(4L, MiniJson.longField(r1, "fileCount", 0L));
        assertEquals(2L, MiniJson.longField(r1, "modImgCount", 0L));
        assertEquals(2L, MiniJson.longField(r1, "bundleCount", 0L));
        assertArrayEquals(modHeroV1, readBytes(heroTarget));
        assertArrayEquals(modWalkV1, readBytes(walkTarget));
        assertTrue(new File(filesRoot, "modimg/UT_Hero_Card_115.png").isFile());
        assertTrue(new File(filesRoot, "xingshu/plugins/xingshu.launcher.static-portraits.module").isFile());

        // Verify listInstalledMods reports counts cleanly
        Map<String, Object> listed = MiniJson.parseObject(engine.listInstalledModsForRoot(filesRoot, backups));
        assertEquals(Boolean.TRUE, listed.get("ok"));
        assertEquals(2L, MiniJson.longField(listed, "totalBundleCount", 0L));
        assertEquals(2L, MiniJson.longField(listed, "totalPngCount", 0L));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mods = (List<Map<String, Object>>) listed.get("mods");
        assertEquals(1, mods.size());
        assertEquals("bundle_mod", MiniJson.stringField(mods.get(0), "installKind"));
        assertEquals(4L, MiniJson.longField(mods.get(0), "declaredCount", 0L));
        assertEquals(4L, MiniJson.longField(mods.get(0), "presentCount", 0L));

        // 2. Self-update same modId to v2 (updates hero, drops walk & png2, adds png3) -> NO self-conflict!
        byte[] modHeroV2 = fakeUnityFs("MODDED-HERO-115-03-V2-UPDATED");
        byte[] png3 = fakePng("CARD-V2");
        Map<String, byte[]> v2Entries = new LinkedHashMap<>();
        v2Entries.put(HERO_REL, modHeroV2);
        v2Entries.put("modimg/UT_Hero_Card_115.png", png3);
        File zipV2 = writeZip("misaki-v2.zip", v2Entries);
        String shaV2 = sha256File(zipV2);

        Map<String, Object> r2 = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("xingshu.community.misaki-jp-collab", "太刀日服联动皮", "3.3.0-r2", shaV2, "bundle_mod"),
            zipV2));
        assertEquals(Boolean.TRUE, r2.get("ok"));
        assertArrayEquals(modHeroV2, readBytes(heroTarget));
        // Dropped walk bundle must immediately be restored back to original vanilla!
        assertArrayEquals(vanWalk, readBytes(walkTarget));
        // Dropped stale modimg file must be cleaned up!
        assertFalse(new File(filesRoot, "modimg/UT_Hero_Bust_115_0.png").exists());
        assertArrayEquals(png3, readBytes(new File(filesRoot, "modimg/UT_Hero_Card_115.png")));

        // 3. Uninstall v2 -> hero must restore to ORIGINAL VANILLA (not v1!)
        Map<String, Object> rem = MiniJson.parseObject(engine.removeModPackForRoot(
            filesRoot, backups, false, "xingshu.community.misaki-jp-collab"));
        assertEquals(Boolean.TRUE, rem.get("ok"));
        assertEquals(1L, MiniJson.longField(rem, "restoredBundles", 0L));
        assertEquals(1L, MiniJson.longField(rem, "removedFiles", 0L));
        assertArrayEquals(vanHero, readBytes(heroTarget));
        assertArrayEquals(vanWalk, readBytes(walkTarget));
        assertFalse(new File(filesRoot, "modimg/UT_Hero_Card_115.png").exists());
    }

    @Test
    public void rejectsCrossModConflictProtectedCoreInvalidHeaderAndRunningGame() throws Exception {
        File filesRoot = tmp.newFolder("files-guards");
        File backups = tmp.newFolder("backups-guards");
        InstallerEngine engine = new InstallerEngine();

        byte[] vanHero = fakeUnityFs("VANILLA-HERO");
        File heroTarget = writeTarget(filesRoot, HERO_REL, vanHero);

        // 1. Running game guard
        Map<String, byte[]> validMap = new LinkedHashMap<>();
        validMap.put(HERO_REL, fakeUnityFs("MOD-A"));
        File zipA = writeZip("mod-a.zip", validMap);
        String shaA = sha256File(zipA);
        Map<String, Object> runErr = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), true,
            metaJson("mod.alpha", "模组甲", "1.0", shaA, "bundle_mod"), zipA));
        assertTrue(MiniJson.stringField(runErr, "error").contains("游戏仍在运行"));
        assertArrayEquals(vanHero, readBytes(heroTarget));

        // 2. Install Mod A cleanly
        Map<String, Object> okA = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("mod.alpha", "模组甲", "1.0", shaA, "bundle_mod"), zipA));
        assertEquals(Boolean.TRUE, okA.get("ok"));

        // 3. Cross-mod conflict with Mod B
        Map<String, byte[]> conflictMap = new LinkedHashMap<>();
        conflictMap.put(HERO_REL, fakeUnityFs("MOD-B"));
        File zipB = writeZip("mod-b.zip", conflictMap);
        Map<String, Object> confErr = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("mod.beta", "模组乙", "1.0", sha256File(zipB), "bundle_mod"), zipB));
        assertTrue(MiniJson.stringField(confErr, "error").contains("模组甲"));
        assertTrue(MiniJson.stringField(confErr, "error").contains("冲突"));

        // 4. Protected core runtime bundle rejection
        Map<String, byte[]> coreMap = new LinkedHashMap<>();
        coreMap.put(CORE_REL, fakeUnityFs("EVIL-CORE"));
        File zipCore = writeZip("evil-core.zip", coreMap);
        Map<String, Object> coreErr = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("mod.evil", "恶意包", "1.0", sha256File(zipCore), "bundle_mod"), zipCore));
        assertTrue(MiniJson.stringField(coreErr, "error").contains("星枢核心框架"));

        // 5. Invalid non-UnityFS payload rejection
        Map<String, byte[]> badMagicMap = new LinkedHashMap<>();
        badMagicMap.put(WALK_REL, "NOT-A-UNITYFS-BUNDLE-PAYLOAD-1234567890".getBytes(StandardCharsets.UTF_8));
        File zipBad = writeZip("bad-magic.zip", badMagicMap);
        Map<String, Object> magicErr = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("mod.bad", "损坏包", "1.0", sha256File(zipBad), "bundle_mod"), zipBad));
        assertTrue(MiniJson.stringField(magicErr, "error").contains("UnityFS"));

        // 6. Running game guard on uninstall
        Map<String, Object> remRunErr = MiniJson.parseObject(engine.removeModPackForRoot(
            filesRoot, backups, true, "mod.alpha"));
        assertTrue(MiniJson.stringField(remRunErr, "error").contains("游戏仍在运行"));
    }

    @Test
    public void workshopParserPrefersPeFullBundleModAndExposesMultiPeOptions() throws Exception {
        String shaLite = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        String shaFull = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        String shaOld  = "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc";
        String json = "{"
            + "\"item\":{"
            + "\"id\":\"xingshu.community.misaki-jp-collab\","
            + "\"slug\":\"misaki-jp-collab\","
            + "\"name\":\"太刀日服联动皮\","
            + "\"author\":\"星枢社区\","
            + "\"category\":\"skin\","
            + "\"categoryLabel\":\"角色皮肤\","
            + "\"downloads\":120,"
            + "\"versions\":["
            + "{\"id\":\"v3.3.0-r2-pe\",\"version\":\"3.3.0-r2\",\"title\":\"PE 轻量仅立绘版\",\"fileName\":\"lite.zip\","
            + "\"sizeBytes\":589000,\"sha256\":\"" + shaLite + "\",\"downloadUrl\":\"/api/workshop/mods/xingshu.community.misaki-jp-collab/versions/v3.3.0-r2-pe/download\","
            + "\"platforms\":[\"ANDROID_CN\"],\"platformLabel\":\"手机端 (PE)\",\"installKind\":\"modimg\"},"
            + "{\"id\":\"v3.3.0-r2-pe-full\",\"version\":\"3.3.0-r2\",\"title\":\"PE 全量版（立绘+小人+大招）\",\"fileName\":\"full.zip\","
            + "\"sizeBytes\":11626156,\"sha256\":\"" + shaFull + "\",\"downloadUrl\":\"/api/workshop/mods/xingshu.community.misaki-jp-collab/versions/v3.3.0-r2-pe-full/download\","
            + "\"platforms\":[\"ANDROID_CN\"],\"platformLabel\":\"手机端 (PE 全量)\",\"installKind\":\"bundle_mod\"}"
            + "]}}";

        AndroidWorkshopClient.WorkshopMod mod = AndroidWorkshopClient.parseAndroidVersionFromDetail(json);
        assertNotNull(mod);
        assertTrue(mod.androidInstallable);
        assertTrue(mod.isBundleMod());
        assertEquals("v3.3.0-r2-pe-full", mod.versionId);
        assertEquals(shaFull, mod.sha256);
        assertEquals(2, mod.androidVersions.size());
        assertEquals("v3.3.0-r2-pe-full", mod.androidVersions.get(0).versionId);
        assertEquals("v3.3.0-r2-pe", mod.androidVersions.get(1).versionId);

        // Installing either active PE version should not show false update badge; outdated SHA should!
        assertFalse(AndroidWorkshopClient.hasModUpdateForMod("3.3.0-r2", shaFull, mod, false));
        assertFalse(AndroidWorkshopClient.hasModUpdateForMod("3.3.0-r2", shaLite, mod, false));
        assertTrue(AndroidWorkshopClient.hasModUpdateForMod("3.3.0", shaOld, mod, false));

        // Selecting the lite version updates active fields cleanly
        AndroidWorkshopClient.WorkshopMod lite = mod.withSelectedVersion(mod.androidVersions.get(1));
        assertFalse(lite.isBundleMod());
        assertEquals(shaLite, lite.sha256);
    }

    @Test
    public void skipsDesktopBundlesInDualPlatformArchiveAndRejectsPcOnlyArchive() throws Exception {
        File filesRoot = tmp.newFolder("files-dual");
        File backups = tmp.newFolder("backups-dual");
        InstallerEngine engine = new InstallerEngine();

        byte[] vanHero = fakeUnityFs("ANDROID-VANILLA-BUNDLE");
        File heroTarget = writeTarget(filesRoot, HERO_REL, vanHero);

        // 1. Dual-platform archive (like NunNan 全端整合版): PC端/__data + StandaloneWindows64/*.bundle + PE手机端/modimg/*.png
        byte[] winBundle = fakeUnityFs("WINDOWS-PC-BUNDLE-DO-NOT-WRITE");
        byte[] cardPng = fakePng("NUNNAN-HANDCARD-10001");
        Map<String, byte[]> dualEntries = new LinkedHashMap<>();
        dualEntries.put("PC端(Steam直接覆盖)/" + HERO_REL, winBundle);
        dualEntries.put("PC端(Steam直接覆盖)/StandaloneWindows64/01c0ca41a5341ad4ad41448ad387827f.bundle", winBundle);
        dualEntries.put("PE手机端(星枢)/modimg/UT_HandCard_10001.png", cardPng);
        File dualZip = writeZip("nunnan-dual.zip", dualEntries);

        Map<String, Object> dualRes = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), true,
            metaJson("local.nunnan-dual", "NunNan 全端包", "1.7.0", sha256File(dualZip), ""),
            dualZip));
        assertEquals(Boolean.TRUE, dualRes.get("ok"));
        assertEquals("modimg", MiniJson.stringField(dualRes, "installKind"));
        assertEquals(1L, MiniJson.longField(dualRes, "modImgCount", 0L));
        assertEquals(0L, MiniJson.longField(dualRes, "bundleCount", 0L));
        assertEquals(1L, MiniJson.longField(dualRes, "skippedDesktopBundles", 0L));
        assertEquals(Boolean.TRUE, dualRes.get("autoEnabledStaticPortraits"));
        assertEquals(Boolean.TRUE, dualRes.get("gameRunning"));
        // Android bundle must NOT be touched by Windows PC __data!
        assertArrayEquals(vanHero, readBytes(heroTarget));
        // PE modimg PNG + static-portraits marker must be installed cleanly!
        assertArrayEquals(cardPng, readBytes(new File(filesRoot, "modimg/UT_HandCard_10001.png")));
        assertTrue(new File(filesRoot, "xingshu/plugins/xingshu.launcher.static-portraits.module").isFile());

        // 2. Root-level StandaloneWindows64 + Windows Addressables __data without modimg (like NunNan_Cards_v1.7_PC.zip)
        Map<String, byte[]> pcOnlyEntries = new LinkedHashMap<>();
        pcOnlyEntries.put("StandaloneWindows64/01c0ca41a5341ad4ad41448ad387827f.bundle", winBundle);
        pcOnlyEntries.put(HERO_REL, winBundle);
        File pcOnlyZip = writeZip("nunnan-pc-only.zip", pcOnlyEntries);

        Map<String, Object> pcErr = MiniJson.parseObject(engine.installModPackForRoot(
            filesRoot, backups, CoreRuntimeSpec.embedded(), false,
            metaJson("local.nunnan-pc", "NunNan PC版", "1.7.0", sha256File(pcOnlyZip), ""),
            pcOnlyZip));
        assertTrue(MiniJson.stringField(pcErr, "error").contains("电脑端资源"));
        assertArrayEquals(vanHero, readBytes(heroTarget));
    }

    private static byte[] fakeUnityFs(String tag) {
        byte[] body = (tag + "-PADDING-0123456789ABCDEF0123456789ABCDEF").getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[8 + body.length];
        byte[] magic = new byte[] { 'U', 'n', 'i', 't', 'y', 'F', 'S', 0 };
        System.arraycopy(magic, 0, out, 0, 8);
        System.arraycopy(body, 0, out, 8, body.length);
        return out;
    }

    private static byte[] fakePng(String tag) {
        byte[] body = tag.getBytes(StandardCharsets.UTF_8);
        byte[] head = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
        byte[] out = new byte[head.length + body.length];
        System.arraycopy(head, 0, out, 0, head.length);
        System.arraycopy(body, 0, out, head.length, body.length);
        return out;
    }

    private File writeTarget(File filesRoot, String rel, byte[] content) throws Exception {
        File f = new File(filesRoot, rel);
        assertTrue(f.getParentFile().isDirectory() || f.getParentFile().mkdirs());
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(content);
        }
        return f;
    }

    private File writeZip(String name, Map<String, byte[]> entries) throws Exception {
        File z = tmp.newFile(name);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(z), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return z;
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

    private static String sha256File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        return sb.toString();
    }

    private static byte[] readBytes(File f) throws Exception {
        byte[] data = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) break;
                off += n;
            }
        }
        return data;
    }
}
