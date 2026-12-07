package app.xingshu.installer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class NativeSettingFuiPatcherTest {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private static void writeU16(ByteArrayOutputStream out, int v) {
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeI32(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeI64(ByteArrayOutputStream out, long v) {
        writeI32(out, (int) (v >>> 32));
        writeI32(out, (int) v);
    }

    private static byte[] buildSyntheticBundle(boolean pageZero) throws Exception {
        String[] strings = { "0", "1", "Setting_Com_LiveMode", "isAuditMode", "n26" };
        ByteArrayOutputStream strBlock = new ByteArrayOutputStream();
        writeI32(strBlock, strings.length);
        for (String s : strings) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            writeU16(strBlock, b.length);
            strBlock.write(b);
        }

        ByteArrayOutputStream ctrl = new ByteArrayOutputStream();
        ctrl.write(1);
        ctrl.write(1);
        writeU16(ctrl, 4);
        writeU16(ctrl, 3); // isAuditMode
        ctrl.write(0);

        ByteArrayOutputStream ctrlBlock = new ByteArrayOutputStream();
        writeU16(ctrlBlock, 1);
        writeU16(ctrlBlock, ctrl.size());
        ctrlBlock.write(ctrl.toByteArray());

        ByteArrayOutputStream gear = new ByteArrayOutputStream();
        gear.write(0); // gearDisplay
        writeU16(gear, 0); // ctrl 0
        writeU16(gear, 1); // 1 page
        writeU16(gear, pageZero ? 0 : 1);

        ByteArrayOutputStream childGears = new ByteArrayOutputStream();
        writeU16(childGears, 1);
        writeU16(childGears, gear.size());
        childGears.write(gear.toByteArray());

        ByteArrayOutputStream child = new ByteArrayOutputStream();
        child.write(3);
        child.write(1);
        writeU16(child, 8);
        writeU16(child, 0);
        writeU16(child, 9);
        child.write(5);
        child.write(childGears.toByteArray());

        ByteArrayOutputStream dispBlock = new ByteArrayOutputStream();
        writeU16(dispBlock, 1);
        writeU16(dispBlock, child.size());
        dispBlock.write(child.toByteArray());

        int cHdr = 2 + 3 * 4;
        ByteArrayOutputStream comp = new ByteArrayOutputStream();
        comp.write(3);
        comp.write(0);
        writeI32(comp, cHdr);
        writeI32(comp, cHdr);
        writeI32(comp, cHdr + ctrlBlock.size());
        comp.write(ctrlBlock.toByteArray());
        comp.write(dispBlock.toByteArray());

        ByteArrayOutputStream item = new ByteArrayOutputStream();
        item.write(3);
        writeU16(item, 0xFFFF);
        writeU16(item, 2); // Setting_Com_LiveMode
        writeU16(item, 0xFFFF);
        writeU16(item, 0xFFFF);
        item.write(0);
        writeI32(item, 1600);
        writeI32(item, 840);
        item.write(0);
        writeI32(item, comp.size());
        item.write(comp.toByteArray());

        ByteArrayOutputStream itemsBlock = new ByteArrayOutputStream();
        writeU16(itemsBlock, 1);
        writeI32(itemsBlock, item.size());
        itemsBlock.write(item.toByteArray());

        int pHdr = 2 + 5 * 4;
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(5);
        body.write(0);
        writeI32(body, 0);
        writeI32(body, pHdr);
        writeI32(body, 0);
        writeI32(body, 0);
        writeI32(body, pHdr + itemsBlock.size());
        body.write(itemsBlock.toByteArray());
        body.write(strBlock.toByteArray());

        ByteArrayOutputStream fgui = new ByteArrayOutputStream();
        fgui.write("FGUI".getBytes(StandardCharsets.US_ASCII));
        writeI32(fgui, 6);
        fgui.write(0);
        writeU16(fgui, 2);
        fgui.write("id".getBytes(StandardCharsets.US_ASCII));
        writeU16(fgui, 7);
        fgui.write("Setting".getBytes(StandardCharsets.US_ASCII));
        fgui.write(new byte[20]);
        fgui.write(body.toByteArray());

        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        stream.write(new byte[4096]);
        stream.write(fgui.toByteArray());
        byte[] streamBytes = stream.toByteArray();

        ByteArrayOutputStream info = new ByteArrayOutputStream();
        info.write(new byte[16]);
        writeI32(info, 1);
        writeI32(info, streamBytes.length);
        writeI32(info, streamBytes.length);
        writeU16(info, 0x0040);
        writeI32(info, 1);
        writeI64(info, 0L);
        writeI64(info, streamBytes.length);
        writeI32(info, 4);
        info.write("CAB-test\0".getBytes(StandardCharsets.US_ASCII));
        byte[] infoBytes = info.toByteArray();

        ByteArrayOutputStream hdr = new ByteArrayOutputStream();
        hdr.write("UnityFS\0".getBytes(StandardCharsets.US_ASCII));
        writeI32(hdr, 8);
        hdr.write("5.x.x\0".getBytes(StandardCharsets.US_ASCII));
        hdr.write("2022.3.62f3\0".getBytes(StandardCharsets.US_ASCII));
        int sizePos = hdr.size();
        writeI64(hdr, 0L);
        writeI32(hdr, infoBytes.length);
        writeI32(hdr, infoBytes.length);
        writeI32(hdr, 0x00000240);
        while ((hdr.size() & 15) != 0) hdr.write(0);
        hdr.write(infoBytes);
        while ((hdr.size() & 15) != 0) hdr.write(0);
        hdr.write(streamBytes);

        byte[] res = hdr.toByteArray();
        long total = res.length;
        for (int i = 0; i < 8; i++) {
            res[sizePos + i] = (byte) ((total >>> (56 - i * 8)) & 0xFF);
        }
        return res;
    }

    @Test
    public void patchesAndRestoresBundle() throws Exception {
        byte[] orig = buildSyntheticBundle(false);
        assertEquals(NativeSettingFuiPatcher.STATE_HIDDEN, NativeSettingFuiPatcher.inspectBundle(orig));

        byte[] unlocked = NativeSettingFuiPatcher.patchBundle(orig, true);
        assertNotNull(unlocked);
        assertEquals(NativeSettingFuiPatcher.STATE_VISIBLE, NativeSettingFuiPatcher.inspectBundle(unlocked));
        assertNull(NativeSettingFuiPatcher.patchBundle(unlocked, true));

        byte[] hidden = NativeSettingFuiPatcher.patchBundle(unlocked, false);
        assertNotNull(hidden);
        assertEquals(NativeSettingFuiPatcher.STATE_HIDDEN, NativeSettingFuiPatcher.inspectBundle(hidden));
        assertArrayEquals(orig, hidden);
    }

    @Test
    public void syncCreatesBackupAndRestoresExactOriginal() throws Exception {
        File filesRoot = tmp.newFolder("files");
        File backupRoot = tmp.newFolder("backups");
        File dataFile = new File(filesRoot,
            "com.unity.addressables/AssetBundles/727a5b5127d161096ee970c1b69feb5c/18c701025bf678e66c5807af6682a535/__data");
        assertTrue(dataFile.getParentFile().mkdirs());
        byte[] orig = buildSyntheticBundle(false);
        try (FileOutputStream out = new FileOutputStream(dataFile)) {
            out.write(orig);
        }

        assertEquals(NativeSettingFuiPatcher.STATE_HIDDEN, NativeSettingFuiPatcher.inspectInFilesRoot(filesRoot));
        assertEquals(1, NativeSettingFuiPatcher.syncInFilesRoot(filesRoot, backupRoot, true));
        assertEquals(NativeSettingFuiPatcher.STATE_VISIBLE, NativeSettingFuiPatcher.inspectInFilesRoot(filesRoot));

        File backup = new File(backupRoot, "setting-fui/727a5b5127d161096ee970c1b69feb5c_18c701025bf678e66c5807af6682a535.vanilla.__data");
        assertTrue(backup.isFile());

        assertEquals(1, NativeSettingFuiPatcher.syncInFilesRoot(filesRoot, backupRoot, false));
        assertEquals(NativeSettingFuiPatcher.STATE_HIDDEN, NativeSettingFuiPatcher.inspectInFilesRoot(filesRoot));
        assertFalse(backup.exists());

        byte[] after = new byte[(int) dataFile.length()];
        try (FileInputStream in = new FileInputStream(dataFile)) {
            assertEquals(after.length, in.read(after));
        }
        assertArrayEquals(orig, after);
    }
}
