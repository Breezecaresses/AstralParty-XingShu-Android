package app.xingshu.installer

import java.util.LinkedHashMap
import java.util.UUID

/**
 * Port of Desktop Hub's Mod Presets (`AstralParty-Hub/src/xs/launcher/modPresets.ts`).
 * Persists named module switch sets with drift detection and 4-group mini matrix previews.
 */
data class ModPreset(
    val id: String,
    val name: String,
    val enabledIds: Set<String>,
    val updatedAt: Long,
)

object ModPresetStore {
    const val PREF_KEY_PRESETS = "xingshu_mod_presets_v1"
    const val PREF_KEY_ACTIVE_ID = "xingshu_active_preset_id_v1"
    private const val MAX_PRESETS = 20

    fun create(name: String, enabledIds: Set<String>, nowMs: Long = System.currentTimeMillis()): ModPreset {
        val cleanName = name.trim().take(24).ifEmpty { "未命名方案" }
        return ModPreset(
            id = "preset-" + UUID.randomUUID().toString().replace("-", "").take(10),
            name = cleanName,
            enabledIds = enabledIds.map { ModCatalogMeta.slug(it) }.filter { it.isNotEmpty() }.toSortedSet(),
            updatedAt = nowMs,
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun parseJson(raw: String?): List<ModPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val parsed = MiniJson.parse(raw) as? List<*> ?: return emptyList()
            val list = ArrayList<ModPreset>(parsed.size)
            val seen = HashSet<String>()
            for (item in parsed) {
                val obj = item as? Map<String, Any?> ?: continue
                val id = MiniJson.stringField(obj, "id").trim()
                val name = MiniJson.stringField(obj, "name").trim()
                if (id.isEmpty() || name.isEmpty() || !seen.add(id)) continue
                val enabled = LinkedHashSet<String>()
                for (rawId in MiniJson.listField(obj, "enabledIds")) {
                    val slug = ModCatalogMeta.slug(rawId?.toString().orEmpty())
                    if (slug.isNotEmpty()) enabled.add(slug)
                }
                list.add(
                    ModPreset(
                        id = id,
                        name = name.take(24),
                        enabledIds = enabled,
                        updatedAt = MiniJson.longField(obj, "updatedAt", 0L),
                    )
                )
                if (list.size >= MAX_PRESETS) break
            }
            list
        }.getOrDefault(emptyList())
    }

    fun toJson(presets: List<ModPreset>): String {
        val list = ArrayList<Map<String, Any>>(presets.size.coerceAtMost(MAX_PRESETS))
        for (p in presets.take(MAX_PRESETS)) {
            val obj = LinkedHashMap<String, Any>()
            obj["id"] = p.id
            obj["name"] = p.name
            obj["updatedAt"] = p.updatedAt
            obj["enabledIds"] = p.enabledIds.sorted()
            list.add(obj)
        }
        return MiniJson.stringify(list)
    }

    /** Counts how many switches differ between the saved preset and current enabled set. */
    fun driftCount(preset: ModPreset?, currentEnabled: Set<String>, allKnownIds: Set<String>): Int {
        if (preset == null) return 0
        val saved = preset.enabledIds.intersect(allKnownIds)
        val live = currentEnabled.intersect(allKnownIds)
        return (saved - live).size + (live - saved).size
    }

    /** Computes per-group boolean flags for the Desktop Hub mini-cell matrix preview. */
    fun groupMatrix(
        preset: ModPreset,
        orderedModules: List<OfficialModulesCatalog.OfficialModule>,
    ): List<Pair<ModCatalogMeta.Group, List<Boolean>>> {
        val grouped = orderedModules.groupBy { ModCatalogMeta.groupOf(it) }
        return ModCatalogMeta.Group.entries.map { group ->
            val mods = grouped[group].orEmpty()
            group to mods.map { preset.enabledIds.contains(ModCatalogMeta.slug(it.id)) }
        }
    }
}
