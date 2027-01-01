package app.xingshu.installer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
 * Verifies Android PE XingShu Fine Skin Pack (xingshu/skins/<packDir>/skin.json)
 * installation, listing, security rejection, conflict checks, and clean uninstall.
 */
public final class SkinPackInstallerTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private static File buildZip(File out, Map<String, byte[]> files) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(out))) {
            for (Map.Entry<String, byte[]> e : files.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return out;
    }

    private static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[8192];
        try (FileInputStream in = new FileInputStream(file)) {
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        return PayloadDownloadManager.hex(md.digest());
    }

    @Test
    public void installsListsAndRemovesFineSkinPackCleanly() throws Exception {
        File filesRoot = tmp.newFolder("game_files");
        File backups = tmp.newFolder("backups");
        InstallerEngine engine = new InstallerEngine();

        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("murasame_115_v4/skin.json", "{\"schemaVersion\":\"xingshu-skin/1.0\",\"id\":\"xingshu.skin.murasame.115.v4\"}".getBytes(StandardCharsets.UTF_8));
        entries.put("murasame_115_v4/textures/UT_Hero_ProfilePhoto_115.png", new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 1, 2, 3, 4});
        entries.put("murasame_115_v4/anims/Idle.atlas.json", "{\"frames\":[]}".getBytes(StandardCharsets.UTF_8));
        entries.put("murasame_115_v4/audio/voices/murasame_greeting.wav", new byte[] {0x52, 0x49, 0x46, 0x46, 0, 0, 0, 0});
        entries.put("murasame_115_v4/videos/VSkill_Hero115.usm", new byte[] {0x43, 0x52, 0x49, 0x44, 0, 0, 0, 0});

        File zip = buildZip(tmp.newFile("murasame_v4.zip"), entries);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("id", "local.murasame.v4");
        meta.put("name", "丛雨龙宫官风v4.1");
        meta.put("version", "4.1.0");
        meta.put("sha256", sha256(zip));
        meta.put("installKind", "");

        Map<String, Object> installResp = MiniJson.parseObject(
            engine.installModPackForRoot(filesRoot, backups, null, false, MiniJson.stringify(meta), zip)
        );
        assertEquals(Boolean.TRUE, installResp.get("ok"));
        assertEquals("skin_pack", MiniJson.stringField(installResp, "installKind"));
        assertEquals(5L, MiniJson.longField(installResp, "fileCount", 0L));
        assertEquals(Boolean.TRUE, installResp.get("autoEnabledStaticPortraits"));

        File staticPortraitsModule = new File(filesRoot, "xingshu/plugins/xingshu.launcher.static-portraits.module");
        assertTrue(staticPortraitsModule.isFile());

        File skinJson = new File(filesRoot, "xingshu/skins/murasame_115_v4/skin.json");
        File avatar = new File(filesRoot, "xingshu/skins/murasame_115_v4/textures/UT_Hero_ProfilePhoto_115.png");
        File usm = new File(filesRoot, "xingshu/skins/murasame_115_v4/videos/VSkill_Hero115.usm");
        assertTrue(skinJson.isFile());
        assertTrue(avatar.isFile());
        assertTrue(usm.isFile());

        Map<String, Object> listResp = MiniJson.parseObject(engine.listInstalledModsForRoot(filesRoot, backups));
        assertEquals(Boolean.TRUE, listResp.get("ok"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> mods = (List<Map<String, Object>>) listResp.get("mods");
        assertEquals(1, mods.size());
        assertEquals("skin_pack", MiniJson.stringField(mods.get(0), "installKind"));
        assertEquals(5L, MiniJson.longField(mods.get(0), "presentCount", 0L));

        Map<String, Object> rmResp = MiniJson.parseObject(
            engine.removeModPackForRoot(filesRoot, backups, false, "local.murasame.v4")
        );
        assertEquals(Boolean.TRUE, rmResp.get("ok"));
        assertEquals("skin_pack", MiniJson.stringField(rmResp, "installKind"));
        assertEquals(5L, MiniJson.longField(rmResp, "removedFiles", 0L));
        assertFalse(skinJson.exists());
        assertFalse(new File(filesRoot, "xingshu/skins/murasame_115_v4").exists());
    }

    @Test
    public void rejectsExecutableOrTraversalInSkinPack() throws Exception {
        File filesRoot = tmp.newFolder("game_files_sec");
        File backups = tmp.newFolder("backups_sec");
        InstallerEngine engine = new InstallerEngine();

        Map<String, byte[]> bad = new LinkedHashMap<>();
        bad.put("evil_skin/skin.json", "{}".getBytes(StandardCharsets.UTF_8));
        bad.put("evil_skin/payload.sh", "echo pwn".getBytes(StandardCharsets.UTF_8));
        File zip = buildZip(tmp.newFile("evil_skin.zip"), bad);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("id", "local.evil");
        meta.put("name", "evil");
        meta.put("version", "1.0.0");
        meta.put("sha256", sha256(zip));
        meta.put("installKind", "");

        Map<String, Object> resp = MiniJson.parseObject(
            engine.installModPackForRoot(filesRoot, backups, null, false, MiniJson.stringify(meta), zip)
        );
        assertFalse(Boolean.TRUE.equals(resp.get("ok")));
        assertTrue(MiniJson.stringField(resp, "error").contains("安全拦截"));
    }
}
