package app.xingshu.installer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * Read-only access to the few log files the plugin and the game leave in the game's data folder.
 * Runs on the privileged side, so it only ever opens names from a fixed list: no path is accepted.
 */
final class DiagnosticLogs {
    static final int TAIL_BYTES = 512 * 1024;
    /**
     * A Shizuku reply travels in one Binder transaction (about 1 MB, two bytes per character).
     * Plain text packs far below this; if it ever does not, the tail gets shorter instead.
     */
    static final int MAX_PACKED_CHARS = 240 * 1024;

    /** Same files as the desktop launcher collects. */
    static final List<String> PLUGIN_FILES = Arrays.asList(
        "xingshu_boot_330_status.txt",
        "xingshu_runtime_lifecycle.log",
        "xingshu_ui_runtime.log",
        "xingshu_assist_ui.log",
        "xingshu_hand_cards.log",
        "xingshu_input_topology.log",
        "xingshu_character_anim.log",
        "xingshu_modimg_status.txt"
    );
    static final List<String> GAME_FILES = Arrays.asList("Player.log", "Player-prev.log");

    private DiagnosticLogs() { }

    static Map<String, Object> read(File filesRoot, String name) throws IOException {
        return read(filesRoot, name, TAIL_BYTES, MAX_PACKED_CHARS);
    }

    static Map<String, Object> read(File filesRoot, String name, int tailBytes, int maxPackedChars) throws IOException {
        if (!PLUGIN_FILES.contains(name) && !GAME_FILES.contains(name)) {
            throw new IllegalArgumentException("不在可读取的记录清单内");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", Boolean.TRUE);
        File file = new File(filesRoot, name);
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            out.put("found", Boolean.FALSE);
            return out;
        }
        int most = tailBytes;
        String packed = pack(tail(file, most));
        while (packed.length() > maxPackedChars && most > 4096) {
            most /= 2;
            packed = pack(tail(file, most));
        }
        out.put("found", Boolean.TRUE);
        out.put("size", file.length());
        out.put("cut", file.length() > most);
        out.put("gz", packed);
        return out;
    }

    /** Last bytes of a file, starting at a whole line so no half id slips past the hiding rules. */
    static byte[] tail(File file, int most) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long size = raf.length();
            boolean whole = size <= most;
            long from = whole ? 0L : size - most - 1L;
            byte[] bytes = new byte[(int) (size - from)];
            raf.seek(from);
            raf.readFully(bytes);
            if (whole) return bytes;
            int start = 0;
            while (start < bytes.length && bytes[start] != '\n') start++;
            start = Math.min(bytes.length, start + 1);
            byte[] kept = new byte[bytes.length - start];
            System.arraycopy(bytes, start, kept, 0, kept.length);
            return kept;
        }
    }

    private static String pack(byte[] raw) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(raw);
        }
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }
}
