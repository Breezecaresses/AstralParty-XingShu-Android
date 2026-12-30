package app.xingshu.installer

import android.content.Context

data class CodexSkill(
    val name: String,
    val cd: Int,
    val desc: String,
)

data class CodexCharacter(
    val id: Int,
    val name: String,
    val title: String,
    val hp: Int,
    val atk: Int,
    val def: Int,
    val image: String,
    val bio: String,
    val skills: List<CodexSkill>,
)

data class CodexCard(
    val id: Int,
    val name: String,
    val number: String,
    val image: String,
    val type: Int,
    val cost: Int,
    val dedicated: Boolean,
    val desc: String,
) {
    fun categoryKey(): String = when {
        dedicated -> "dedicated"
        type == 1 -> "attack"
        type == 2 -> "defense"
        else -> "effect"
    }

    fun typeLabel(): String = when {
        dedicated -> "专属"
        type == 1 -> "攻击"
        type == 2 -> "防御"
        else -> "效果"
    }

    fun officialCardArtUrl(): String =
        if (image.isNotBlank()) "https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/cards/$image.png" else ""
}

data class CodexChip(
    val id: Int,
    val name: String,
    val quality: Int,
    val qualityName: String,
    val desc: String,
    val image: String,
)

data class CodexMap(
    val id: Int,
    val name: String,
    val desc: String,
    val image: String,
    val modes: List<Int>,
)

data class CodexBundle(
    val version: String,
    val resourceVersion: String,
    val characters: List<CodexCharacter>,
    val cards: List<CodexCard>,
    val chips: List<CodexChip>,
    val maps: List<CodexMap>,
)

object CodexCatalog {
    @Volatile
    private var cached: CodexBundle? = null

    fun load(context: Context): CodexBundle {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val loaded = runCatching {
                val raw = context.assets.open("codex_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                parse(raw)
            }.getOrElse {
                CodexBundle("3.3.0", "232", emptyList(), emptyList(), emptyList(), emptyList())
            }
            cached = loaded
            return loaded
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun parse(rawJson: String): CodexBundle {
        val root = MiniJson.parseObject(rawJson)
        val chars = ArrayList<CodexCharacter>()
        for (rawChar in MiniJson.listField(root, "characters")) {
            val o = rawChar as? Map<String, Any?> ?: continue
            val skList = ArrayList<CodexSkill>()
            for (rawSk in MiniJson.listField(o, "skills")) {
                val s = rawSk as? Map<String, Any?> ?: continue
                skList.add(
                    CodexSkill(
                        name = MiniJson.stringField(s, "name"),
                        cd = MiniJson.longField(s, "cd", 0L).toInt(),
                        desc = MiniJson.stringField(s, "desc"),
                    )
                )
            }
            chars.add(
                CodexCharacter(
                    id = MiniJson.longField(o, "id", 0L).toInt(),
                    name = MiniJson.stringField(o, "name"),
                    title = MiniJson.stringField(o, "title"),
                    hp = MiniJson.longField(o, "hp", 0L).toInt(),
                    atk = MiniJson.longField(o, "atk", 0L).toInt(),
                    def = MiniJson.longField(o, "def", 0L).toInt(),
                    image = MiniJson.stringField(o, "image"),
                    bio = MiniJson.stringField(o, "bio"),
                    skills = skList,
                )
            )
        }

        val cards = ArrayList<CodexCard>()
        for (rawCard in MiniJson.listField(root, "cards")) {
            val o = rawCard as? Map<String, Any?> ?: continue
            cards.add(
                CodexCard(
                    id = MiniJson.longField(o, "id", 0L).toInt(),
                    name = MiniJson.stringField(o, "name"),
                    number = MiniJson.stringField(o, "number"),
                    image = MiniJson.stringField(o, "image"),
                    type = MiniJson.longField(o, "type", 0L).toInt(),
                    cost = MiniJson.longField(o, "cost", 0L).toInt(),
                    dedicated = MiniJson.boolField(o, "dedicated", false),
                    desc = MiniJson.stringField(o, "desc"),
                )
            )
        }

        val chips = ArrayList<CodexChip>()
        for (rawChip in MiniJson.listField(root, "chips")) {
            val o = rawChip as? Map<String, Any?> ?: continue
            chips.add(
                CodexChip(
                    id = MiniJson.longField(o, "id", 0L).toInt(),
                    name = MiniJson.stringField(o, "name"),
                    quality = MiniJson.longField(o, "quality", 1L).toInt(),
                    qualityName = MiniJson.stringField(o, "qualityName"),
                    desc = MiniJson.stringField(o, "desc"),
                    image = MiniJson.stringField(o, "image"),
                )
            )
        }

        val maps = ArrayList<CodexMap>()
        for (rawMap in MiniJson.listField(root, "maps")) {
            val o = rawMap as? Map<String, Any?> ?: continue
            val mIds = ArrayList<Int>()
            for (rawMode in MiniJson.listField(o, "modes")) {
                when (rawMode) {
                    is Number -> mIds.add(rawMode.toInt())
                    is String -> rawMode.toIntOrNull()?.let { mIds.add(it) }
                }
            }
            maps.add(
                CodexMap(
                    id = MiniJson.longField(o, "id", 0L).toInt(),
                    name = MiniJson.stringField(o, "name"),
                    desc = MiniJson.stringField(o, "desc"),
                    image = MiniJson.stringField(o, "image"),
                    modes = mIds,
                )
            )
        }

        return CodexBundle(
            version = MiniJson.stringField(root, "version").ifBlank { "3.3.0" },
            resourceVersion = MiniJson.stringField(root, "resourceVersion").ifBlank { "232" },
            characters = chars,
            cards = cards,
            chips = chips,
            maps = maps,
        )
    }
}
