package app.xingshu.installer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java framework-free FairyGUI {@code Setting_fui} live-mode switch patcher.
 *
 * <p>On Android channels, {@code UI.SettingWindow.LiveMode_Refresh()} hardcodes
 * {@code com_LiveMode.isAuditMode.selectedIndex = 0}, hiding the official {@code 直播模式}
 * toggle even though {@code OnAdultSwitch} and {@code UIManager.SwitchAdultMode} work natively.
 * This patcher updates {@code Setting_Com_LiveMode}'s {@code isAuditMode} {@code gearDisplay}
 * page binding from {@code "1"} to {@code "0"} with zero length change, repacks as a standard
 * uncompressed UnityFS v6+ bundle, and keeps a byte-exact vanilla backup under
 * {@code <backupRoot>/setting-fui/} for 100% lossless restoration.
 */
final class NativeSettingFuiPatcher {
    static final int STATE_NONE = 0;
    static final int STATE_HIDDEN = 1;
    static final int STATE_VISIBLE = 2;

    private static final long MIN_BUNDLE_BYTES = 4L * 1024L;
    private static final long MAX_BUNDLE_BYTES = 512L * 1024L;
    private static final int MAX_STREAM_BYTES = 2 * 1024 * 1024;
    private static final String RUNTIME_GROUP_HASH = "57a198703b66364d5420d39c0d251747";
    private static final byte[] UNITYFS_MAGIC = "UnityFS\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] FGUI_PREFIX = new byte[] { 'F', 'G', 'U', 'I', 0, 0, 0 };

    private NativeSettingFuiPatcher() {}

    private static final class FsBlock {
        final int uSize;
        final int cSize;
        final int flags;

        FsBlock(int uSize, int cSize, int flags) {
            this.uSize = uSize;
            this.cSize = cSize;
            this.flags = flags;
        }
    }

    private static final class ParsedUnityFs {
        final int formatVer;
        final String playerVer;
        final String engineVer;
        final byte[] nodesRaw;
        final byte[] stream;

        ParsedUnityFs(int formatVer, String playerVer, String engineVer, byte[] nodesRaw, byte[] stream) {
            this.formatVer = formatVer;
            this.playerVer = playerVer;
            this.engineVer = engineVer;
            this.nodesRaw = nodesRaw;
            this.stream = stream;
        }
    }

    private static final class GearLocation {
        final int[] offsets;
        final int idx0;
        final int idx1;

        GearLocation(int[] offsets, int idx0, int idx1) {
            this.offsets = offsets;
            this.idx0 = idx0;
            this.idx1 = idx1;
        }
    }

    private static final class BundleEntry {
        final String key;
        final File file;

        BundleEntry(String key, File file) {
            this.key = key;
            this.file = file;
        }
    }

    private static int u16Be(byte[] b, int p) {
        return ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
    }

    private static int i32Be(byte[] b, int p) {
        return ((b[p] & 0xFF) << 24)
            | ((b[p + 1] & 0xFF) << 16)
            | ((b[p + 2] & 0xFF) << 8)
            | (b[p + 3] & 0xFF);
    }

    private static void writeU16Be(byte[] b, int p, int v) {
        b[p] = (byte) ((v >>> 8) & 0xFF);
        b[p + 1] = (byte) (v & 0xFF);
    }

    private static void writeI32Be(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeI64Be(ByteArrayOutputStream out, long v) {
        writeI32Be(out, (int) (v >>> 32));
        writeI32Be(out, (int) v);
    }

    private static void writeU16Be(ByteArrayOutputStream out, int v) {
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data == null || data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }

    private static int align16(int pos) {
        int rem = pos & 15;
        return rem == 0 ? pos : pos + (16 - rem);
    }

    private static byte[] lz4DecompressBlock(byte[] src, int srcOff, int srcLen, int expectedLen) throws IOException {
        if (expectedLen < 0 || expectedLen > MAX_STREAM_BYTES) {
            throw new IOException("Invalid LZ4 output size: " + expectedLen);
        }
        byte[] out = new byte[expectedLen];
        int outPos = 0;
        int i = srcOff;
        int end = srcOff + srcLen;
        while (i < end) {
            int token = src[i++] & 0xFF;
            int litLen = token >>> 4;
            if (litLen == 15) {
                while (true) {
                    if (i >= end) throw new IOException("Truncated LZ4 literal length");
                    int extra = src[i++] & 0xFF;
                    litLen += extra;
                    if (extra != 255) break;
                }
            }
            if (i + litLen > end || outPos + litLen > expectedLen) {
                throw new IOException("LZ4 literal out of bounds");
            }
            System.arraycopy(src, i, out, outPos, litLen);
            i += litLen;
            outPos += litLen;
            if (i >= end) break;
            if (i + 2 > end) throw new IOException("Truncated LZ4 match offset");
            int offset = (src[i] & 0xFF) | ((src[i + 1] & 0xFF) << 8);
            i += 2;
            if (offset <= 0 || offset > outPos) throw new IOException("Invalid LZ4 match offset");
            int matchLen = (token & 0x0F) + 4;
            if ((token & 0x0F) == 15) {
                while (true) {
                    if (i >= end) throw new IOException("Truncated LZ4 match length");
                    int extra = src[i++] & 0xFF;
                    matchLen += extra;
                    if (extra != 255) break;
                }
            }
            if (outPos + matchLen > expectedLen) {
                throw new IOException("LZ4 match exceeds expected size");
            }
            int start = outPos - offset;
            for (int k = 0; k < matchLen; k++) {
                out[outPos++] = out[start + k];
            }
        }
        if (outPos != expectedLen) {
            throw new IOException("LZ4 output size mismatch: " + outPos + " != " + expectedLen);
        }
        return out;
    }

    private static byte[] decompressUnityBlock(byte[] src, int off, int cSize, int uSize, int comp) throws IOException {
        if (comp == 0) {
            if (cSize != uSize || off + cSize > src.length) {
                throw new IOException("Uncompressed block size mismatch");
            }
            return Arrays.copyOfRange(src, off, off + cSize);
        }
        if (comp == 2 || comp == 3) {
            return lz4DecompressBlock(src, off, cSize, uSize);
        }
        throw new IOException("Unsupported UnityFS compression: " + comp);
    }

    private static ParsedUnityFs parseUnityFs(byte[] data) throws IOException {
        if (!startsWith(data, UNITYFS_MAGIC)) {
            throw new IOException("Not a UnityFS bundle");
        }
        int pos = 8;
        if (pos + 4 > data.length) throw new IOException("Truncated UnityFS header");
        int formatVer = i32Be(data, pos);
        pos += 4;
        if (formatVer < 6) throw new IOException("Unsupported UnityFS version: " + formatVer);

        int pEnd = indexOfZero(data, pos);
        if (pEnd < 0) throw new IOException("Unterminated playerVer");
        String playerVer = new String(data, pos, pEnd - pos, StandardCharsets.US_ASCII);
        pos = pEnd + 1;

        int eEnd = indexOfZero(data, pos);
        if (eEnd < 0) throw new IOException("Unterminated engineVer");
        String engineVer = new String(data, pos, eEnd - pos, StandardCharsets.US_ASCII);
        pos = eEnd + 1;

        if (pos + 20 > data.length) throw new IOException("Truncated UnityFS sizes");
        pos += 8; // bundleSize
        int cInfoSz = i32Be(data, pos);
        int uInfoSz = i32Be(data, pos + 4);
        int flags = i32Be(data, pos + 8);
        pos += 12;
        if (formatVer >= 7) {
            pos = align16(pos);
        }

        boolean infoAtEnd = (flags & 0x80) != 0;
        int comp = flags & 0x3F;
        int infoOff;
        int blocksStart;
        if (infoAtEnd) {
            if (cInfoSz < 0 || cInfoSz > data.length) throw new IOException("Invalid blocks_info size");
            infoOff = data.length - cInfoSz;
            blocksStart = pos;
        } else {
            if (cInfoSz < 0 || pos + cInfoSz > data.length) throw new IOException("Invalid blocks_info size");
            infoOff = pos;
            pos += cInfoSz;
            if ((flags & 0x200) != 0) {
                pos = align16(pos);
            }
            blocksStart = pos;
        }

        byte[] uInfo = decompressUnityBlock(data, infoOff, cInfoSz, uInfoSz, comp);
        if (uInfo.length < 20) throw new IOException("Truncated blocks_info");
        int ip = 16; // uncompressed hash
        int blkCnt = i32Be(uInfo, ip);
        ip += 4;
        if (blkCnt < 0 || blkCnt > 1024) throw new IOException("Invalid block count");
        List<FsBlock> blocks = new ArrayList<>(blkCnt);
        for (int b = 0; b < blkCnt; b++) {
            if (ip + 10 > uInfo.length) throw new IOException("Truncated block entry");
            int uSz = i32Be(uInfo, ip);
            int cSz = i32Be(uInfo, ip + 4);
            int bFlags = u16Be(uInfo, ip + 8);
            ip += 10;
            blocks.add(new FsBlock(uSz, cSz, bFlags));
        }
        byte[] nodesRaw = Arrays.copyOfRange(uInfo, ip, uInfo.length);

        ByteArrayOutputStream streamOut = new ByteArrayOutputStream();
        int cur = blocksStart;
        int totalOut = 0;
        for (FsBlock blk : blocks) {
            if (blk.cSize < 0 || cur + blk.cSize > data.length || totalOut + blk.uSize > MAX_STREAM_BYTES) {
                throw new IOException("Block out of bounds");
            }
            byte[] dec = decompressUnityBlock(data, cur, blk.cSize, blk.uSize, blk.flags & 0x3F);
            streamOut.write(dec);
            totalOut += dec.length;
            cur += blk.cSize;
        }

        return new ParsedUnityFs(formatVer, playerVer, engineVer, nodesRaw, streamOut.toByteArray());
    }

    private static byte[] serializeUncompressedUnityFs(ParsedUnityFs parsed) {
        ByteArrayOutputStream newInfo = new ByteArrayOutputStream(32 + parsed.nodesRaw.length);
        for (int i = 0; i < 16; i++) newInfo.write(0);
        writeI32Be(newInfo, 1);
        writeI32Be(newInfo, parsed.stream.length);
        writeI32Be(newInfo, parsed.stream.length);
        writeU16Be(newInfo, 0x0040);
        newInfo.write(parsed.nodesRaw, 0, parsed.nodesRaw.length);
        byte[] infoBytes = newInfo.toByteArray();

        ByteArrayOutputStream hdr = new ByteArrayOutputStream(128 + infoBytes.length + parsed.stream.length);
        hdr.write(UNITYFS_MAGIC, 0, UNITYFS_MAGIC.length);
        writeI32Be(hdr, parsed.formatVer);
        byte[] pv = parsed.playerVer.getBytes(StandardCharsets.US_ASCII);
        hdr.write(pv, 0, pv.length);
        hdr.write(0);
        byte[] ev = parsed.engineVer.getBytes(StandardCharsets.US_ASCII);
        hdr.write(ev, 0, ev.length);
        hdr.write(0);
        int sizePos = hdr.size();
        writeI64Be(hdr, 0L); // placeholder
        writeI32Be(hdr, infoBytes.length);
        writeI32Be(hdr, infoBytes.length);
        writeI32Be(hdr, 0x00000240); // combined + padding before blocks, comp=0
        if (parsed.formatVer >= 7) {
            while ((hdr.size() & 15) != 0) hdr.write(0);
        }
        hdr.write(infoBytes, 0, infoBytes.length);
        while ((hdr.size() & 15) != 0) hdr.write(0);
        hdr.write(parsed.stream, 0, parsed.stream.length);

        byte[] result = hdr.toByteArray();
        long total = result.length;
        for (int i = 0; i < 8; i++) {
            result[sizePos + i] = (byte) ((total >>> (56 - i * 8)) & 0xFF);
        }
        return result;
    }

    private static int indexOfZero(byte[] data, int from) {
        for (int i = from; i < data.length; i++) {
            if (data[i] == 0) return i;
        }
        return -1;
    }

    private static int[] readFguiIndexTable(byte[] buf, int base) {
        if (base < 0 || base + 2 > buf.length) return null;
        int segCount = buf[base] & 0xFF;
        boolean useShort = buf[base + 1] != 0;
        int pos = base + 2;
        int step = useShort ? 2 : 4;
        if (pos + segCount * step > buf.length) return null;
        int[] offs = new int[segCount];
        for (int i = 0; i < segCount; i++) {
            offs[i] = useShort ? u16Be(buf, pos) : i32Be(buf, pos);
            pos += step;
        }
        return offs;
    }

    private static GearLocation locateLiveModeGearPages(byte[] stream) {
        for (int i = 0; i + FGUI_PREFIX.length <= stream.length; i++) {
            boolean match = true;
            for (int j = 0; j < FGUI_PREFIX.length; j++) {
                if (stream[i + j] != FGUI_PREFIX[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                GearLocation loc = tryLocateInFguiAt(stream, i);
                if (loc != null) return loc;
            }
        }
        return null;
    }

    private static GearLocation tryLocateInFguiAt(byte[] stream, int posFgui) {
        if (posFgui + 9 > stream.length) return null;
        if (stream[posFgui + 8] != 0) return null; // compressed FGUI unsupported
        int p = posFgui + 9;
        if (p + 2 > stream.length) return null;
        int idLen = u16Be(stream, p);
        p += 2 + idLen;
        if (p + 2 > stream.length) return null;
        int nameLen = u16Be(stream, p);
        p += 2;
        if (p + nameLen + 20 > stream.length) return null;
        String pkgName = new String(stream, p, nameLen, StandardCharsets.UTF_8);
        if (!"Setting".equals(pkgName)) return null;
        int bodyStart = p + nameLen + 20;

        int[] pkgOffs = readFguiIndexTable(stream, bodyStart);
        if (pkgOffs == null || pkgOffs.length < 5 || pkgOffs[1] == 0 || pkgOffs[4] == 0) return null;

        int sp = bodyStart + pkgOffs[4];
        if (sp + 4 > stream.length) return null;
        int strCnt = i32Be(stream, sp);
        sp += 4;
        if (strCnt <= 0 || strCnt > 16384) return null;
        String[] strings = new String[strCnt];
        int idx0 = -1;
        int idx1 = -1;
        for (int i = 0; i < strCnt; i++) {
            if (sp + 2 > stream.length) return null;
            int slen = u16Be(stream, sp);
            sp += 2;
            if (sp + slen > stream.length) return null;
            String s = new String(stream, sp, slen, StandardCharsets.UTF_8);
            strings[i] = s;
            if (idx0 < 0 && "0".equals(s)) idx0 = i;
            if (idx1 < 0 && "1".equals(s)) idx1 = i;
            sp += slen;
        }
        if (idx0 < 0 || idx1 < 0) return null;

        int ip = bodyStart + pkgOffs[1];
        if (ip + 2 > stream.length) return null;
        int itemCnt = u16Be(stream, ip);
        ip += 2;
        for (int i = 0; i < itemCnt; i++) {
            if (ip + 4 > stream.length) return null;
            int nextLen = i32Be(stream, ip);
            ip += 4;
            int itemEnd = ip + nextLen;
            if (nextLen < 0 || itemEnd > stream.length) return null;
            if (ip + 1 + 8 + 1 + 8 > itemEnd) {
                ip = itemEnd;
                continue;
            }
            ip += 1; // itemType
            ip += 2; // id
            int nameIdx = u16Be(stream, ip);
            ip += 2;
            ip += 2; // path
            ip += 2; // file
            ip += 1 + 8; // exported + w + h
            String iname = (nameIdx < strCnt) ? strings[nameIdx] : null;
            if ("Setting_Com_LiveMode".equals(iname)) {
                if (ip + 5 > itemEnd) return null;
                ip += 1; // extensionType
                int rawLen = i32Be(stream, ip);
                ip += 4;
                int cStart = ip;
                if (rawLen < 0 || cStart + rawLen > itemEnd) return null;
                int[] cOffs = readFguiIndexTable(stream, cStart);
                if (cOffs == null || cOffs.length < 3 || cOffs[1] == 0 || cOffs[2] == 0) return null;

                int cp = cStart + cOffs[1];
                if (cp + 2 > stream.length) return null;
                int cCnt = u16Be(stream, cp);
                cp += 2;
                int auditCtrl = -1;
                for (int ci = 0; ci < cCnt; ci++) {
                    if (cp + 2 > stream.length) return null;
                    int cLen = u16Be(stream, cp);
                    cp += 2;
                    int cEnd = cp + cLen;
                    if (cEnd > stream.length) return null;
                    int[] sub = readFguiIndexTable(stream, cp);
                    if (sub != null && sub.length > 0 && cp + sub[0] + 2 <= cEnd) {
                        int cnIdx = u16Be(stream, cp + sub[0]);
                        if (cnIdx < strCnt && "isAuditMode".equals(strings[cnIdx])) {
                            auditCtrl = ci;
                        }
                    }
                    cp = cEnd;
                }
                if (auditCtrl < 0) return null;

                int dp = cStart + cOffs[2];
                if (dp + 2 > stream.length) return null;
                int kCnt = u16Be(stream, dp);
                dp += 2;
                List<Integer> targets = new ArrayList<>();
                for (int ki = 0; ki < kCnt; ki++) {
                    if (dp + 2 > stream.length) return null;
                    int dLen = u16Be(stream, dp);
                    dp += 2;
                    int dEnd = dp + dLen;
                    if (dEnd > stream.length) return null;
                    int[] sub = readFguiIndexTable(stream, dp);
                    if (sub != null && sub.length > 2 && sub[2] != 0) {
                        int gp = dp + sub[2];
                        if (gp + 2 <= dEnd) {
                            int gCnt = u16Be(stream, gp);
                            gp += 2;
                            for (int gi = 0; gi < gCnt; gi++) {
                                if (gp + 2 > dEnd) break;
                                int gLen = u16Be(stream, gp);
                                gp += 2;
                                int gStart = gp;
                                int gEnd = gStart + gLen;
                                if (gEnd > dEnd) break;
                                if (gLen >= 7) {
                                    int gType = stream[gp] & 0xFF;
                                    int cIdx = u16Be(stream, gp + 1);
                                    int pCnt = u16Be(stream, gp + 3);
                                    if (gType == 0 && cIdx == auditCtrl && pCnt == 1) {
                                        int pageOff = gp + 5;
                                        int curIdx = u16Be(stream, pageOff);
                                        if (curIdx == idx0 || curIdx == idx1) {
                                            targets.add(pageOff);
                                        }
                                    }
                                }
                                gp = gEnd;
                            }
                        }
                    }
                    dp = dEnd;
                }
                if (!targets.isEmpty()) {
                    int[] arr = new int[targets.size()];
                    for (int t = 0; t < targets.size(); t++) arr[t] = targets.get(t);
                    return new GearLocation(arr, idx0, idx1);
                }
                return null;
            }
            ip = itemEnd;
        }
        return null;
    }

    static int inspectBundle(byte[] raw) {
        try {
            ParsedUnityFs parsed = parseUnityFs(raw);
            GearLocation loc = locateLiveModeGearPages(parsed.stream);
            if (loc == null || loc.offsets.length == 0) return STATE_NONE;
            int cur = u16Be(parsed.stream, loc.offsets[0]);
            if (cur == loc.idx0) return STATE_VISIBLE;
            if (cur == loc.idx1) return STATE_HIDDEN;
            return STATE_NONE;
        } catch (Exception ignored) {
            return STATE_NONE;
        }
    }

    static byte[] patchBundle(byte[] raw, boolean unlock) throws IOException {
        ParsedUnityFs parsed = parseUnityFs(raw);
        GearLocation loc = locateLiveModeGearPages(parsed.stream);
        if (loc == null || loc.offsets.length == 0) {
            throw new IOException("Setting_Com_LiveMode isAuditMode binding not found");
        }
        int targetIdx = unlock ? loc.idx0 : loc.idx1;
        boolean changed = false;
        for (int off : loc.offsets) {
            if (u16Be(parsed.stream, off) != targetIdx) {
                writeU16Be(parsed.stream, off, targetIdx);
                changed = true;
            }
        }
        if (!changed) return null;
        return serializeUncompressedUnityFs(parsed);
    }

    private static List<BundleEntry> discoverSettingBundles(File filesRoot) {
        File abRoot = new File(filesRoot, "com.unity.addressables/AssetBundles");
        File indexCache = new File(filesRoot, ".xingshu-mods/setting-fui.paths");

        // Fast path: revalidate cached Setting_fui bundle path(s) (~2ms) before scanning all AssetBundles.
        if (indexCache.isFile() && indexCache.length() > 0L && indexCache.length() < 4096L) {
            try {
                String cached = new String(readAllBytes(indexCache), StandardCharsets.UTF_8);
                List<BundleEntry> verified = new ArrayList<>();
                for (String rawLine : cached.split("[\\r\\n]+")) {
                    String rel = rawLine.trim();
                    if (!rel.matches("[0-9a-fA-F]{32}/[0-9a-fA-F]{32}")) continue;
                    String[] parts = rel.split("/");
                    File dataFile = new File(new File(new File(abRoot, parts[0]), parts[1]), "__data");
                    if (!dataFile.isFile()) continue;
                    long len = dataFile.length();
                    if (len < MIN_BUNDLE_BYTES || len > MAX_BUNDLE_BYTES) continue;
                    if (inspectBundle(readAllBytes(dataFile)) != STATE_NONE) {
                        verified.add(new BundleEntry((parts[0] + "_" + parts[1]).toLowerCase(Locale.ROOT), dataFile));
                    }
                }
                if (!verified.isEmpty()) {
                    return verified;
                }
            } catch (Exception ignored) {
            }
        }

        List<BundleEntry> hits = new ArrayList<>();
        StringBuilder cacheText = new StringBuilder();
        File[] groups = abRoot.listFiles();
        if (groups == null) return hits;
        for (File groupDir : groups) {
            if (!groupDir.isDirectory()) continue;
            String gName = groupDir.getName();
            if (gName.length() != 32 || RUNTIME_GROUP_HASH.equalsIgnoreCase(gName)) continue;
            File[] hashes = groupDir.listFiles();
            if (hashes == null) continue;
            for (File hashDir : hashes) {
                if (!hashDir.isDirectory()) continue;
                String hName = hashDir.getName();
                if (hName.length() != 32) continue;
                File dataFile = new File(hashDir, "__data");
                if (!dataFile.isFile()) continue;
                long len = dataFile.length();
                if (len < MIN_BUNDLE_BYTES || len > MAX_BUNDLE_BYTES) continue;
                try {
                    byte[] raw = readAllBytes(dataFile);
                    if (inspectBundle(raw) != STATE_NONE) {
                        String key = (gName + "_" + hName).toLowerCase(Locale.ROOT);
                        hits.add(new BundleEntry(key, dataFile));
                        cacheText.append(gName).append('/').append(hName).append('\n');
                    }
                } catch (Exception ignored) {
                }
            }
        }
        if (!hits.isEmpty()) {
            try {
                writeAtomic(indexCache, cacheText.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {
            }
        }
        return hits;
    }

    static int inspectInFilesRoot(File filesRoot) {
        List<BundleEntry> bundles = discoverSettingBundles(filesRoot);
        if (bundles.isEmpty()) return STATE_NONE;
        boolean allVisible = true;
        for (BundleEntry entry : bundles) {
            try {
                if (inspectBundle(readAllBytes(entry.file)) != STATE_VISIBLE) {
                    allVisible = false;
                    break;
                }
            } catch (Exception ignored) {
                allVisible = false;
                break;
            }
        }
        return allVisible ? STATE_VISIBLE : STATE_HIDDEN;
    }

    static int syncInFilesRoot(File filesRoot, File backupRoot, boolean unlock) throws IOException {
        List<BundleEntry> bundles = discoverSettingBundles(filesRoot);
        if (bundles.isEmpty()) return 0;
        File backupDir = new File(backupRoot, "setting-fui");
        int synced = 0;
        for (BundleEntry entry : bundles) {
            File backup = new File(backupDir, entry.key + ".vanilla.__data");
            byte[] raw = readAllBytes(entry.file);
            int state = inspectBundle(raw);
            if (unlock) {
                if (state == STATE_HIDDEN) {
                    if (!backup.isFile()) {
                        writeAtomic(backup, raw);
                    }
                    byte[] patched = patchBundle(raw, true);
                    if (patched != null) {
                        writeTargetPreservingInode(entry.file, patched, raw);
                    }
                }
                synced++;
            } else {
                if (backup.isFile()) {
                    try {
                        byte[] orig = readAllBytes(backup);
                        if (inspectBundle(orig) == STATE_HIDDEN) {
                            writeTargetPreservingInode(entry.file, orig, raw);
                            //noinspection ResultOfMethodCallIgnored
                            backup.delete();
                            synced++;
                            continue;
                        }
                    } catch (Exception ignored) {
                    }
                }
                if (state == STATE_VISIBLE) {
                    byte[] restored = patchBundle(raw, false);
                    if (restored != null) {
                        writeTargetPreservingInode(entry.file, restored, raw);
                    }
                }
                synced++;
            }
        }
        return synced;
    }

    private static byte[] readAllBytes(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(f.length(), MAX_BUNDLE_BYTES))) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    /**
     * Overwrite an existing game bundle inode in-place to preserve the game's UID ownership
     * and SELinux context under Android 11-16 FUSE/sdcardfs (where creating sibling *.tmp
     * files inside /sdcard/Android/data/<pkg>/files/AssetBundles/... can fail with EACCES
     * under LocalADB uid=2000).
     */
    private static void writeTargetPreservingInode(File target, byte[] bytes, byte[] rollbackBytes) throws IOException {
        if (!target.isFile()) {
            writeAtomic(target, bytes);
            return;
        }
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(bytes);
            out.getFD().sync();
        } catch (IOException writeErr) {
            if (rollbackBytes != null && rollbackBytes.length > 0) {
                try (FileOutputStream rb = new FileOutputStream(target)) {
                    rb.write(rollbackBytes);
                    rb.getFD().sync();
                } catch (IOException ignored) {
                }
            }
            throw writeErr;
        }
    }

    private static void writeAtomic(File target, byte[] bytes) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("无法创建目录：" + parent.getAbsolutePath());
        }
        File tmp = new File(parent, target.getName() + ".xingshu.tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(bytes);
                out.getFD().sync();
            }
        } catch (IOException tmpErr) {
            // Fall back to direct write if creating a sibling temp file is denied on FUSE/sdcard.
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(bytes);
                out.getFD().sync();
            }
            return;
        }
        if (target.exists() && !target.delete()) {
            // Fall back to direct overwrite if delete fails on FUSE/sdcard
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(bytes);
                out.getFD().sync();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(target)) {
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(bytes);
                out.getFD().sync();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }
}
