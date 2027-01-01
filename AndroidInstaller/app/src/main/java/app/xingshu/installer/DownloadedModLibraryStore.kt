package app.xingshu.installer

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Persistent local library of downloaded Workshop & imported external mod archives.
 *
 * Keeps metadata for archives cached in `filesDir/payload-cache/<sha256>.bin` so users can:
 * 1. Toggle community/local mods ON/OFF per game channel just like official modules without re-downloading.
 * 2. Switch between different official game channels (TapTap / Bilibili / Xiaomi / vivo / OPPO / 4399)
 *    and enable previously downloaded mods instantly from local cache.
 */
data class CachedModEntry(
    val id: String,
    val name: String,
    val version: String,
    val versionId: String = "",
    val sha256: String,
    val sizeBytes: Long = 0L,
    val installKind: String = "",
    val fileName: String = "",
    val downloadUrl: String = "",
    val source: String = "workshop",
    val declaredCount: Int = 0,
    val modImgCount: Int = 0,
    val bundleCount: Int = 0,
    val pluginCount: Int = 0,
    val savedAt: Long = 0L,
) {
    fun isXspkgModule(): Boolean = installKind.equals("xspkg", ignoreCase = true)
    fun isBundleMod(): Boolean = installKind.equals("bundle_mod", ignoreCase = true) || bundleCount > 0
    fun isPluginMod(): Boolean = installKind.equals("plugin_mod", ignoreCase = true) || pluginCount > 0
    fun isSkinPack(): Boolean = installKind.equals("skin_pack", ignoreCase = true)
}

/**
 * Unified view model combining active installed mods in the current game channel and
 * cached mods in the shared local library.
 */
data class ManagedExternalMod(
    val id: String,
    val name: String,
    val version: String,
    val versionId: String = "",
    val sha256: String,
    val sizeBytes: Long = 0L,
    val installKind: String = "",
    val fileName: String = "",
    val downloadUrl: String = "",
    val source: String = "workshop",
    val declaredCount: Int = 0,
    val presentCount: Int = 0,
    val modImgCount: Int = 0,
    val bundleCount: Int = 0,
    val pluginCount: Int = 0,
    val enabledInCurrentChannel: Boolean = false,
    val hasLocalCache: Boolean = false,
    val savedAt: Long = 0L,
) {
    fun isXspkgModule(): Boolean = installKind.equals("xspkg", ignoreCase = true)
    fun isBundleMod(): Boolean = installKind.equals("bundle_mod", ignoreCase = true) || bundleCount > 0
    fun isPluginMod(): Boolean = installKind.equals("plugin_mod", ignoreCase = true) || pluginCount > 0
    fun isSkinPack(): Boolean = installKind.equals("skin_pack", ignoreCase = true)

    fun typeSummary(): String = when {
        isPluginMod() -> "社区 C# 插件"
        isSkinPack() -> if (declaredCount > 0) "精细皮肤包 ($declaredCount 项)" else "精细皮肤包"
        isBundleMod() -> if (bundleCount > 0) "模型/资源包 ($bundleCount)" else "模型/资源包"
        else -> if (modImgCount > 0) "卡面/贴图包 ($modImgCount 张)" else "卡面/贴图包"
    }
}

internal object DownloadedModLibraryStore {
    private const val FILE_NAME = "downloaded_mods_library.json"
    private const val MAX_FILE_BYTES = 2 * 1024 * 1024

    fun storeFile(filesDir: File): File = File(filesDir, FILE_NAME)

    fun load(file: File): List<CachedModEntry> {
        if (!file.isFile || file.length() <= 0L || file.length() > MAX_FILE_BYTES) {
            return emptyList()
        }
        return try {
            val text = file.readText(StandardCharsets.UTF_8)
            val root = MiniJson.parseObject(text)
            val rawItems = root["items"] as? List<*> ?: return emptyList()
            val out = mutableListOf<CachedModEntry>()
            val seenIds = LinkedHashSet<String>()
            for (obj in rawItems) {
                @Suppress("UNCHECKED_CAST")
                val m = obj as? Map<String, Any?> ?: continue
                val id = MiniJson.stringField(m, "id").trim()
                val sha = MiniJson.stringField(m, "sha256").trim().lowercase(Locale.ROOT)
                if (!AndroidWorkshopClient.isSafeModId(id) || !PayloadDownloadManager.isValidSha256(sha)) {
                    continue
                }
                val key = id.lowercase(Locale.ROOT)
                if (!seenIds.add(key)) continue
                val kind = MiniJson.stringField(m, "installKind").trim()
                if (kind.equals("xspkg", ignoreCase = true)) continue
                out.add(
                    CachedModEntry(
                        id = id,
                        name = MiniJson.stringField(m, "name").trim().ifEmpty { id },
                        version = MiniJson.stringField(m, "version").trim(),
                        versionId = MiniJson.stringField(m, "versionId").trim(),
                        sha256 = sha,
                        sizeBytes = MiniJson.longField(m, "sizeBytes", 0L).coerceAtLeast(0L),
                        installKind = kind,
                        fileName = MiniJson.stringField(m, "fileName").trim(),
                        downloadUrl = MiniJson.stringField(m, "downloadUrl").trim(),
                        source = MiniJson.stringField(m, "source").trim().ifEmpty { "workshop" },
                        declaredCount = MiniJson.longField(m, "declaredCount", 0L).toInt().coerceAtLeast(0),
                        modImgCount = MiniJson.longField(m, "modImgCount", 0L).toInt().coerceAtLeast(0),
                        bundleCount = MiniJson.longField(m, "bundleCount", 0L).toInt().coerceAtLeast(0),
                        pluginCount = MiniJson.longField(m, "pluginCount", 0L).toInt().coerceAtLeast(0),
                        savedAt = MiniJson.longField(m, "savedAt", 0L).coerceAtLeast(0L),
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(file: File, entries: List<CachedModEntry>) {
        try {
            file.parentFile?.mkdirs()
            val serialized = entries.map { e ->
                linkedMapOf<String, Any>(
                    "id" to e.id,
                    "name" to e.name,
                    "version" to e.version,
                    "versionId" to e.versionId,
                    "sha256" to e.sha256.lowercase(Locale.ROOT),
                    "sizeBytes" to e.sizeBytes,
                    "installKind" to e.installKind,
                    "fileName" to e.fileName,
                    "downloadUrl" to e.downloadUrl,
                    "source" to e.source,
                    "declaredCount" to e.declaredCount,
                    "modImgCount" to e.modImgCount,
                    "bundleCount" to e.bundleCount,
                    "pluginCount" to e.pluginCount,
                    "savedAt" to e.savedAt,
                )
            }
            val payload = MiniJson.stringify(
                linkedMapOf(
                    "schemaVersion" to 1,
                    "items" to serialized,
                )
            )
            val tmp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(tmp).use { out ->
                out.write(payload.toByteArray(StandardCharsets.UTF_8))
                out.flush()
                try { out.fd.sync() } catch (_: Exception) { }
            }
            if (file.exists() && !tmp.renameTo(file)) {
                file.delete()
                if (!tmp.renameTo(file)) {
                    file.writeText(payload, StandardCharsets.UTF_8)
                    tmp.delete()
                }
            } else if (!file.exists() && !tmp.renameTo(file)) {
                file.writeText(payload, StandardCharsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun upsert(existing: List<CachedModEntry>, entry: CachedModEntry): List<CachedModEntry> {
        val normSha = entry.sha256.trim().lowercase(Locale.ROOT)
        if (!AndroidWorkshopClient.isSafeModId(entry.id) || !PayloadDownloadManager.isValidSha256(normSha)) {
            return existing
        }
        val clean = entry.copy(
            sha256 = normSha,
            name = entry.name.ifBlank { entry.id },
            savedAt = if (entry.savedAt > 0L) entry.savedAt else System.currentTimeMillis(),
        )
        val filtered = existing.filterNot { it.id.equals(clean.id, ignoreCase = true) }
        return listOf(clean) + filtered
    }

    fun remove(existing: List<CachedModEntry>, modId: String): List<CachedModEntry> {
        return existing.filterNot { it.id.equals(modId, ignoreCase = true) }
    }

    fun protectedSha256s(entries: List<CachedModEntry>): Set<String> {
        return entries.mapNotNullTo(LinkedHashSet()) { e ->
            val h = e.sha256.trim().lowercase(Locale.ROOT)
            if (PayloadDownloadManager.isValidSha256(h)) h else null
        }
    }

    fun mergeForDisplay(
        installedInChannel: List<InstalledModEntry>,
        library: List<CachedModEntry>,
        hasCachedArchive: (String, Long) -> Boolean,
    ): List<ManagedExternalMod> {
        val libById = LinkedHashMap<String, CachedModEntry>()
        for (c in library) {
            if (!c.isXspkgModule()) {
                libById[c.id.lowercase(Locale.ROOT)] = c
            }
        }
        val out = mutableListOf<ManagedExternalMod>()
        val seen = LinkedHashSet<String>()

        for (inst in installedInChannel) {
            if (inst.isXspkgModule()) continue
            val key = inst.id.lowercase(Locale.ROOT)
            seen.add(key)
            val lib = libById[key]
            val sha = inst.sha256.ifBlank { lib?.sha256.orEmpty() }.lowercase(Locale.ROOT)
            val size = lib?.sizeBytes ?: 0L
            val cached = sha.isNotEmpty() && hasCachedArchive(sha, size)
            out.add(
                ManagedExternalMod(
                    id = inst.id,
                    name = inst.name.ifBlank { lib?.name.orEmpty().ifBlank { inst.id } },
                    version = inst.version.ifBlank { lib?.version.orEmpty() },
                    versionId = lib?.versionId.orEmpty(),
                    sha256 = sha,
                    sizeBytes = size,
                    installKind = inst.installKind.ifBlank { lib?.installKind.orEmpty() },
                    fileName = lib?.fileName.orEmpty(),
                    downloadUrl = lib?.downloadUrl.orEmpty(),
                    source = lib?.source ?: "workshop",
                    declaredCount = if (inst.declaredCount > 0) inst.declaredCount else (lib?.declaredCount ?: 0),
                    presentCount = inst.presentCount,
                    modImgCount = if (inst.modImgCount > 0) inst.modImgCount else (lib?.modImgCount ?: 0),
                    bundleCount = if (inst.bundleCount > 0) inst.bundleCount else (lib?.bundleCount ?: 0),
                    pluginCount = if (inst.pluginCount > 0) inst.pluginCount else (lib?.pluginCount ?: 0),
                    enabledInCurrentChannel = true,
                    hasLocalCache = cached,
                    savedAt = lib?.savedAt ?: 0L,
                )
            )
        }

        for (lib in library) {
            if (lib.isXspkgModule()) continue
            val key = lib.id.lowercase(Locale.ROOT)
            if (!seen.add(key)) continue
            val cached = hasCachedArchive(lib.sha256, lib.sizeBytes)
            out.add(
                ManagedExternalMod(
                    id = lib.id,
                    name = lib.name.ifBlank { lib.id },
                    version = lib.version,
                    versionId = lib.versionId,
                    sha256 = lib.sha256.lowercase(Locale.ROOT),
                    sizeBytes = lib.sizeBytes,
                    installKind = lib.installKind,
                    fileName = lib.fileName,
                    downloadUrl = lib.downloadUrl,
                    source = lib.source,
                    declaredCount = lib.declaredCount,
                    presentCount = 0,
                    modImgCount = lib.modImgCount,
                    bundleCount = lib.bundleCount,
                    pluginCount = lib.pluginCount,
                    enabledInCurrentChannel = false,
                    hasLocalCache = cached,
                    savedAt = lib.savedAt,
                )
            )
        }

        return out.sortedWith(
            compareByDescending<ManagedExternalMod> { it.enabledInCurrentChannel }
                .thenByDescending { it.savedAt }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }
}
