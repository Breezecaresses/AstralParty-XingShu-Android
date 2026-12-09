package app.xingshu.installer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java, cross-version auto-adapting UnityFS + SerializedFile patcher for the standalone
 * framework-free Android pure speed micro-engine ({@code XingShu.SpeedMicro}).
 *
 * <p>Works on ANY future official game version ({@code 3.3.0}, {@code 3.3.1}, {@code 3.4.0}, ...):
 * dynamically discovers the active {@code catalog_*.json} and HybridCLR assembly {@code __data},
 * unpacks the UnityFS container, extracts {@code AstralParty.Runtime.dll}, injects the zero-table-rewrite
 * bootstrap via {@link DotNetSpeedBootstrapPatcher}, repacks with standard LZ4 UnityFS v8,
 * and stores a byte-exact vanilla backup keyed by bundle path for 100% lossless restoration.
 */
final class NativeSpeedMicroBundlePatcher {
    static final int BUNDLE_MISSING = 0;
    static final int BUNDLE_VANILLA = 1;
    static final int BUNDLE_SPEED_MICRO = 2;
    static final int BUNDLE_FULL_XINGSHU = 3;

    static final String RUNTIME_TEXT_ASSET_NAME = "AstralParty.Runtime.dll";
    static final String FULL_XINGSHU_TEXT_ASSET_NAME = "XingShu.Runtime.dll";
    static final String SPEED_CONFIG_REL = "xingshu/speed_micro.json";
    static final String SPEED_STATUS_REL = "xingshu/speed_micro_status.json";
    static final String SPEED_DLL_REL = "xingshu/XingShu.SpeedMicro.dll";

    private static final int TEXT_ASSET_CLASS_ID = 49;
    private static final int MAX_BUNDLE_BYTES = 64 * 1024 * 1024;
    private static final int MAX_STREAM_BYTES = 96 * 1024 * 1024;
    private static final int LZ4_BLOCK_SIZE = 128 * 1024;
    private static final byte[] UNITYFS_MAGIC = "UnityFS\0".getBytes(StandardCharsets.US_ASCII);
    private static final Pattern CATALOG_NAME_RE = Pattern.compile("^catalog_([0-9][0-9A-Za-z._-]*)\\.json$");

    private NativeSpeedMicroBundlePatcher() {}

    static final class BundleLocation {
        final File catalogFile;
        final String catalogVersion;
        final String bundleRelativePath;
        final File bundleFile;

        BundleLocation(File catalogFile, String catalogVersion, String bundleRelativePath, File bundleFile) {
            this.catalogFile = catalogFile;
            this.catalogVersion = catalogVersion;
            this.bundleRelativePath = bundleRelativePath;
            this.bundleFile = bundleFile;
        }
    }

    static final class PatchResult {
        final byte[] patchedBundle;
        final String originalSha256;
        final String patchedSha256;
        final boolean alreadyPatched;

        PatchResult(byte[] patchedBundle, String originalSha256, String patchedSha256, boolean alreadyPatched) {
            this.patchedBundle = patchedBundle;
            this.originalSha256 = originalSha256;
            this.patchedSha256 = patchedSha256;
            this.alreadyPatched = alreadyPatched;
        }
    }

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

    private static final class FsNode {
        final long offset;
        final long size;
        final int flags;
        final String path;

        FsNode(long offset, long size, int flags, String path) {
            this.offset = offset;
            this.size = size;
            this.flags = flags;
            this.path = path;
        }
    }

    private static final class ParsedUnityFs {
        final int formatVer;
        final String playerVer;
        final String engineVer;
        final List<FsNode> nodes;
        final byte[] stream;

        ParsedUnityFs(int formatVer, String playerVer, String engineVer, List<FsNode> nodes, byte[] stream) {
            this.formatVer = formatVer;
            this.playerVer = playerVer;
            this.engineVer = engineVer;
            this.nodes = nodes;
            this.stream = stream;
        }
    }

    private static final class SfObject {
        final int byteStartFieldOff;
        final int byteSizeFieldOff;
        final long pathId;
        final long relByteStart;
        final int byteSize;
        final int typeId;
        final int classId;

        SfObject(int byteStartFieldOff, int byteSizeFieldOff, long pathId, long relByteStart, int byteSize, int typeId, int classId) {
            this.byteStartFieldOff = byteStartFieldOff;
            this.byteSizeFieldOff = byteSizeFieldOff;
            this.pathId = pathId;
            this.relByteStart = relByteStart;
            this.byteSize = byteSize;
            this.typeId = typeId;
            this.classId = classId;
        }
    }

    private static final class ParsedSerializedFile {
        final int version;
        final boolean bigEndian;
        final long dataOffset;
        final List<SfObject> objects;

        ParsedSerializedFile(int version, boolean bigEndian, long dataOffset, List<SfObject> objects) {
            this.version = version;
            this.bigEndian = bigEndian;
            this.dataOffset = dataOffset;
            this.objects = objects;
        }
    }

    /**
     * Automatically locates the active HybridCLR assembly {@code __data} bundle for ANY game version
     * by scanning {@code com.unity.addressables/catalog_*.json} (newest version first), with a fallback
     * scan across large {@code AssetBundles/*\/*\/__data} files if a future catalog changes its key.
     */
    static BundleLocation locateActiveAssemblyBundle(File filesRoot) {
        if (filesRoot == null || !filesRoot.isDirectory()) {
            return null;
        }
        File aaDir = new File(filesRoot, "com.unity.addressables");
        if (aaDir.isDirectory()) {
            File[] children = aaDir.listFiles();
            List<File> catalogs = new ArrayList<>();
            if (children != null) {
                for (File f : children) {
                    if (f != null && f.isFile() && CATALOG_NAME_RE.matcher(f.getName()).matches()) {
                        catalogs.add(f);
                    }
                }
            }
            Collections.sort(catalogs, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    int vc = compareCatalogVersion(extractCatalogVersion(b.getName()), extractCatalogVersion(a.getName()));
                    if (vc != 0) return vc;
                    return Long.compare(b.lastModified(), a.lastModified());
                }
            });
            for (File cat : catalogs) {
                try {
                    String rel = AddressablesCatalog.resolveManagedRuntimeRelativePath(filesRoot, cat, null);
                    File target = new File(filesRoot, rel);
                    if (target.isFile() && target.length() >= 1024L * 1024L && target.length() <= MAX_BUNDLE_BYTES) {
                        return new BundleLocation(cat, extractCatalogVersion(cat.getName()), rel, target);
                    }
                } catch (Exception ignored) {
                    // Try next catalog or fallback scan
                }
            }
        }

        // Fallback: scan large AssetBundles for AstralParty.Runtime.dll TextAsset
        File bundlesRoot = new File(filesRoot, "com.unity.addressables/AssetBundles");
        if (!bundlesRoot.isDirectory()) {
            return null;
        }
        File[] groups = bundlesRoot.listFiles();
        if (groups == null) return null;
        File bestFile = null;
        String bestRel = null;
        long bestMtime = -1L;
        for (File group : groups) {
            if (group == null || !group.isDirectory()) continue;
            File[] hashes = group.listFiles();
            if (hashes == null) continue;
            for (File hashDir : hashes) {
                if (hashDir == null || !hashDir.isDirectory()) continue;
                File data = new File(hashDir, "__data");
                if (!data.isFile()) continue;
                long len = data.length();
                if (len < 4L * 1024L * 1024L || len > MAX_BUNDLE_BYTES) continue;
                try {
                    if (inspectBundleBytes(readFileLimited(data, MAX_BUNDLE_BYTES)) != BUNDLE_MISSING) {
                        if (data.lastModified() > bestMtime) {
                            bestMtime = data.lastModified();
                            bestFile = data;
                            bestRel = "com.unity.addressables/AssetBundles/" + group.getName() + "/" + hashDir.getName() + "/__data";
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        if (bestFile != null) {
            return new BundleLocation(null, "auto", bestRel, bestFile);
        }
        return null;
    }

    static int inspectBundleFile(File bundleFile) {
        if (bundleFile == null || !bundleFile.isFile() || bundleFile.length() > MAX_BUNDLE_BYTES) {
            return BUNDLE_MISSING;
        }
        try {
            return inspectBundleBytes(readFileLimited(bundleFile, MAX_BUNDLE_BYTES));
        } catch (Exception ignored) {
            return BUNDLE_MISSING;
        }
    }

    static int inspectBundleBytes(byte[] bundleBytes) throws IOException {
        ParsedUnityFs fs = parseUnityFs(bundleBytes);
        for (FsNode node : fs.nodes) {
            if (node.size <= 0 || node.offset < 0 || node.offset + node.size > fs.stream.length) continue;
            byte[] cab = Arrays.copyOfRange(fs.stream, (int) node.offset, (int) (node.offset + node.size));
            ParsedSerializedFile sf;
            try {
                sf = parseSerializedFile(cab);
            } catch (Exception ignored) {
                continue;
            }
            boolean hasFullXingShu = false;
            int runtimeState = -1;
            for (SfObject obj : sf.objects) {
                if (obj.classId != TEXT_ASSET_CLASS_ID) continue;
                int objOff = (int) (sf.dataOffset + obj.relByteStart);
                String name = readTextAssetName(cab, objOff, obj.byteSize, sf.bigEndian);
                if (FULL_XINGSHU_TEXT_ASSET_NAME.equals(name)) {
                    hasFullXingShu = true;
                } else if (RUNTIME_TEXT_ASSET_NAME.equals(name)) {
                    byte[] dllBytes = readTextAssetScript(cab, objOff, obj.byteSize, sf.bigEndian);
                    runtimeState = DotNetSpeedBootstrapPatcher.inspect(dllBytes);
                }
            }
            if (hasFullXingShu || runtimeState == DotNetSpeedBootstrapPatcher.STATE_FULL_XINGSHU) {
                return BUNDLE_FULL_XINGSHU;
            }
            if (runtimeState == DotNetSpeedBootstrapPatcher.STATE_SPEED_MICRO) {
                return BUNDLE_SPEED_MICRO;
            }
            if (runtimeState == DotNetSpeedBootstrapPatcher.STATE_VANILLA) {
                return BUNDLE_VANILLA;
            }
        }
        return BUNDLE_MISSING;
    }

    static PatchResult patchBundleBytes(byte[] bundleBytes) throws IOException {
        String origSha = sha256Hex(bundleBytes);
        ParsedUnityFs fs = parseUnityFs(bundleBytes);
        if (fs.nodes.isEmpty()) {
            throw new IOException("UnityFS 包内缺少 CAB 节点");
        }

        int targetNodeIdx = -1;
        byte[] patchedCab = null;
        boolean alreadyPatched = false;

        for (int n = 0; n < fs.nodes.size(); n++) {
            FsNode node = fs.nodes.get(n);
            if (node.size <= 0 || node.offset < 0 || node.offset + node.size > fs.stream.length) continue;
            byte[] cab = Arrays.copyOfRange(fs.stream, (int) node.offset, (int) (node.offset + node.size));
            ParsedSerializedFile sf;
            try {
                sf = parseSerializedFile(cab);
            } catch (Exception ignored) {
                continue;
            }
            int runtimeObjIdx = -1;
            for (int i = 0; i < sf.objects.size(); i++) {
                SfObject obj = sf.objects.get(i);
                if (obj.classId != TEXT_ASSET_CLASS_ID) continue;
                int objOff = (int) (sf.dataOffset + obj.relByteStart);
                String name = readTextAssetName(cab, objOff, obj.byteSize, sf.bigEndian);
                if (FULL_XINGSHU_TEXT_ASSET_NAME.equals(name)) {
                    throw new IOException("当前热更包已安装完整星枢框架，请先还原官方原版再启用独立极速引擎");
                }
                if (RUNTIME_TEXT_ASSET_NAME.equals(name)) {
                    runtimeObjIdx = i;
                }
            }
            if (runtimeObjIdx < 0) continue;

            SfObject targetObj = sf.objects.get(runtimeObjIdx);
            int objOff = (int) (sf.dataOffset + targetObj.relByteStart);
            byte[] dllBytes = readTextAssetScript(cab, objOff, targetObj.byteSize, sf.bigEndian);
            int state = DotNetSpeedBootstrapPatcher.inspect(dllBytes);
            if (state == DotNetSpeedBootstrapPatcher.STATE_FULL_XINGSHU) {
                throw new IOException("当前热更包已安装完整星枢框架，请先还原官方原版再启用独立极速引擎");
            }
            if (state == DotNetSpeedBootstrapPatcher.STATE_SPEED_MICRO) {
                alreadyPatched = true;
                return new PatchResult(bundleBytes.clone(), origSha, origSha, true);
            }

            byte[] patchedDll = DotNetSpeedBootstrapPatcher.patch(dllBytes);
            byte[] newTextAssetBytes = buildTextAssetObject(RUNTIME_TEXT_ASSET_NAME, patchedDll, sf.bigEndian);
            patchedCab = rebuildSerializedFile(cab, sf, runtimeObjIdx, newTextAssetBytes);
            targetNodeIdx = n;
            break;
        }

        if (targetNodeIdx < 0 || patchedCab == null) {
            throw new IOException("未能在热更包中找到 AstralParty.Runtime.dll");
        }

        // Rebuild UnityFS stream & node directory
        ByteArrayOutputStream newStream = new ByteArrayOutputStream(fs.stream.length + (patchedCab.length - (int) fs.nodes.get(targetNodeIdx).size) + 64);
        List<FsNode> newNodes = new ArrayList<>(fs.nodes.size());
        for (int n = 0; n < fs.nodes.size(); n++) {
            FsNode old = fs.nodes.get(n);
            long off = newStream.size();
            if (n == targetNodeIdx) {
                newStream.write(patchedCab);
                newNodes.add(new FsNode(off, patchedCab.length, old.flags, old.path));
            } else {
                newStream.write(fs.stream, (int) old.offset, (int) old.size);
                newNodes.add(new FsNode(off, old.size, old.flags, old.path));
            }
        }
        byte[] packed = packUnityFsLz4(fs.formatVer, fs.playerVer, fs.engineVer, newNodes, newStream.toByteArray());
        return new PatchResult(packed, origSha, sha256Hex(packed), alreadyPatched);
    }

    private static byte[] rebuildSerializedFile(
            byte[] origCab,
            ParsedSerializedFile sf,
            int replaceObjIdx,
            byte[] newObjectBytes) throws IOException {
        int dataOff = (int) sf.dataOffset;
        byte[] headerCopy = Arrays.copyOf(origCab, dataOff);

        // Sort objects by original relByteStart so we preserve exact relative ordering
        Integer[] order = new Integer[sf.objects.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Long.compare(sf.objects.get(a).relByteStart, sf.objects.get(b).relByteStart);
            }
        });

        ByteArrayOutputStream dataOut = new ByteArrayOutputStream(origCab.length - dataOff + newObjectBytes.length + 1024);
        for (int idx : order) {
            SfObject obj = sf.objects.get(idx);
            // Unity aligns each object start to 8 bytes within data section
            while ((dataOut.size() & 7) != 0) {
                dataOut.write(0);
            }
            long newRelStart = dataOut.size();
            int newSize;
            if (idx == replaceObjIdx) {
                dataOut.write(newObjectBytes);
                newSize = newObjectBytes.length;
            } else {
                int oldAbs = dataOff + (int) obj.relByteStart;
                if (oldAbs < 0 || oldAbs + obj.byteSize > origCab.length) {
                    throw new IOException("SerializedFile 对象越界");
                }
                dataOut.write(origCab, oldAbs, obj.byteSize);
                newSize = obj.byteSize;
            }

            if (sf.version >= 22) {
                writeI64(headerCopy, obj.byteStartFieldOff, newRelStart, sf.bigEndian);
            } else {
                writeI32(headerCopy, obj.byteStartFieldOff, (int) newRelStart, sf.bigEndian);
            }
            writeI32(headerCopy, obj.byteSizeFieldOff, newSize, sf.bigEndian);
        }

        byte[] dataBytes = dataOut.toByteArray();
        long newFileSize = (long) dataOff + dataBytes.length;
        // Header fileSize is ALWAYS big-endian in Unity SerializedFile header!
        if (sf.version >= 22) {
            writeI64Be(headerCopy, 24, newFileSize);
        } else {
            writeI32Be(headerCopy, 4, (int) newFileSize);
        }

        byte[] out = new byte[dataOff + dataBytes.length];
        System.arraycopy(headerCopy, 0, out, 0, dataOff);
        System.arraycopy(dataBytes, 0, out, dataOff, dataBytes.length);
        return out;
    }

    private static byte[] buildTextAssetObject(String name, byte[] scriptBytes, boolean bigEndian) throws IOException {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        int namePad = (4 - (nameBytes.length & 3)) & 3;
        int scriptPad = (4 - (scriptBytes.length & 3)) & 3;
        ByteArrayOutputStream out = new ByteArrayOutputStream(8 + nameBytes.length + namePad + scriptBytes.length + scriptPad);
        writeI32Stream(out, nameBytes.length, bigEndian);
        out.write(nameBytes);
        for (int i = 0; i < namePad; i++) out.write(0);
        writeI32Stream(out, scriptBytes.length, bigEndian);
        out.write(scriptBytes);
        for (int i = 0; i < scriptPad; i++) out.write(0);
        return out.toByteArray();
    }

    private static String readTextAssetName(byte[] cab, int objOff, int objSize, boolean bigEndian) {
        if (objOff < 0 || objSize < 8 || objOff + objSize > cab.length) return "";
        int nameLen = readI32(cab, objOff, bigEndian);
        if (nameLen <= 0 || nameLen > 512 || objOff + 4 + nameLen > objOff + objSize) return "";
        return new String(cab, objOff + 4, nameLen, StandardCharsets.UTF_8);
    }

    private static byte[] readTextAssetScript(byte[] cab, int objOff, int objSize, boolean bigEndian) throws IOException {
        int nameLen = readI32(cab, objOff, bigEndian);
        int scriptOff = alignUp(objOff + 4 + nameLen, 4);
        if (scriptOff + 4 > objOff + objSize) {
            throw new IOException("TextAsset 字节长度头越界");
        }
        int scriptLen = readI32(cab, scriptOff, bigEndian);
        int dataStart = scriptOff + 4;
        if (scriptLen <= 0 || dataStart + scriptLen > objOff + objSize) {
            throw new IOException("TextAsset 脚本内容越界");
        }
        return Arrays.copyOfRange(cab, dataStart, dataStart + scriptLen);
    }

    private static ParsedSerializedFile parseSerializedFile(byte[] cab) throws IOException {
        if (cab.length < 64) {
            throw new IOException("SerializedFile 过短");
        }
        int version = i32Be(cab, 8);
        if (version < 17 || version > 30) {
            throw new IOException("不支持的 SerializedFile 版本: " + version);
        }
        boolean bigEndian = cab[16] != 0;
        long dataOffset;
        int pos;
        if (version >= 22) {
            dataOffset = i64Be(cab, 32);
            pos = 48;
        } else {
            dataOffset = i32Be(cab, 12) & 0xFFFFFFFFL;
            pos = 20;
        }
        if (dataOffset <= pos || dataOffset > cab.length) {
            throw new IOException("SerializedFile dataOffset 无效");
        }

        // Skip unityVersion C-string
        while (pos < cab.length && cab[pos] != 0) pos++;
        pos++; // null terminator
        pos += 4; // targetPlatform
        boolean enableTypeTree = cab[pos] != 0;
        pos += 1;

        int typeCount = readI32(cab, pos, bigEndian);
        pos += 4;
        if (typeCount < 0 || typeCount > 65536) {
            throw new IOException("SerializedFile typeCount 无效: " + typeCount);
        }
        int[] typeClassIds = new int[typeCount];
        for (int i = 0; i < typeCount; i++) {
            int classId = readI32(cab, pos, bigEndian);
            pos += 4;
            typeClassIds[i] = classId;
            pos += 1; // isStrippedType
            pos += 2; // scriptTypeIndex
            if (classId == 114) {
                pos += 16; // scriptId
            }
            pos += 16; // oldTypeHash
            if (enableTypeTree) {
                int nodeCount = readI32(cab, pos, bigEndian);
                int strBufSize = readI32(cab, pos + 4, bigEndian);
                pos += 8;
                int nodeBytes = (version >= 19 ? 32 : 24) * nodeCount;
                pos += nodeBytes + strBufSize;
                if (version >= 21) {
                    int depCount = readI32(cab, pos, bigEndian);
                    pos += 4 + depCount * 4;
                }
            }
            if (pos > dataOffset) {
                throw new IOException("解析 TypeTree 越界");
            }
        }

        int objCount = readI32(cab, pos, bigEndian);
        pos += 4;
        if (objCount < 0 || objCount > 100000) {
            throw new IOException("SerializedFile objectCount 无效: " + objCount);
        }
        List<SfObject> objects = new ArrayList<>(objCount);
        for (int i = 0; i < objCount; i++) {
            pos = alignUp(pos, 4);
            long pathId = readI64(cab, pos, bigEndian);
            pos += 8;
            int byteStartFieldOff = pos;
            long relByteStart;
            if (version >= 22) {
                relByteStart = readI64(cab, pos, bigEndian);
                pos += 8;
            } else {
                relByteStart = readI32(cab, pos, bigEndian) & 0xFFFFFFFFL;
                pos += 4;
            }
            int byteSizeFieldOff = pos;
            int byteSize = readI32(cab, pos, bigEndian);
            pos += 4;
            int typeId = readI32(cab, pos, bigEndian);
            pos += 4;
            int classId = (typeId >= 0 && typeId < typeClassIds.length) ? typeClassIds[typeId] : -1;
            objects.add(new SfObject(byteStartFieldOff, byteSizeFieldOff, pathId, relByteStart, byteSize, typeId, classId));
        }

        return new ParsedSerializedFile(version, bigEndian, dataOffset, objects);
    }

    private static ParsedUnityFs parseUnityFs(byte[] data) throws IOException {
        if (data.length < 32 || !startsWith(data, UNITYFS_MAGIC)) {
            throw new IOException("不是有效的 UnityFS 资源包");
        }
        int pos = UNITYFS_MAGIC.length;
        int formatVer = i32Be(data, pos);
        pos += 4;
        int pEnd = indexOfZero(data, pos);
        String playerVer = new String(data, pos, pEnd - pos, StandardCharsets.UTF_8);
        pos = pEnd + 1;
        int eEnd = indexOfZero(data, pos);
        String engineVer = new String(data, pos, eEnd - pos, StandardCharsets.UTF_8);
        pos = eEnd + 1;

        pos += 8; // totalSize
        int cInfoSize = i32Be(data, pos);
        pos += 4;
        int uInfoSize = i32Be(data, pos);
        pos += 4;
        int flags = i32Be(data, pos);
        pos += 4;

        if (formatVer >= 7) {
            pos = alignUp(pos, 16);
        }
        int infoComp = flags & 0x3F;
        boolean infoAtEnd = (flags & 0x80) != 0;
        byte[] infoRaw;
        int blocksStart;
        if (infoAtEnd) {
            infoRaw = decompressUnityBlock(data, data.length - cInfoSize, cInfoSize, uInfoSize, infoComp);
            blocksStart = pos;
        } else {
            infoRaw = decompressUnityBlock(data, pos, cInfoSize, uInfoSize, infoComp);
            blocksStart = pos + cInfoSize;
        }
        if ((flags & 0x200) != 0) {
            blocksStart = alignUp(blocksStart, 16);
        }

        int ip = 16; // 16-byte uncompressedDataHash
        int blockCount = i32Be(infoRaw, ip);
        ip += 4;
        List<FsBlock> blocks = new ArrayList<>(blockCount);
        long totalU = 0L;
        for (int i = 0; i < blockCount; i++) {
            int u = i32Be(infoRaw, ip);
            int c = i32Be(infoRaw, ip + 4);
            int f = u16Be(infoRaw, ip + 8);
            ip += 10;
            blocks.add(new FsBlock(u, c, f));
            totalU += u & 0xFFFFFFFFL;
        }
        if (totalU <= 0L || totalU > MAX_STREAM_BYTES) {
            throw new IOException("UnityFS 流体积超出安全范围: " + totalU);
        }

        int nodeCount = i32Be(infoRaw, ip);
        ip += 4;
        List<FsNode> nodes = new ArrayList<>(nodeCount);
        for (int i = 0; i < nodeCount; i++) {
            long nOff = i64Be(infoRaw, ip);
            long nSize = i64Be(infoRaw, ip + 8);
            int nFlags = i32Be(infoRaw, ip + 16);
            ip += 20;
            int nEnd = indexOfZero(infoRaw, ip);
            String nPath = new String(infoRaw, ip, nEnd - ip, StandardCharsets.UTF_8);
            ip = nEnd + 1;
            nodes.add(new FsNode(nOff, nSize, nFlags, nPath));
        }

        byte[] stream = new byte[(int) totalU];
        int bp = blocksStart;
        int outPos = 0;
        for (FsBlock blk : blocks) {
            byte[] dec = decompressUnityBlock(data, bp, blk.cSize, blk.uSize, blk.flags & 0x3F);
            System.arraycopy(dec, 0, stream, outPos, dec.length);
            bp += blk.cSize;
            outPos += dec.length;
        }

        return new ParsedUnityFs(formatVer, playerVer, engineVer, nodes, stream);
    }

    private static byte[] packUnityFsLz4(
            int formatVer,
            String playerVer,
            String engineVer,
            List<FsNode> nodes,
            byte[] stream) throws IOException {
        List<FsBlock> blocks = new ArrayList<>();
        ByteArrayOutputStream compressedBlocks = new ByteArrayOutputStream(stream.length / 2 + 1024);

        int offset = 0;
        while (offset < stream.length) {
            int chunkLen = Math.min(LZ4_BLOCK_SIZE, stream.length - offset);
            byte[] comp = lz4CompressBlock(stream, offset, chunkLen);
            if (comp.length < chunkLen) {
                blocks.add(new FsBlock(chunkLen, comp.length, 0x0043)); // LZ4HC flag + streamed bit
                compressedBlocks.write(comp);
            } else {
                blocks.add(new FsBlock(chunkLen, chunkLen, 0x0040)); // uncompressed
                compressedBlocks.write(stream, offset, chunkLen);
            }
            offset += chunkLen;
        }
        byte[] blocksData = compressedBlocks.toByteArray();

        // Build blocksInfo
        ByteArrayOutputStream infoOut = new ByteArrayOutputStream(64 + blocks.size() * 10 + nodes.size() * 64);
        for (int i = 0; i < 16; i++) infoOut.write(0); // uncompressedDataHash
        writeI32BeStream(infoOut, blocks.size());
        for (FsBlock blk : blocks) {
            writeI32BeStream(infoOut, blk.uSize);
            writeI32BeStream(infoOut, blk.cSize);
            writeU16BeStream(infoOut, blk.flags);
        }
        writeI32BeStream(infoOut, nodes.size());
        for (FsNode node : nodes) {
            writeI64BeStream(infoOut, node.offset);
            writeI64BeStream(infoOut, node.size);
            writeI32BeStream(infoOut, node.flags);
            infoOut.write(node.path.getBytes(StandardCharsets.UTF_8));
            infoOut.write(0);
        }
        byte[] infoUncomp = infoOut.toByteArray();
        byte[] infoComp = lz4CompressBlock(infoUncomp, 0, infoUncomp.length);
        int infoFlags;
        byte[] infoPayload;
        if (infoComp.length < infoUncomp.length) {
            infoFlags = 0x43; // LZ4HC + BlocksAndDirectoryInfoCombined
            infoPayload = infoComp;
        } else {
            infoFlags = 0x40;
            infoPayload = infoUncomp;
        }

        int ver = Math.max(formatVer, 7);
        ByteArrayOutputStream prefix = new ByteArrayOutputStream(128);
        prefix.write(UNITYFS_MAGIC);
        writeI32BeStream(prefix, ver);
        prefix.write(playerVer.getBytes(StandardCharsets.UTF_8));
        prefix.write(0);
        prefix.write(engineVer.getBytes(StandardCharsets.UTF_8));
        prefix.write(0);
        int totalSizePos = prefix.size();
        writeI64BeStream(prefix, 0L); // placeholder
        writeI32BeStream(prefix, infoPayload.length);
        writeI32BeStream(prefix, infoUncomp.length);
        writeI32BeStream(prefix, infoFlags);
        while ((prefix.size() & 15) != 0) prefix.write(0);

        byte[] headerBytes = prefix.toByteArray();
        long totalSize = (long) headerBytes.length + infoPayload.length + blocksData.length;
        writeI64Be(headerBytes, totalSizePos, totalSize);

        byte[] finalOut = new byte[(int) totalSize];
        int wp = 0;
        System.arraycopy(headerBytes, 0, finalOut, wp, headerBytes.length);
        wp += headerBytes.length;
        System.arraycopy(infoPayload, 0, finalOut, wp, infoPayload.length);
        wp += infoPayload.length;
        System.arraycopy(blocksData, 0, finalOut, wp, blocksData.length);
        return finalOut;
    }

    private static byte[] decompressUnityBlock(byte[] src, int off, int cSize, int uSize, int compType) throws IOException {
        if (off < 0 || cSize < 0 || off + cSize > src.length || uSize < 0 || uSize > MAX_STREAM_BYTES) {
            throw new IOException("UnityFS 数据块越界");
        }
        if (compType == 0) {
            if (cSize != uSize) throw new IOException("无压缩块长度不一致");
            return Arrays.copyOfRange(src, off, off + cSize);
        }
        if (compType == 2 || compType == 3) {
            return lz4DecompressBlock(src, off, cSize, uSize);
        }
        throw new IOException("不支持的 UnityFS 压缩类型: " + compType);
    }

    static byte[] lz4DecompressBlock(byte[] src, int srcOff, int srcLen, int expectedOutLen) throws IOException {
        byte[] dst = new byte[expectedOutLen];
        int ip = srcOff;
        int ipEnd = srcOff + srcLen;
        int op = 0;
        while (ip < ipEnd) {
            int token = src[ip++] & 0xFF;
            int litLen = token >>> 4;
            if (litLen == 15) {
                while (ip < ipEnd) {
                    int b = src[ip++] & 0xFF;
                    litLen += b;
                    if (b != 255) break;
                }
            }
            if (ip + litLen > ipEnd || op + litLen > expectedOutLen) {
                throw new IOException("LZ4 literal 越界");
            }
            System.arraycopy(src, ip, dst, op, litLen);
            ip += litLen;
            op += litLen;
            if (ip >= ipEnd) break;

            if (ip + 2 > ipEnd) throw new IOException("LZ4 offset 截断");
            int matchOffset = (src[ip] & 0xFF) | ((src[ip + 1] & 0xFF) << 8);
            ip += 2;
            if (matchOffset <= 0 || matchOffset > op) throw new IOException("LZ4 match offset 无效");
            int matchLen = (token & 0x0F) + 4;
            if ((token & 0x0F) == 15) {
                while (ip < ipEnd) {
                    int b = src[ip++] & 0xFF;
                    matchLen += b;
                    if (b != 255) break;
                }
            }
            if (op + matchLen > expectedOutLen) throw new IOException("LZ4 match 越界");
            int ref = op - matchOffset;
            for (int k = 0; k < matchLen; k++) {
                dst[op++] = dst[ref + k];
            }
        }
        if (op != expectedOutLen) {
            throw new IOException("LZ4 解压长度不匹配: " + op + " != " + expectedOutLen);
        }
        return dst;
    }

    /** Standard fast LZ4 raw block compressor (zero external dependencies). */
    static byte[] lz4CompressBlock(byte[] src, int srcOff, int srcLen) {
        if (srcLen == 0) return new byte[0];
        ByteArrayOutputStream out = new ByteArrayOutputStream(srcLen + (srcLen >>> 4) + 16);
        int[] hashTable = new int[1 << 14];
        Arrays.fill(hashTable, -1);

        int srcEnd = srcOff + srcLen;
        int matchLimit = srcEnd - 5;
        int mflimit = srcEnd - 12;
        int anchor = srcOff;
        int ip = srcOff;

        if (srcLen >= 13) {
            ip++;
            while (ip <= mflimit) {
                int h = lz4Hash4(src, ip);
                int ref = hashTable[h];
                hashTable[h] = ip;
                if (ref < srcOff || (ip - ref) > 65535
                        || src[ref] != src[ip] || src[ref + 1] != src[ip + 1]
                        || src[ref + 2] != src[ip + 2] || src[ref + 3] != src[ip + 3]) {
                    ip++;
                    continue;
                }
                int matchLen = 4;
                while (ip + matchLen < matchLimit && src[ref + matchLen] == src[ip + matchLen]) {
                    matchLen++;
                }
                int litLen = ip - anchor;
                int mlCode = matchLen - 4;
                int token = (Math.min(litLen, 15) << 4) | Math.min(mlCode, 15);
                out.write(token);
                if (litLen >= 15) writeLz4ExtraLen(out, litLen - 15);
                out.write(src, anchor, litLen);

                int offset = ip - ref;
                out.write(offset & 0xFF);
                out.write((offset >>> 8) & 0xFF);
                if (mlCode >= 15) writeLz4ExtraLen(out, mlCode - 15);

                ip += matchLen;
                anchor = ip;
                if (ip <= mflimit) {
                    hashTable[lz4Hash4(src, ip - 2)] = ip - 2;
                }
            }
        }

        // Emit final literals
        int lastLit = srcEnd - anchor;
        out.write(Math.min(lastLit, 15) << 4);
        if (lastLit >= 15) writeLz4ExtraLen(out, lastLit - 15);
        out.write(src, anchor, lastLit);
        return out.toByteArray();
    }

    private static int lz4Hash4(byte[] b, int p) {
        int v = (b[p] & 0xFF)
                | ((b[p + 1] & 0xFF) << 8)
                | ((b[p + 2] & 0xFF) << 16)
                | ((b[p + 3] & 0xFF) << 24);
        return ((v * 0x9E3779B1) >>> 18) & 0x3FFF;
    }

    private static void writeLz4ExtraLen(ByteArrayOutputStream out, int rem) {
        while (rem >= 255) {
            out.write(255);
            rem -= 255;
        }
        out.write(rem);
    }

    static String extractCatalogVersion(String fileName) {
        if (fileName == null) return "";
        Matcher m = CATALOG_NAME_RE.matcher(fileName);
        return m.matches() ? m.group(1) : "";
    }

    static int compareCatalogVersion(String a, String b) {
        String[] pa = (a == null ? "" : a).split("[^0-9]+");
        String[] pb = (b == null ? "" : b).split("[^0-9]+");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            long va = (i < pa.length && !pa[i].isEmpty()) ? safeParseLong(pa[i]) : 0L;
            long vb = (i < pb.length && !pb[i].isEmpty()) ? safeParseLong(pb[i]) : 0L;
            if (va != vb) return Long.compare(va, vb);
        }
        return (a == null ? "" : a).compareTo(b == null ? "" : b);
    }

    private static long safeParseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    static byte[] readFileLimited(File file, int maxBytes) throws IOException {
        long len = file.length();
        if (len < 0 || len > maxBytes) {
            throw new IOException("文件大小超出安全限制: " + len);
        }
        byte[] buf = new byte[(int) len];
        try (FileInputStream in = new FileInputStream(file)) {
            int off = 0;
            while (off < buf.length) {
                int r = in.read(buf, off, buf.length - off);
                if (r < 0) break;
                off += r;
            }
            if (off != buf.length) throw new IOException("文件读取不完整");
        }
        return buf;
    }

    static void writeFileAtomic(File target, byte[] data) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            throw new IOException("无法创建目录: " + parent);
        }
        File tmp = new File(parent, target.getName() + ".xstmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.getFD().sync();
        }
        if (target.exists() && !target.delete()) {
            // Best-effort rename overwrite on POSIX
        }
        if (!tmp.renameTo(target)) {
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(data);
                out.getFD().sync();
            } finally {
                tmp.delete();
            }
        }
    }

    static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) return false;
        }
        return true;
    }

    private static int indexOfZero(byte[] b, int from) throws IOException {
        for (int i = from; i < b.length; i++) {
            if (b[i] == 0) return i;
        }
        throw new IOException("缺少 C 字符串结束符");
    }

    private static int alignUp(int v, int a) {
        int r = v % a;
        return r == 0 ? v : v + (a - r);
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

    private static long i64Be(byte[] b, int p) {
        return ((i32Be(b, p) & 0xFFFFFFFFL) << 32) | (i32Be(b, p + 4) & 0xFFFFFFFFL);
    }

    private static int i32Le(byte[] b, int p) {
        return (b[p] & 0xFF)
                | ((b[p + 1] & 0xFF) << 8)
                | ((b[p + 2] & 0xFF) << 16)
                | ((b[p + 3] & 0xFF) << 24);
    }

    private static long i64Le(byte[] b, int p) {
        return (i32Le(b, p) & 0xFFFFFFFFL) | ((i32Le(b, p + 4) & 0xFFFFFFFFL) << 32);
    }

    private static int readI32(byte[] b, int p, boolean be) {
        return be ? i32Be(b, p) : i32Le(b, p);
    }

    private static long readI64(byte[] b, int p, boolean be) {
        return be ? i64Be(b, p) : i64Le(b, p);
    }

    private static void writeI32Be(byte[] b, int p, int v) {
        b[p] = (byte) ((v >>> 24) & 0xFF);
        b[p + 1] = (byte) ((v >>> 16) & 0xFF);
        b[p + 2] = (byte) ((v >>> 8) & 0xFF);
        b[p + 3] = (byte) (v & 0xFF);
    }

    private static void writeI64Be(byte[] b, int p, long v) {
        writeI32Be(b, p, (int) (v >>> 32));
        writeI32Be(b, p + 4, (int) v);
    }

    private static void writeI32Le(byte[] b, int p, int v) {
        b[p] = (byte) (v & 0xFF);
        b[p + 1] = (byte) ((v >>> 8) & 0xFF);
        b[p + 2] = (byte) ((v >>> 16) & 0xFF);
        b[p + 3] = (byte) ((v >>> 24) & 0xFF);
    }

    private static void writeI64Le(byte[] b, int p, long v) {
        writeI32Le(b, p, (int) v);
        writeI32Le(b, p + 4, (int) (v >>> 32));
    }

    private static void writeI32(byte[] b, int p, int v, boolean be) {
        if (be) writeI32Be(b, p, v);
        else writeI32Le(b, p, v);
    }

    private static void writeI64(byte[] b, int p, long v, boolean be) {
        if (be) writeI64Be(b, p, v);
        else writeI64Le(b, p, v);
    }

    private static void writeU16BeStream(ByteArrayOutputStream out, int v) {
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeI32BeStream(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private static void writeI64BeStream(ByteArrayOutputStream out, long v) {
        writeI32BeStream(out, (int) (v >>> 32));
        writeI32BeStream(out, (int) v);
    }

    private static void writeI32Stream(ByteArrayOutputStream out, int v, boolean be) {
        if (be) {
            writeI32BeStream(out, v);
        } else {
            out.write(v & 0xFF);
            out.write((v >>> 8) & 0xFF);
            out.write((v >>> 16) & 0xFF);
            out.write((v >>> 24) & 0xFF);
        }
    }
}
