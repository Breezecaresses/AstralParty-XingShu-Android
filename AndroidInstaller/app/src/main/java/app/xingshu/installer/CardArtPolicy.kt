package app.xingshu.installer

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure wire-format & auto-match rules for per-card custom artwork (`card-art-choice`).
 * Byte-for-byte compatible with Desktop Hub `cardArtPolicy.ts` and in-game `CardArtChoicePolicy.cs`
 * (`xingshu/custom_cards/xingshu_card_art.json`).
 */
object CardArtPolicy {
    const val MODE_FOLLOW = 0
    const val MODE_VANILLA = 1
    const val MODE_CUSTOM = 2

    const val CROP_FOLLOW = 0
    const val CROP_COVER = 1
    const val CROP_FIT = 2

    data class Entry(
        val mode: Int = MODE_FOLLOW,
        val crop: Int = CROP_FOLLOW,
        val file: String = "",
    )

    data class StoredItem(
        val key: String,
        val entry: Entry,
    )

    data class ConfigState(
        val enabled: Boolean = true,
        val cropMode: Int = 0, // 0 = cover, 1 = fit
        val choices: String = "",
    )

    data class MediaFile(
        val name: String,
        val sizeBytes: Long,
        val modifiedAt: Long,
    )

    private val DEFAULT_ENTRY = Entry()

    fun isKnownCrop(crop: Int): Boolean = crop == CROP_FOLLOW || crop == CROP_COVER || crop == CROP_FIT

    fun canonicalCardKey(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var clean = url.replace('\\', '/').trim()
        val qIdx = clean.indexOfAny(charArrayOf('?', '#'))
        if (qIdx >= 0) clean = clean.substring(0, qIdx)
        val slash = clean.lastIndexOf('/')
        if (slash >= 0) clean = clean.substring(slash + 1)
        val dot = clean.lastIndexOf('.')
        if (dot > 0) clean = clean.substring(0, dot)
        if (clean.length > 4 && clean.lowercase(Locale.ROOT).endsWith("_sfw")) {
            clean = clean.substring(0, clean.length - 4)
        }
        return clean.trim()
    }

    fun sanitizeRelativeFile(input: String?): String {
        if (input.isNullOrBlank()) return ""
        var clean = input.replace('\\', '/').trim()
        while (clean.startsWith("/")) clean = clean.substring(1)
        if (clean.isEmpty() || clean.length > 260 || clean.contains(':')) return ""
        val rawParts = clean.split('/').filter { it.isNotEmpty() }
        if (rawParts.isEmpty() || rawParts.size > 3) return ""
        val parts = ArrayList<String>(rawParts.size)
        for (raw in rawParts) {
            val seg = raw.trim()
            if (seg.isEmpty() || seg == "." || seg == ".." || seg.startsWith('.') || seg.startsWith('~')) return ""
            if (seg.any { it in "<>:\"/\\|?*\u0000" }) return ""
            parts.add(seg)
        }
        return parts.joinToString("/")
    }

    fun encodeToken(raw: String): String {
        if (raw.isEmpty()) return ""
        val bytes = raw.toByteArray(StandardCharsets.UTF_8)
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            val safe = (v in 0x61..0x7A) || (v in 0x41..0x5A) || (v in 0x30..0x39) ||
                v == 0x2D || v == 0x5F || v == 0x2E || v == 0x2F
            if (safe) sb.append(v.toChar())
            else sb.append('%').append(String.format(Locale.ROOT, "%02X", v))
        }
        return sb.toString()
    }

    private fun hexVal(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> 10 + (ch - 'a')
        in 'A'..'F' -> 10 + (ch - 'A')
        else -> -1
    }

    fun decodeToken(encoded: String): String {
        if (encoded.isEmpty()) return ""
        val out = ByteArrayOutputStream(encoded.length)
        var i = 0
        while (i < encoded.length) {
            val c = encoded[i]
            if (c == '%' && i + 2 < encoded.length) {
                val hi = hexVal(encoded[i + 1])
                val lo = hexVal(encoded[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            if (c.code < 0x80) {
                out.write(c.code)
            } else {
                val utf = c.toString().toByteArray(StandardCharsets.UTF_8)
                out.write(utf)
            }
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    fun parseChoices(saved: String?): LinkedHashMap<String, StoredItem> {
        val map = LinkedHashMap<String, StoredItem>()
        if (saved.isNullOrBlank()) return map
        for (piece in saved.split(';', '\r', '\n')) {
            val raw = piece.trim()
            if (raw.isEmpty()) continue
            val eq = raw.indexOf('=')
            if (eq <= 0 || eq >= raw.length - 1) continue
            val key = canonicalCardKey(decodeToken(raw.substring(0, eq)))
            if (key.isEmpty()) continue
            val value = raw.substring(eq + 1).trim()
            if (value == "V") {
                map[key.lowercase(Locale.ROOT)] = StoredItem(key, Entry(MODE_VANILLA, CROP_FOLLOW, ""))
            } else if (value.startsWith("C:")) {
                val rest = value.substring(2)
                val colon = rest.indexOf(':')
                if (colon <= 0 || colon >= rest.length - 1) continue
                val parsedCrop = rest.substring(0, colon).toIntOrNull() ?: CROP_FOLLOW
                val crop = if (isKnownCrop(parsedCrop)) parsedCrop else CROP_FOLLOW
                val file = sanitizeRelativeFile(decodeToken(rest.substring(colon + 1)))
                if (file.isEmpty()) continue
                map[key.lowercase(Locale.ROOT)] = StoredItem(key, Entry(MODE_CUSTOM, crop, file))
            }
        }
        return map
    }

    fun serializeChoices(map: Map<String, StoredItem>): String {
        if (map.isEmpty()) return ""
        val items = map.values.sortedBy { it.key.lowercase(Locale.ROOT) }
        val parts = ArrayList<String>(items.size)
        for (item in items) {
            when {
                item.entry.mode == MODE_VANILLA -> parts.add("${encodeToken(item.key)}=V")
                item.entry.mode == MODE_CUSTOM && item.entry.file.isNotEmpty() ->
                    parts.add("${encodeToken(item.key)}=C:${item.entry.crop}:${encodeToken(item.entry.file)}")
            }
        }
        return parts.joinToString(";")
    }

    fun getEntry(choices: String?, imageKey: String): Entry {
        val key = canonicalCardKey(imageKey)
        if (key.isEmpty()) return DEFAULT_ENTRY
        return parseChoices(choices)[key.lowercase(Locale.ROOT)]?.entry ?: DEFAULT_ENTRY
    }

    fun setFollow(choices: String?, imageKey: String): String {
        val key = canonicalCardKey(imageKey)
        if (key.isEmpty()) return choices.orEmpty()
        val map = parseChoices(choices)
        map.remove(key.lowercase(Locale.ROOT))
        return serializeChoices(map)
    }

    fun setVanilla(choices: String?, imageKey: String): String {
        val key = canonicalCardKey(imageKey)
        if (key.isEmpty()) return choices.orEmpty()
        val map = parseChoices(choices)
        map[key.lowercase(Locale.ROOT)] = StoredItem(key, Entry(MODE_VANILLA, CROP_FOLLOW, ""))
        return serializeChoices(map)
    }

    fun setCustom(choices: String?, imageKey: String, relativeFile: String, crop: Int = CROP_FOLLOW): String {
        val key = canonicalCardKey(imageKey)
        val file = sanitizeRelativeFile(relativeFile)
        if (key.isEmpty() || file.isEmpty()) return choices.orEmpty()
        val map = parseChoices(choices)
        val prev = map[key.lowercase(Locale.ROOT)]?.entry
        val finalCrop = when {
            crop != CROP_FOLLOW && isKnownCrop(crop) -> crop
            prev != null && prev.mode == MODE_CUSTOM -> prev.crop
            else -> CROP_FOLLOW
        }
        map[key.lowercase(Locale.ROOT)] = StoredItem(key, Entry(MODE_CUSTOM, finalCrop, file))
        return serializeChoices(map)
    }

    fun setCrop(choices: String?, imageKey: String, crop: Int): String {
        val key = canonicalCardKey(imageKey)
        if (key.isEmpty() || !isKnownCrop(crop)) return choices.orEmpty()
        val map = parseChoices(choices)
        val existing = map[key.lowercase(Locale.ROOT)] ?: return choices.orEmpty()
        if (existing.entry.mode != MODE_CUSTOM) return choices.orEmpty()
        map[key.lowercase(Locale.ROOT)] = existing.copy(entry = existing.entry.copy(crop = crop))
        return serializeChoices(map)
    }

    fun removeFileReferences(choices: String?, deletedFile: String): String {
        val target = sanitizeRelativeFile(deletedFile)
        if (target.isEmpty()) return choices.orEmpty()
        val map = parseChoices(choices)
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next().value.entry
            if (e.mode == MODE_CUSTOM && e.file.equals(target, ignoreCase = true)) {
                iter.remove()
            }
        }
        return serializeChoices(map)
    }

    fun countChoices(choices: String?): Int = parseChoices(choices).size

    private fun normalizeTitle(text: String): String =
        text.replace(Regex("\\s+"), "").replace('（', '(').replace('）', ')')

    fun matchesAutoBind(relativeFile: String, imageKey: String, cardId: Int, cardName: String): Boolean {
        val clean = sanitizeRelativeFile(relativeFile)
        if (clean.isEmpty() || imageKey.isEmpty()) return false
        val slash = clean.lastIndexOf('/')
        val name = if (slash >= 0) clean.substring(slash + 1) else clean
        val dot = name.lastIndexOf('.')
        val stem = (if (dot > 0) name.substring(0, dot) else name).trim()
        if (stem.isEmpty()) return false
        if (canonicalCardKey(stem).equals(canonicalCardKey(imageKey), ignoreCase = true)) return true
        if (cardId > 0 && stem == cardId.toString()) return true
        val bareName = normalizeTitle(cardName)
        if (bareName.isNotEmpty() && normalizeTitle(stem).equals(bareName, ignoreCase = true)) return true
        return false
    }

    fun autoBind(choices: String?, files: List<String>, cards: List<CodexCard>): Pair<String, Int> {
        val map = parseChoices(choices)
        var matched = 0
        for (card in cards) {
            val key = canonicalCardKey(card.image)
            if (key.isEmpty()) continue
            for (file in files) {
                if (matchesAutoBind(file, key, card.id, card.name)) {
                    val cleanFile = sanitizeRelativeFile(file)
                    if (cleanFile.isEmpty()) continue
                    val prev = map[key.lowercase(Locale.ROOT)]?.entry
                    val crop = if (prev != null && prev.mode == MODE_CUSTOM) prev.crop else CROP_FOLLOW
                    map[key.lowercase(Locale.ROOT)] = StoredItem(key, Entry(MODE_CUSTOM, crop, cleanFile))
                    matched++
                    break
                }
            }
        }
        return serializeChoices(map) to matched
    }
}
