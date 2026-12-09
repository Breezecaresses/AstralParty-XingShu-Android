package app.xingshu.installer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java, zero-table-rewrite ECMA-335 PE/CLI bootstrap injector for Android HybridCLR
 * {@code AstralParty.Runtime.dll}.
 *
 * <p>Instead of adding rows to {@code #~} metadata tables (which would require rebuilding all
 * coded-index widths across an 11+ MB assembly), this patcher dynamically resolves existing
 * {@code TypeRef} and {@code MemberRef} tokens in any version of {@code AstralParty.Runtime.dll}
 * and injects a zero-local, stack-only, exception-guarded bootstrap into
 * {@code Core.GameManager::GameStart()} that loads {@code <persistentDataPath>/xingshu/XingShu.SpeedMicro.dll}
 * via {@code RuntimeReflectionExtensions.GetRuntimeMethod} + {@code Assembly.Load(byte[])}.
 *
 * <p>This allows the pure speed engine to auto-adapt locally on the phone across arbitrary
 * official game updates without cloud manifest updates or PC recompilation.
 */
final class DotNetSpeedBootstrapPatcher {
    static final int STATE_VANILLA = 0;
    static final int STATE_SPEED_MICRO = 1;
    static final int STATE_FULL_XINGSHU = 2;

    static final String MARKER_US = "XINGSHU_SPEED_MICRO_V1";
    static final String RELATIVE_DLL_PATH = "xingshu/XingShu.SpeedMicro.dll";
    static final String ENTRY_TYPE_NAME = "XingShu.SpeedMicro.SpeedMicroBoot";
    static final String ENTRY_METHOD_NAME = "Install";

    private static final String FULL_XINGSHU_MARKER = "XingShuUpdatedBootstrap";

    private DotNetSpeedBootstrapPatcher() {}

    private static final class Section {
        final int headerOff;
        final String name;
        final int vSize;
        final int vRva;
        final int rawSize;
        final int rawPtr;
        final int chars;

        Section(int headerOff, String name, int vSize, int vRva, int rawSize, int rawPtr, int chars) {
            this.headerOff = headerOff;
            this.name = name;
            this.vSize = vSize;
            this.vRva = vRva;
            this.rawSize = rawSize;
            this.rawPtr = rawPtr;
            this.chars = chars;
        }
    }

    private static final class StreamInfo {
        final int headerOff;
        final int relOff;
        final int size;
        final String name;

        StreamInfo(int headerOff, int relOff, int size, String name) {
            this.headerOff = headerOff;
            this.relOff = relOff;
            this.size = size;
            this.name = name;
        }
    }

    private static final class EhClause {
        final int flags;
        final int tryOff;
        final int tryLen;
        final int handlerOff;
        final int handlerLen;
        final int classTokenOrFilter;

        EhClause(int flags, int tryOff, int tryLen, int handlerOff, int handlerLen, int classTokenOrFilter) {
            this.flags = flags;
            this.tryOff = tryOff;
            this.tryLen = tryLen;
            this.handlerOff = handlerOff;
            this.handlerLen = handlerLen;
            this.classTokenOrFilter = classTokenOrFilter;
        }
    }

    private static final class MethodBodyInfo {
        final byte[] code;
        final int maxStack;
        final boolean initLocals;
        final int localVarSigTok;
        final List<EhClause> ehClauses;

        MethodBodyInfo(byte[] code, int maxStack, boolean initLocals, int localVarSigTok, List<EhClause> ehClauses) {
            this.code = code;
            this.maxStack = maxStack;
            this.initLocals = initLocals;
            this.localVarSigTok = localVarSigTok;
            this.ehClauses = ehClauses;
        }
    }

    private static final class ResolvedTokens {
        int typeRefObject;
        int typeRefType;
        int typeRefException;
        int typeRefMethodBase;

        int mrGetPersistentDataPath;
        int mrPathCombine2;
        int mrFileExists;
        int mrFileReadAllBytes;
        int mrTypeGetType1;
        int mrTypeGetMethod1;
        int mrMethodBaseInvoke;

        int gameStartMethodDefRvaFileOff;
        int gameStartOriginalRva;
    }

    private static final class ParsedPe {
        final byte[] raw;
        final int peOff;
        final int optOff;
        final int ddOff;
        final int numDataDirs;
        final int secAlign;
        final int fileAlign;
        final List<Section> sections;
        final int textSecIndex;
        final int cliOff;
        final int metaRva;
        final int metaOff;
        final int metaSize;
        final Map<String, StreamInfo> streams;

        ParsedPe(
                byte[] raw,
                int peOff,
                int optOff,
                int ddOff,
                int numDataDirs,
                int secAlign,
                int fileAlign,
                List<Section> sections,
                int textSecIndex,
                int cliOff,
                int metaRva,
                int metaOff,
                int metaSize,
                Map<String, StreamInfo> streams) {
            this.raw = raw;
            this.peOff = peOff;
            this.optOff = optOff;
            this.ddOff = ddOff;
            this.numDataDirs = numDataDirs;
            this.secAlign = secAlign;
            this.fileAlign = fileAlign;
            this.sections = sections;
            this.textSecIndex = textSecIndex;
            this.cliOff = cliOff;
            this.metaRva = metaRva;
            this.metaOff = metaOff;
            this.metaSize = metaSize;
            this.streams = streams;
        }

        int rvaToOff(int rva) throws IOException {
            for (Section s : sections) {
                int span = Math.max(s.vSize, s.rawSize);
                if (rva >= s.vRva && rva < s.vRva + span) {
                    int off = s.rawPtr + (rva - s.vRva);
                    if (off >= 0 && off < raw.length) {
                        return off;
                    }
                }
            }
            throw new IOException("RVA out of PE section bounds: 0x" + Integer.toHexString(rva));
        }
    }

    static int inspect(byte[] dll) {
        if (dll == null || dll.length < 512) {
            return STATE_VANILLA;
        }
        try {
            ParsedPe pe = parsePe(dll);
            StreamInfo us = pe.streams.get("#US");
            if (us != null) {
                int start = pe.metaOff + us.relOff;
                int end = Math.min(dll.length, start + us.size);
                byte[] needle = MARKER_US.getBytes(StandardCharsets.UTF_16LE);
                if (indexOf(dll, start, end, needle) >= 0) {
                    return STATE_SPEED_MICRO;
                }
            }
            StreamInfo strings = pe.streams.get("#Strings");
            if (strings != null) {
                int start = pe.metaOff + strings.relOff;
                int end = Math.min(dll.length, start + strings.size);
                byte[] needle = FULL_XINGSHU_MARKER.getBytes(StandardCharsets.US_ASCII);
                if (indexOf(dll, start, end, needle) >= 0) {
                    return STATE_FULL_XINGSHU;
                }
            }
            return STATE_VANILLA;
        } catch (Exception ignored) {
            return STATE_VANILLA;
        }
    }

    static byte[] patch(byte[] vanillaDll) throws IOException {
        int state = inspect(vanillaDll);
        if (state == STATE_SPEED_MICRO) {
            return vanillaDll.clone();
        }
        if (state == STATE_FULL_XINGSHU) {
            throw new IOException("当前热更包已安装完整星枢框架，请先还原官方原版再启用纯加速引擎");
        }

        ParsedPe pe = parsePe(vanillaDll);
        ResolvedTokens tok = resolveTokens(pe);
        MethodBodyInfo origBody = parseMethodBody(pe, tok.gameStartOriginalRva);

        StreamInfo usInfo = pe.streams.get("#US");
        if (usInfo == null) {
            throw new IOException("缺少 #US 用户字符串堆");
        }
        int origUsOff = pe.metaOff + usInfo.relOff;
        if (origUsOff < 0 || origUsOff + usInfo.size > vanillaDll.length) {
            throw new IOException("#US 堆越界");
        }

        // Build extended #US stream: exact original #US bytes + our UTF-16LE user strings
        ByteArrayOutputStream newUs = new ByteArrayOutputStream(usInfo.size + 512);
        newUs.write(vanillaDll, origUsOff, usInfo.size);
        int usStrRelPath = appendUserString(newUs, RELATIVE_DLL_PATH);
        int usStrRre = appendUserString(newUs, "System.Reflection.RuntimeReflectionExtensions");
        int usStrGetRuntimeMethod = appendUserString(newUs, "GetRuntimeMethod");
        int usStrAssembly = appendUserString(newUs, "System.Reflection.Assembly");
        int usStrGetType = appendUserString(newUs, "GetType");
        int usStrString = appendUserString(newUs, "System.String");
        int usStrLoad = appendUserString(newUs, "Load");
        int usStrByteArray = appendUserString(newUs, "System.Byte[]");
        int usStrEntryType = appendUserString(newUs, ENTRY_TYPE_NAME);
        int usStrEntryMethod = appendUserString(newUs, ENTRY_METHOD_NAME);
        appendUserString(newUs, MARKER_US);
        while ((newUs.size() & 3) != 0) {
            newUs.write(0);
        }
        byte[] extendedUsBytes = newUs.toByteArray();
        if (extendedUsBytes.length > 0x00FFFFFF) {
            throw new IOException("扩展后的 #US 堆超出 24 位 Token 上限");
        }

        // Build the new Fat Method Body for Core.GameManager::GameStart()
        byte[] newMethodBody = buildPatchedGameStartBody(
                tok,
                origBody,
                usStrRelPath,
                usStrRre,
                usStrGetRuntimeMethod,
                usStrAssembly,
                usStrGetType,
                usStrString,
                usStrLoad,
                usStrByteArray,
                usStrEntryType,
                usStrEntryMethod);

        // Append [extended #US] + [4-byte aligned new GameStart Fat Method Body] into .text tail,
        // shifting subsequent tiny sections (.rsrc / .reloc) cleanly without moving any .text RVA.
        Section textSec = pe.sections.get(pe.textSecIndex);
        int appendRelInText = alignUp(Math.max(textSec.vSize, textSec.rawSize), 4);
        int newUsRva = textSec.vRva + appendRelInText;
        int newUsRelFromMeta = newUsRva - pe.metaRva;
        int newMetaSize = newUsRelFromMeta + extendedUsBytes.length;

        int methodRelInText = alignUp(appendRelInText + extendedUsBytes.length, 4);
        int newMethodRva = textSec.vRva + methodRelInText;

        int newTextVSize = methodRelInText + newMethodBody.length;
        int newTextRawSize = alignUp(newTextVSize, pe.fileAlign);
        int addedRawBytes = newTextRawSize - textSec.rawSize;
        if (addedRawBytes < 0) {
            throw new IOException("无效的 .text 扩展大小");
        }

        int oldNextSecRva = pe.textSecIndex + 1 < pe.sections.size()
                ? pe.sections.get(pe.textSecIndex + 1).vRva
                : alignUp(textSec.vRva + textSec.vSize, pe.secAlign);
        int newNextSecRva = alignUp(textSec.vRva + newTextVSize, pe.secAlign);
        int deltaRva = newNextSecRva - oldNextSecRva;
        if (deltaRva < 0) {
            deltaRva = 0;
        }

        int textTailOff = textSec.rawPtr + textSec.rawSize;
        byte[] out = new byte[vanillaDll.length + addedRawBytes];
        // 1. Copy everything up to end of original .text section verbatim (zero .text RVA changes)
        System.arraycopy(vanillaDll, 0, out, 0, textTailOff);
        // 2. Write extended #US and new GameStart Fat Method Body into the grown .text area
        System.arraycopy(extendedUsBytes, 0, out, textSec.rawPtr + appendRelInText, extendedUsBytes.length);
        System.arraycopy(newMethodBody, 0, out, textSec.rawPtr + methodRelInText, newMethodBody.length);
        // 3. Copy remaining sections (.rsrc, .reloc, etc.) shifted down by addedRawBytes
        int trailingLen = vanillaDll.length - textTailOff;
        if (trailingLen > 0) {
            System.arraycopy(vanillaDll, textTailOff, out, textTailOff + addedRawBytes, trailingLen);
        }

        // 4. Update .text section header (VirtualSize & SizeOfRawData)
        writeI32Le(out, textSec.headerOff + 8, newTextVSize);
        writeI32Le(out, textSec.headerOff + 16, newTextRawSize);
        // Update OptionalHeader.SizeOfCode
        writeI32Le(out, pe.optOff + 4, newTextRawSize);

        // 5. Shift subsequent section headers & adjust DataDirectories + .rsrc internal leaf RVAs
        int maxEndRva = alignUp(textSec.vRva + newTextVSize, pe.secAlign);
        for (int i = pe.textSecIndex + 1; i < pe.sections.size(); i++) {
            Section s = pe.sections.get(i);
            int shiftedRva = s.vRva + deltaRva;
            int shiftedRawPtr = s.rawPtr > 0 ? s.rawPtr + addedRawBytes : 0;
            writeI32Le(out, s.headerOff + 12, shiftedRva);
            writeI32Le(out, s.headerOff + 20, shiftedRawPtr);
            int secEndRva = alignUp(shiftedRva + Math.max(s.vSize, s.rawSize), pe.secAlign);
            if (secEndRva > maxEndRva) {
                maxEndRva = secEndRva;
            }
            if (".rsrc".equals(s.name) && deltaRva != 0 && shiftedRawPtr > 0 && s.rawSize > 0) {
                relocateResourceTree(out, shiftedRawPtr, s.rawSize, 0, s.vRva, s.vRva + Math.max(s.vSize, s.rawSize), deltaRva, 0);
            }
        }
        // Update OptionalHeader.SizeOfImage
        writeI32Le(out, pe.optOff + 56, maxEndRva);
        // Update any PE DataDirectory RVAs pointing into shifted sections (e.g. Resource & BaseReloc)
        for (int i = 0; i < pe.numDataDirs; i++) {
            int ddEntryOff = pe.ddOff + i * 8;
            int ddRva = u32Le(out, ddEntryOff);
            int ddSize = u32Le(out, ddEntryOff + 4);
            if (ddRva >= oldNextSecRva && ddSize > 0 && deltaRva != 0) {
                writeI32Le(out, ddEntryOff, ddRva + deltaRva);
            }
        }

        // 6. Update CLI Header Metadata.Size and #US stream header (Offset, Size)
        writeI32Le(out, pe.cliOff + 12, newMetaSize);
        writeI32Le(out, usInfo.headerOff, newUsRelFromMeta);
        writeI32Le(out, usInfo.headerOff + 4, extendedUsBytes.length);

        // 7. Point Core.GameManager::GameStart() MethodDef.RVA to our new Fat Method Body
        writeI32Le(out, tok.gameStartMethodDefRvaFileOff, newMethodRva);

        // Clear PE CheckSum (optional header + 64) since managed DLLs use 0
        writeI32Le(out, pe.optOff + 64, 0);
        return out;
    }

    private static byte[] buildPatchedGameStartBody(
            ResolvedTokens tok,
            MethodBodyInfo origBody,
            int usStrRelPath,
            int usStrRre,
            int usStrGetRuntimeMethod,
            int usStrAssembly,
            int usStrGetType,
            int usStrString,
            int usStrLoad,
            int usStrByteArray,
            int usStrEntryType,
            int usStrEntryMethod) {
        ByteArrayOutputStream il = new ByteArrayOutputStream(384);

        // 1. Check File.Exists(Path.Combine(Application.persistentDataPath, "xingshu/XingShu.SpeedMicro.dll"))
        emitCall(il, tok.mrGetPersistentDataPath);
        emitLdstr(il, usStrRelPath);
        emitCall(il, tok.mrPathCombine2);
        emitCall(il, tok.mrFileExists);
        int brfalsePos = il.size();
        il.write(0x39); // brfalse (4-byte rel)
        writeI32Le(il, 0);

        // 2. Push MethodInfo for Assembly.GetType(string) via RuntimeReflectionExtensions.GetRuntimeMethod
        emitResolveRuntimeMethod(il, tok, usStrRre, usStrGetRuntimeMethod, usStrAssembly, usStrGetType, usStrString);
        emitCastClass(il, tok.typeRefMethodBase);

        // 3. Push target Assembly = Assembly.Load(File.ReadAllBytes(path))
        emitResolveRuntimeMethod(il, tok, usStrRre, usStrGetRuntimeMethod, usStrAssembly, usStrLoad, usStrByteArray);
        emitCastClass(il, tok.typeRefMethodBase);
        il.write(0x14); // ldnull (static Assembly.Load)
        il.write(0x17); // ldc.i4.1
        emitNewArr(il, tok.typeRefObject);
        il.write(0x25); // dup
        il.write(0x16); // ldc.i4.0
        emitCall(il, tok.mrGetPersistentDataPath);
        emitLdstr(il, usStrRelPath);
        emitCall(il, tok.mrPathCombine2);
        emitCall(il, tok.mrFileReadAllBytes);
        il.write(0xA2); // stelem.ref
        emitCallVirt(il, tok.mrMethodBaseInvoke); // -> Assembly instance

        // 4. Invoke Assembly.GetType("XingShu.SpeedMicro.SpeedMicroBoot")
        il.write(0x17); // ldc.i4.1
        emitNewArr(il, tok.typeRefObject);
        il.write(0x25); // dup
        il.write(0x16); // ldc.i4.0
        emitLdstr(il, usStrEntryType);
        il.write(0xA2); // stelem.ref
        emitCallVirt(il, tok.mrMethodBaseInvoke); // -> Type(SpeedMicroBoot)

        // 5. Cast to Type, GetMethod("Install"), Invoke(null, null)
        emitCastClass(il, tok.typeRefType);
        emitLdstr(il, usStrEntryMethod);
        emitCallVirt(il, tok.mrTypeGetMethod1); // -> MethodInfo(Install)
        il.write(0x14); // ldnull
        il.write(0x14); // ldnull
        emitCallVirt(il, tok.mrMethodBaseInvoke); // -> null
        il.write(0x26); // pop

        int leaveTryPos = il.size();
        il.write(0xDD); // leave (4-byte rel) -> origCodeStart
        writeI32Le(il, 0);
        int tryEnd = il.size();

        // Catch (System.Exception) { pop; leave origCodeStart; }
        int catchStart = il.size();
        il.write(0x26); // pop exception
        int leaveCatchPos = il.size();
        il.write(0xDD); // leave (4-byte rel) -> origCodeStart
        writeI32Le(il, 0);
        int catchEnd = il.size();

        int bootstrapLen = il.size();
        byte[] bootstrapIl = il.toByteArray();
        // Patch relative branch offsets (relative to instruction end = opPos + 5)
        writeI32Le(bootstrapIl, brfalsePos + 1, leaveTryPos - (brfalsePos + 5));
        writeI32Le(bootstrapIl, leaveTryPos + 1, bootstrapLen - (leaveTryPos + 5));
        writeI32Le(bootstrapIl, leaveCatchPos + 1, bootstrapLen - (leaveCatchPos + 5));

        int totalCodeSize = bootstrapLen + origBody.code.length;
        int maxStack = Math.max(origBody.maxStack, 12);
        int flagsAndSize = (3 << 12) | 0x03 | 0x08 | (origBody.initLocals ? 0x10 : 0);

        ByteArrayOutputStream body = new ByteArrayOutputStream(12 + totalCodeSize + 64);
        writeU16Le(body, flagsAndSize);
        writeU16Le(body, maxStack);
        writeI32Le(body, totalCodeSize);
        writeI32Le(body, origBody.localVarSigTok);
        body.write(bootstrapIl, 0, bootstrapIl.length);
        body.write(origBody.code, 0, origBody.code.length);
        while ((body.size() & 3) != 0) {
            body.write(0);
        }

        // Fat EH table section
        int clauseCount = 1 + origBody.ehClauses.size();
        int ehSectionSize = 4 + 24 * clauseCount;
        body.write(0x41); // CorILMethod_Sect_EHTable | CorILMethod_Sect_FatFormat
        body.write(ehSectionSize & 0xFF);
        body.write((ehSectionSize >>> 8) & 0xFF);
        body.write((ehSectionSize >>> 16) & 0xFF);

        // Our bootstrap try/catch clause
        writeI32Le(body, 0); // COR_ILEXCEPTION_CLAUSE_NONE
        writeI32Le(body, 0);
        writeI32Le(body, tryEnd);
        writeI32Le(body, catchStart);
        writeI32Le(body, catchEnd - catchStart);
        writeI32Le(body, tok.typeRefException);

        // Preserve any existing EH clauses shifted by +bootstrapLen
        for (EhClause eh : origBody.ehClauses) {
            writeI32Le(body, eh.flags);
            writeI32Le(body, eh.tryOff + bootstrapLen);
            writeI32Le(body, eh.tryLen);
            writeI32Le(body, eh.handlerOff + bootstrapLen);
            writeI32Le(body, eh.handlerLen);
            int tokenOrFilter = (eh.flags == 1) ? (eh.classTokenOrFilter + bootstrapLen) : eh.classTokenOrFilter;
            writeI32Le(body, tokenOrFilter);
        }

        return body.toByteArray();
    }

    private static void emitResolveRuntimeMethod(
            ByteArrayOutputStream il,
            ResolvedTokens tok,
            int usStrRre,
            int usStrGetRuntimeMethod,
            int usStrTargetType,
            int usStrMethodName,
            int usStrParamType) {
        emitLdstr(il, usStrRre);
        emitCall(il, tok.mrTypeGetType1);
        emitLdstr(il, usStrGetRuntimeMethod);
        emitCallVirt(il, tok.mrTypeGetMethod1);
        il.write(0x14); // ldnull (static)
        il.write(0x19); // ldc.i4.3
        emitNewArr(il, tok.typeRefObject);

        // args[0] = Type.GetType(targetType)
        il.write(0x25);
        il.write(0x16);
        emitLdstr(il, usStrTargetType);
        emitCall(il, tok.mrTypeGetType1);
        il.write(0xA2);

        // args[1] = methodName
        il.write(0x25);
        il.write(0x17);
        emitLdstr(il, usStrMethodName);
        il.write(0xA2);

        // args[2] = new Type[] { Type.GetType(paramType) }
        il.write(0x25);
        il.write(0x18);
        il.write(0x17);
        emitNewArr(il, tok.typeRefType);
        il.write(0x25);
        il.write(0x16);
        emitLdstr(il, usStrParamType);
        emitCall(il, tok.mrTypeGetType1);
        il.write(0xA2);
        il.write(0xA2);

        emitCallVirt(il, tok.mrMethodBaseInvoke);
    }

    private static void emitCall(ByteArrayOutputStream il, int token) {
        il.write(0x28);
        writeI32Le(il, token);
    }

    private static void emitCallVirt(ByteArrayOutputStream il, int token) {
        il.write(0x6F);
        writeI32Le(il, token);
    }

    private static void emitLdstr(ByteArrayOutputStream il, int usOffset) {
        il.write(0x72);
        writeI32Le(il, 0x70000000 | (usOffset & 0x00FFFFFF));
    }

    private static void emitCastClass(ByteArrayOutputStream il, int typeToken) {
        il.write(0x74);
        writeI32Le(il, typeToken);
    }

    private static void emitNewArr(ByteArrayOutputStream il, int typeToken) {
        il.write(0x8D);
        writeI32Le(il, typeToken);
    }

    private static int appendUserString(ByteArrayOutputStream us, String value) {
        int offset = us.size();
        byte[] utf16 = value.getBytes(StandardCharsets.UTF_16LE);
        int byteLen = utf16.length + 1;
        writeCompressedUInt(us, byteLen);
        us.write(utf16, 0, utf16.length);
        boolean special = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c > 0x7F || c == 0x01 || c == 0x02 || c == 0x03 || c == 0x04 || c == 0x05
                    || c == 0x06 || c == 0x07 || c == 0x08 || c == 0x0E || c == 0x0F
                    || c == 0x10 || c == 0x11 || c == 0x12 || c == 0x13 || c == 0x14
                    || c == 0x15 || c == 0x16 || c == 0x17 || c == 0x18 || c == 0x19
                    || c == 0x1A || c == 0x1B || c == 0x1C || c == 0x1D || c == 0x1E
                    || c == 0x1F || c == 0x27 || c == 0x2D || c == 0x7F) {
                special = true;
                break;
            }
        }
        us.write(special ? 1 : 0);
        return offset;
    }

    private static void writeCompressedUInt(ByteArrayOutputStream out, int val) {
        if (val <= 0x7F) {
            out.write(val);
        } else if (val <= 0x3FFF) {
            out.write(0x80 | ((val >>> 8) & 0x3F));
            out.write(val & 0xFF);
        } else {
            out.write(0xC0 | ((val >>> 24) & 0x1F));
            out.write((val >>> 16) & 0xFF);
            out.write((val >>> 8) & 0xFF);
            out.write(val & 0xFF);
        }
    }

    private static ParsedPe parsePe(byte[] raw) throws IOException {
        if (raw.length < 0x100 || raw[0] != 'M' || raw[1] != 'Z') {
            throw new IOException("不是有效的 PE/DLL 文件");
        }
        int peOff = u32Le(raw, 0x3C);
        if (peOff < 0 || peOff + 24 > raw.length
                || raw[peOff] != 'P' || raw[peOff + 1] != 'E' || raw[peOff + 2] != 0 || raw[peOff + 3] != 0) {
            throw new IOException("PE 签名无效");
        }
        int numSections = u16Le(raw, peOff + 6);
        int optSize = u16Le(raw, peOff + 20);
        int optOff = peOff + 24;
        int magic = u16Le(raw, optOff);
        if (magic != 0x10B && magic != 0x20B) {
            throw new IOException("不支持的 PE OptionalHeader 格式: 0x" + Integer.toHexString(magic));
        }
        int secAlign = u32Le(raw, optOff + 32);
        int fileAlign = u32Le(raw, optOff + 36);
        int numDataDirs = u32Le(raw, optOff + (magic == 0x10B ? 92 : 108));
        int ddOff = optOff + (magic == 0x10B ? 96 : 112);
        if (numDataDirs < 15) {
            throw new IOException("PE 缺少 CLR DataDirectory");
        }
        int cliRva = u32Le(raw, ddOff + 14 * 8);
        int cliSize = u32Le(raw, ddOff + 14 * 8 + 4);
        if (cliRva == 0 || cliSize < 0x48) {
            throw new IOException("不是有效的 .NET 托管程序集");
        }

        int secTableOff = optOff + optSize;
        List<Section> sections = new ArrayList<>(numSections);
        int textIdx = -1;
        for (int i = 0; i < numSections; i++) {
            int o = secTableOff + i * 40;
            if (o + 40 > raw.length) {
                throw new IOException("PE 节表截断");
            }
            int nameEnd = o;
            while (nameEnd < o + 8 && raw[nameEnd] != 0) {
                nameEnd++;
            }
            String name = new String(raw, o, nameEnd - o, StandardCharsets.US_ASCII);
            int vSize = u32Le(raw, o + 8);
            int vRva = u32Le(raw, o + 12);
            int rawSize = u32Le(raw, o + 16);
            int rawPtr = u32Le(raw, o + 20);
            int chars = u32Le(raw, o + 36);
            sections.add(new Section(o, name, vSize, vRva, rawSize, rawPtr, chars));
            if (cliRva >= vRva && cliRva < vRva + Math.max(vSize, rawSize)) {
                textIdx = i;
            }
        }
        if (textIdx < 0) {
            throw new IOException("无法定位 CLR 所在节");
        }

        Section cliSec = sections.get(textIdx);
        int cliOff = cliSec.rawPtr + (cliRva - cliSec.vRva);
        int metaRva = u32Le(raw, cliOff + 8);
        int metaSize = u32Le(raw, cliOff + 12);
        if (metaRva < cliSec.vRva || metaRva >= cliSec.vRva + Math.max(cliSec.vSize, cliSec.rawSize)) {
            throw new IOException("CLI 元数据未位于主代码节内");
        }
        int metaOff = cliSec.rawPtr + (metaRva - cliSec.vRva);
        if (metaOff + 16 > raw.length || u32Le(raw, metaOff) != 0x424A5342) {
            throw new IOException("BSJB 元数据签名无效");
        }
        int verLen = u32Le(raw, metaOff + 12);
        int pos = alignUp(metaOff + 16 + verLen, 4);
        int streamCount = u16Le(raw, pos + 2);
        pos += 4;
        Map<String, StreamInfo> streams = new HashMap<>();
        for (int i = 0; i < streamCount; i++) {
            int hdrOff = pos;
            int relOff = u32Le(raw, pos);
            int sz = u32Le(raw, pos + 4);
            pos += 8;
            int nameStart = pos;
            while (pos < raw.length && raw[pos] != 0) {
                pos++;
            }
            String sname = new String(raw, nameStart, pos - nameStart, StandardCharsets.US_ASCII);
            pos = alignUp(pos + 1, 4);
            streams.put(sname, new StreamInfo(hdrOff, relOff, sz, sname));
        }

        return new ParsedPe(raw, peOff, optOff, ddOff, numDataDirs, secAlign, fileAlign,
                sections, textIdx, cliOff, metaRva, metaOff, metaSize, streams);
    }

    private static ResolvedTokens resolveTokens(ParsedPe pe) throws IOException {
        StreamInfo tilde = pe.streams.get("#~");
        StreamInfo strings = pe.streams.get("#Strings");
        StreamInfo blob = pe.streams.get("#Blob");
        if (tilde == null || strings == null || blob == null) {
            throw new IOException("程序集缺少必要的元数据流 (#~ / #Strings / #Blob)");
        }
        byte[] raw = pe.raw;
        int tOff = pe.metaOff + tilde.relOff;
        int strBase = pe.metaOff + strings.relOff;
        int blobBase = pe.metaOff + blob.relOff;

        int heapSizes = raw[tOff + 6] & 0xFF;
        int strIdxSize = (heapSizes & 1) != 0 ? 4 : 2;
        int guidIdxSize = (heapSizes & 2) != 0 ? 4 : 2;
        int blobIdxSize = (heapSizes & 4) != 0 ? 4 : 2;
        long validMask = u64Le(raw, tOff + 8);

        int[] rowCounts = new int[64];
        int pos = tOff + 24;
        for (int i = 0; i < 64; i++) {
            if (((validMask >>> i) & 1L) != 0L) {
                rowCounts[i] = u32Le(raw, pos);
                pos += 4;
            }
        }

        int resScopeSize = codedIdxSize(2, rowCounts, 0x00, 0x1A, 0x23, 0x01);
        int typeDefOrRefSize = codedIdxSize(2, rowCounts, 0x02, 0x01, 0x1B);
        int memberRefParentSize = codedIdxSize(3, rowCounts, 0x02, 0x01, 0x1A, 0x06, 0x1B);
        int fieldIdxSize = simpleIdxSize(rowCounts[0x04]);
        int methodIdxSize = simpleIdxSize(rowCounts[0x06]);
        int paramIdxSize = simpleIdxSize(rowCounts[0x08]);
        int typeDefIdxSize = simpleIdxSize(rowCounts[0x02]);

        int[] tableOffs = new int[11];
        int[] rowWidths = new int[11];
        rowWidths[0x00] = 2 + strIdxSize + guidIdxSize * 3;
        rowWidths[0x01] = resScopeSize + strIdxSize * 2;
        rowWidths[0x02] = 4 + strIdxSize * 2 + typeDefOrRefSize + fieldIdxSize + methodIdxSize;
        rowWidths[0x03] = fieldIdxSize;
        rowWidths[0x04] = 2 + strIdxSize + blobIdxSize;
        rowWidths[0x05] = methodIdxSize;
        rowWidths[0x06] = 4 + 2 + 2 + strIdxSize + blobIdxSize + paramIdxSize;
        rowWidths[0x07] = paramIdxSize;
        rowWidths[0x08] = 2 + 2 + strIdxSize;
        rowWidths[0x09] = typeDefIdxSize + typeDefOrRefSize;
        rowWidths[0x0A] = memberRefParentSize + strIdxSize + blobIdxSize;

        for (int t = 0; t <= 0x0A; t++) {
            tableOffs[t] = pos;
            pos += rowCounts[t] * rowWidths[t];
        }

        ResolvedTokens tok = new ResolvedTokens();

        // 1. Parse TypeRef (0x01)
        int typeRefCount = rowCounts[0x01];
        String[] typeRefNs = new String[typeRefCount + 1];
        String[] typeRefName = new String[typeRefCount + 1];
        for (int row = 1; row <= typeRefCount; row++) {
            int o = tableOffs[0x01] + (row - 1) * rowWidths[0x01];
            int nameIdx = readIdx(raw, o + resScopeSize, strIdxSize);
            int nsIdx = readIdx(raw, o + resScopeSize + strIdxSize, strIdxSize);
            String ns = readCString(raw, strBase + nsIdx);
            String nm = readCString(raw, strBase + nameIdx);
            typeRefNs[row] = ns;
            typeRefName[row] = nm;
            int token = 0x01000000 | row;
            if ("System".equals(ns)) {
                if ("Object".equals(nm)) tok.typeRefObject = token;
                else if ("Type".equals(nm)) tok.typeRefType = token;
                else if ("Exception".equals(nm)) tok.typeRefException = token;
            } else if ("System.Reflection".equals(ns) && "MethodBase".equals(nm)) {
                tok.typeRefMethodBase = token;
            }
        }

        // 2. Parse MemberRef (0x0A)
        int memberRefCount = rowCounts[0x0A];
        for (int row = 1; row <= memberRefCount; row++) {
            int o = tableOffs[0x0A] + (row - 1) * rowWidths[0x0A];
            int parentCoded = readIdx(raw, o, memberRefParentSize);
            if ((parentCoded & 7) != 1) continue; // Only TypeRef parents
            int trRow = parentCoded >>> 3;
            if (trRow <= 0 || trRow > typeRefCount) continue;
            String cNs = typeRefNs[trRow];
            String cNm = typeRefName[trRow];
            int nameIdx = readIdx(raw, o + memberRefParentSize, strIdxSize);
            int sigIdx = readIdx(raw, o + memberRefParentSize + strIdxSize, blobIdxSize);
            String mNm = readCString(raw, strBase + nameIdx);
            byte[] sig = readBlob(raw, blobBase + sigIdx);
            int token = 0x0A000000 | row;

            if ("UnityEngine".equals(cNs) && "Application".equals(cNm) && "get_persistentDataPath".equals(mNm)
                    && sig.length == 3 && sig[0] == 0x00 && sig[1] == 0x00 && sig[2] == 0x0E) {
                tok.mrGetPersistentDataPath = token;
            } else if ("System.IO".equals(cNs) && "Path".equals(cNm) && "Combine".equals(mNm)
                    && sig.length == 5 && sig[0] == 0x00 && sig[1] == 0x02
                    && sig[2] == 0x0E && sig[3] == 0x0E && sig[4] == 0x0E) {
                tok.mrPathCombine2 = token;
            } else if ("System.IO".equals(cNs) && "File".equals(cNm) && "Exists".equals(mNm)
                    && sig.length == 4 && sig[0] == 0x00 && sig[1] == 0x01
                    && sig[2] == 0x02 && sig[3] == 0x0E) {
                tok.mrFileExists = token;
            } else if ("System.IO".equals(cNs) && "File".equals(cNm) && "ReadAllBytes".equals(mNm)
                    && sig.length == 5 && sig[0] == 0x00 && sig[1] == 0x01
                    && sig[2] == 0x1D && sig[3] == 0x05 && sig[4] == 0x0E) {
                tok.mrFileReadAllBytes = token;
            } else if ("System".equals(cNs) && "Type".equals(cNm) && "GetType".equals(mNm)
                    && sig.length >= 4 && sig[0] == 0x00 && sig[1] == 0x01
                    && sig[2] == 0x12 && sig[sig.length - 1] == 0x0E) {
                tok.mrTypeGetType1 = token;
            } else if ("System".equals(cNs) && "Type".equals(cNm) && "GetMethod".equals(mNm)
                    && sig.length >= 4 && sig[0] == 0x20 && sig[1] == 0x01
                    && sig[2] == 0x12 && sig[sig.length - 1] == 0x0E) {
                tok.mrTypeGetMethod1 = token;
            } else if ("System.Reflection".equals(cNs) && "MethodBase".equals(cNm) && "Invoke".equals(mNm)
                    && sig.length == 6 && sig[0] == 0x20 && sig[1] == 0x02
                    && sig[2] == 0x1C && sig[3] == 0x1C && sig[4] == 0x1D && sig[5] == 0x1C) {
                tok.mrMethodBaseInvoke = token;
                if (tok.typeRefMethodBase == 0) {
                    tok.typeRefMethodBase = 0x01000000 | trRow;
                }
            }
        }

        // 3. Locate Core.GameManager::GameStart() in TypeDef (0x02) + MethodDef (0x06)
        int typeDefCount = rowCounts[0x02];
        int methodDefCount = rowCounts[0x06];
        for (int row = 1; row <= typeDefCount; row++) {
            int o = tableOffs[0x02] + (row - 1) * rowWidths[0x02];
            int nameIdx = readIdx(raw, o + 4, strIdxSize);
            int nsIdx = readIdx(raw, o + 4 + strIdxSize, strIdxSize);
            String ns = readCString(raw, strBase + nsIdx);
            String nm = readCString(raw, strBase + nameIdx);
            if (!"Core".equals(ns) || !"GameManager".equals(nm)) {
                continue;
            }
            int mListOff = 4 + strIdxSize * 2 + typeDefOrRefSize + fieldIdxSize;
            int startMethod = readIdx(raw, o + mListOff, methodIdxSize);
            int endMethod = (row < typeDefCount)
                    ? readIdx(raw, tableOffs[0x02] + row * rowWidths[0x02] + mListOff, methodIdxSize)
                    : methodDefCount + 1;
            for (int mRow = startMethod; mRow < endMethod && mRow <= methodDefCount; mRow++) {
                int mo = tableOffs[0x06] + (mRow - 1) * rowWidths[0x06];
                int mNameIdx = readIdx(raw, mo + 8, strIdxSize);
                if (!"GameStart".equals(readCString(raw, strBase + mNameIdx))) {
                    continue;
                }
                int mSigIdx = readIdx(raw, mo + 8 + strIdxSize, blobIdxSize);
                byte[] sig = readBlob(raw, blobBase + mSigIdx);
                // static void GameStart() -> [0x00, 0x00, 0x01]
                if (sig.length == 3 && sig[0] == 0x00 && sig[1] == 0x00 && sig[2] == 0x01) {
                    tok.gameStartMethodDefRvaFileOff = mo;
                    tok.gameStartOriginalRva = u32Le(raw, mo);
                    break;
                }
            }
            break;
        }

        if (tok.gameStartMethodDefRvaFileOff == 0 || tok.gameStartOriginalRva == 0) {
            throw new IOException("未能定位 Core.GameManager::GameStart() 入口方法");
        }
        if (tok.typeRefObject == 0 || tok.typeRefType == 0 || tok.typeRefException == 0 || tok.typeRefMethodBase == 0) {
            throw new IOException("程序集缺少基础系统 TypeRef 引用");
        }
        if (tok.mrGetPersistentDataPath == 0 || tok.mrPathCombine2 == 0 || tok.mrFileExists == 0
                || tok.mrFileReadAllBytes == 0 || tok.mrTypeGetType1 == 0
                || tok.mrTypeGetMethod1 == 0 || tok.mrMethodBaseInvoke == 0) {
            throw new IOException("程序集缺少自动适配所需的标准 MemberRef 引用");
        }
        return tok;
    }

    private static MethodBodyInfo parseMethodBody(ParsedPe pe, int rva) throws IOException {
        byte[] raw = pe.raw;
        int off = pe.rvaToOff(rva);
        int b0 = raw[off] & 0xFF;
        int format = b0 & 0x03;
        if (format == 0x02) {
            int codeSize = b0 >>> 2;
            byte[] code = Arrays.copyOfRange(raw, off + 1, off + 1 + codeSize);
            return new MethodBodyInfo(code, 8, false, 0, new ArrayList<EhClause>());
        }
        if (format == 0x03) {
            int flagsAndSize = u16Le(raw, off);
            int headerDwords = (flagsAndSize >>> 12) & 0x0F;
            int headerBytes = headerDwords * 4;
            boolean moreSects = (flagsAndSize & 0x08) != 0;
            boolean initLocals = (flagsAndSize & 0x10) != 0;
            int maxStack = u16Le(raw, off + 2);
            int codeSize = u32Le(raw, off + 4);
            int localVarSigTok = u32Le(raw, off + 8);
            byte[] code = Arrays.copyOfRange(raw, off + headerBytes, off + headerBytes + codeSize);
            List<EhClause> clauses = new ArrayList<>();
            if (moreSects) {
                int sOff = alignUp(off + headerBytes + codeSize, 4);
                while (sOff < raw.length) {
                    int kind = raw[sOff] & 0xFF;
                    boolean fatSect = (kind & 0x40) != 0;
                    boolean hasMore = (kind & 0x80) != 0;
                    int dataSize;
                    if (fatSect) {
                        dataSize = (raw[sOff + 1] & 0xFF) | ((raw[sOff + 2] & 0xFF) << 8) | ((raw[sOff + 3] & 0xFF) << 16);
                        if ((kind & 0x3F) == 0x01) {
                            int n = (dataSize - 4) / 24;
                            for (int i = 0; i < n; i++) {
                                int co = sOff + 4 + i * 24;
                                clauses.add(new EhClause(
                                        u32Le(raw, co),
                                        u32Le(raw, co + 4),
                                        u32Le(raw, co + 8),
                                        u32Le(raw, co + 12),
                                        u32Le(raw, co + 16),
                                        u32Le(raw, co + 20)));
                            }
                        }
                    } else {
                        dataSize = raw[sOff + 1] & 0xFF;
                        if ((kind & 0x3F) == 0x01) {
                            int n = (dataSize - 4) / 12;
                            for (int i = 0; i < n; i++) {
                                int co = sOff + 4 + i * 12;
                                clauses.add(new EhClause(
                                        u16Le(raw, co),
                                        u16Le(raw, co + 2),
                                        raw[co + 4] & 0xFF,
                                        u16Le(raw, co + 5),
                                        raw[co + 7] & 0xFF,
                                        u32Le(raw, co + 8)));
                            }
                        }
                    }
                    if (!hasMore || dataSize <= 0) break;
                    sOff = alignUp(sOff + dataSize, 4);
                }
            }
            return new MethodBodyInfo(code, maxStack, initLocals, localVarSigTok, clauses);
        }
        throw new IOException("不支持的 IL 方法体头格式: 0x" + Integer.toHexString(b0));
    }

    private static void relocateResourceTree(
            byte[] buf,
            int rsrcBase,
            int rsrcSize,
            int dirRelOff,
            int oldStartRva,
            int oldEndRva,
            int deltaRva,
            int depth) {
        if (depth > 8 || dirRelOff < 0 || dirRelOff + 16 > rsrcSize) {
            return;
        }
        int dirOff = rsrcBase + dirRelOff;
        int nNamed = u16Le(buf, dirOff + 12);
        int nId = u16Le(buf, dirOff + 14);
        int total = nNamed + nId;
        for (int i = 0; i < total; i++) {
            int entryOff = dirOff + 16 + i * 8;
            if (entryOff + 8 > rsrcBase + rsrcSize) break;
            int dataOrSub = u32Le(buf, entryOff + 4);
            if ((dataOrSub & 0x80000000) != 0) {
                relocateResourceTree(buf, rsrcBase, rsrcSize, dataOrSub & 0x7FFFFFFF,
                        oldStartRva, oldEndRva, deltaRva, depth + 1);
            } else if (dataOrSub >= 0 && dataOrSub + 16 <= rsrcSize) {
                int leafOff = rsrcBase + dataOrSub;
                int dataRva = u32Le(buf, leafOff);
                if (dataRva >= oldStartRva && dataRva < oldEndRva) {
                    writeI32Le(buf, leafOff, dataRva + deltaRva);
                }
            }
        }
    }

    private static int simpleIdxSize(int rows) {
        return rows < 65536 ? 2 : 4;
    }

    private static int codedIdxSize(int tagBits, int[] rowCounts, int... tables) {
        int max = 0;
        for (int t : tables) {
            if (t >= 0 && t < rowCounts.length && rowCounts[t] > max) {
                max = rowCounts[t];
            }
        }
        return max < (1 << (16 - tagBits)) ? 2 : 4;
    }

    private static int readIdx(byte[] raw, int off, int size) {
        return size == 4 ? u32Le(raw, off) : u16Le(raw, off);
    }

    private static String readCString(byte[] raw, int off) {
        if (off < 0 || off >= raw.length) return "";
        int end = off;
        while (end < raw.length && raw[end] != 0) {
            end++;
        }
        return new String(raw, off, end - off, StandardCharsets.UTF_8);
    }

    private static byte[] readBlob(byte[] raw, int off) {
        if (off < 0 || off >= raw.length) return new byte[0];
        int b0 = raw[off] & 0xFF;
        int len;
        int hdr;
        if ((b0 & 0x80) == 0) {
            len = b0;
            hdr = 1;
        } else if ((b0 & 0xC0) == 0x80 && off + 1 < raw.length) {
            len = ((b0 & 0x3F) << 8) | (raw[off + 1] & 0xFF);
            hdr = 2;
        } else if (off + 3 < raw.length) {
            len = ((b0 & 0x1F) << 24)
                    | ((raw[off + 1] & 0xFF) << 16)
                    | ((raw[off + 2] & 0xFF) << 8)
                    | (raw[off + 3] & 0xFF);
            hdr = 4;
        } else {
            return new byte[0];
        }
        int start = off + hdr;
        int end = Math.min(raw.length, start + len);
        return start < end ? Arrays.copyOfRange(raw, start, end) : new byte[0];
    }

    private static int indexOf(byte[] hay, int from, int to, byte[] needle) {
        if (needle.length == 0) return from;
        int limit = to - needle.length;
        outer:
        for (int i = from; i <= limit; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static int alignUp(int value, int align) {
        if (align <= 1) return value;
        int rem = value % align;
        return rem == 0 ? value : value + (align - rem);
    }

    private static int u16Le(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }

    private static int u32Le(byte[] b, int o) {
        return (b[o] & 0xFF)
                | ((b[o + 1] & 0xFF) << 8)
                | ((b[o + 2] & 0xFF) << 16)
                | ((b[o + 3] & 0xFF) << 24);
    }

    private static long u64Le(byte[] b, int o) {
        return (u32Le(b, o) & 0xFFFFFFFFL) | ((u32Le(b, o + 4) & 0xFFFFFFFFL) << 32);
    }

    private static void writeU16Le(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
    }

    private static void writeI32Le(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 24) & 0xFF);
    }

    private static void writeI32Le(byte[] b, int o, int v) {
        b[o] = (byte) (v & 0xFF);
        b[o + 1] = (byte) ((v >>> 8) & 0xFF);
        b[o + 2] = (byte) ((v >>> 16) & 0xFF);
        b[o + 3] = (byte) ((v >>> 24) & 0xFF);
    }
}
