package app.xingshu.installer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Pure codec & atomic file helper for the game's native {@code Temp/bootstrap.apc}
 * ({@code APCF} v1) configuration read directly by {@code Core.GameSettings.GetGameState()}.
 *
 * <p>Byte 5 bit 0 == {@code 0} sets {@code angelMode = false} (uncensored original artwork)
 * natively on launch without requiring the XingShu runtime core ({@code __data}) to be installed.
 * Byte 5 bit 0 == {@code 1} restores the channel's default censored setting.</p>
 */
final class NativeAntiCensorCodec {
    private static final byte[] MAGIC = new byte[] { 0x41, 0x50, 0x43, 0x46 }; // "APCF"
    private static final byte VERSION = 1;
    private static final byte ANGEL_FLAG = 1;
    private static final int HEADER_LEN = 8;

    private NativeAntiCensorCodec() {}

    /**
     * Validate {@code APCF} v1 structure exactly like {@code Core.GameSettings.TryReadInternalAngelMode}.
     *
     * @return {@code Boolean.TRUE} if valid and anti-censorship is enabled ({@code byte[5] & 1 == 0}),
     *         {@code Boolean.FALSE} if valid and disabled ({@code byte[5] & 1 != 0}),
     *         or {@code null} if missing/malformed.
     */
    static Boolean parseEnabled(byte[] data) {
        if (data == null || data.length < HEADER_LEN || data[4] != VERSION) {
            return null;
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[i] != MAGIC[i]) return null;
        }
        int count = data[6] & 0xFF;
        int pos = HEADER_LEN;
        for (int i = 0; i < count; i++) {
            if (data.length - pos < 3) return null;
            int len = (data[pos + 1] & 0xFF) | ((data[pos + 2] & 0xFF) << 8);
            pos += 3;
            if (len > data.length - pos) return null;
            pos += len;
        }
        if (pos != data.length) return null;
        boolean angelMode = (data[5] & ANGEL_FLAG) != 0;
        return !angelMode;
    }

    /**
     * Produce updated {@code bootstrap.apc} bytes. Preserves existing valid metadata bytes verbatim;
     * otherwise builds a valid 4-entry {@code APCF} v1 payload matching {@code CreateInternalSettingData}.
     */
    static byte[] encode(byte[] existing, boolean enabled) {
        byte flagByte = enabled ? (byte) 0 : ANGEL_FLAG;
        if (parseEnabled(existing) != null) {
            byte[] copy = new byte[existing.length];
            System.arraycopy(existing, 0, copy, 0, existing.length);
            copy[5] = flagByte;
            return copy;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        out.write(MAGIC, 0, MAGIC.length);
        out.write(VERSION);
        out.write(flagByte);
        out.write(4); // metadata entry count
        out.write(0); // reserved
        writeTlv(out, 1, "吉星派对");
        writeTlv(out, 2, "3.3.0");
        writeTlv(out, 3, "1.0.0");
        writeTlv(out, 4, "Android");
        return out.toByteArray();
    }

    private static void writeTlv(ByteArrayOutputStream out, int tag, String value) {
        byte[] utf8 = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        int len = Math.min(utf8.length, 0xFFFF);
        out.write(tag & 0xFF);
        out.write(len & 0xFF);
        out.write((len >>> 8) & 0xFF);
        out.write(utf8, 0, len);
    }

    static boolean readEnabled(File apcFile) {
        if (apcFile == null || !apcFile.isFile()) return false;
        try {
            byte[] raw = readBytesBounded(apcFile, 65536);
            return Boolean.TRUE.equals(parseEnabled(raw));
        } catch (IOException ignored) {
            return false;
        }
    }

    static boolean applyToFile(File apcFile, boolean enabled) throws IOException {
        File parent = apcFile.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("无法创建游戏配置目录：" + parent.getAbsolutePath());
        }
        byte[] existing = null;
        if (apcFile.isFile()) {
            try {
                existing = readBytesBounded(apcFile, 65536);
            } catch (IOException ignored) {
                existing = null;
            }
        }
        byte[] updated = encode(existing, enabled);
        // If bootstrap.apc already exists, overwrite the inode in-place to preserve
        // game UID ownership / SELinux context and avoid EACCES on sibling *.tmp under LocalADB.
        if (apcFile.isFile()) {
            try (FileOutputStream fos = new FileOutputStream(apcFile)) {
                fos.write(updated);
                fos.getFD().sync();
            } catch (IOException writeErr) {
                if (existing != null && existing.length > 0) {
                    try (FileOutputStream rb = new FileOutputStream(apcFile)) {
                        rb.write(existing);
                        rb.getFD().sync();
                    } catch (IOException ignored) {
                    }
                }
                throw writeErr;
            }
            return readEnabled(apcFile);
        }
        File tmp = new File(parent, apcFile.getName() + ".xingshu.tmp");
        boolean tmpWritten = false;
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(updated);
            fos.getFD().sync();
            tmpWritten = true;
        } catch (IOException ignored) {
            // Fall back to direct creation if sibling *.tmp is blocked on FUSE/sdcardfs.
        }
        if (tmpWritten) {
            if (apcFile.exists() && !apcFile.delete()) {
                // Fall through to renameTo or direct overwrite if unlink fails on FUSE/sdcardfs.
            }
            if (tmp.renameTo(apcFile)) {
                return readEnabled(apcFile);
            }
        }
        try (FileOutputStream fos = new FileOutputStream(apcFile)) {
            fos.write(updated);
            fos.getFD().sync();
        } finally {
            if (tmpWritten) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        }
        return readEnabled(apcFile);
    }

    private static byte[] readBytesBounded(File file, int maxBytes) throws IOException {
        long len = file.length();
        if (len <= 0 || len > maxBytes) {
            throw new IOException("Invalid bootstrap.apc length: " + len);
        }
        byte[] buf = new byte[(int) len];
        try (FileInputStream fis = new FileInputStream(file)) {
            int offset = 0;
            while (offset < buf.length) {
                int r = fis.read(buf, offset, buf.length - offset);
                if (r < 0) break;
                offset += r;
            }
            if (offset != buf.length) {
                throw new IOException("Short read on bootstrap.apc");
            }
        }
        return buf;
    }
}
