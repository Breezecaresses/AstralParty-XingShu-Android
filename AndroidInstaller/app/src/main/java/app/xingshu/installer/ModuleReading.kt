package app.xingshu.installer

/** Which modules the list shows; the counts next to the labels come from the live switch states. */
internal enum class ModuleStatusFilter { ALL, ENABLED, DISABLED }

/** A long description cut into short points, with the acknowledgements kept apart. */
internal data class ModuleDetailText(
    val points: List<String>,
    val credits: List<String>,
)

/** The switches to flip so that the enabled set goes back to what it was before a batch action. */
internal data class ModuleRestorePlan(
    val enable: List<String>,
    val disable: List<String>,
) {
    val isEmpty: Boolean get() = enable.isEmpty() && disable.isEmpty()
}

/**
 * Everything about reading the module list that does not need Compose: one-line summaries,
 * splitting long descriptions, filtering, searching and stepping from one module to the next.
 */
internal object ModuleReading {
    private const val LONG_POINT = 56
    private const val SHORT_CLAUSE = 10

    private val CREDIT = Regex("（[^（）]*致谢[^（）]*）")
    private val CLAUSE_CONTINUES = Regex("^(并|也|或|且|而|再)")

    fun hasOwnText(id: String): Boolean = ModuleTexts.of(id) != null

    /** For the list. Modules added later fall back to the first point of their description, which may be long. */
    fun summaryOf(module: OfficialModulesCatalog.OfficialModule): String {
        ModuleTexts.of(module.id)?.let { return it.summary }
        return splitDescription(module.description).points.firstOrNull().orEmpty()
    }

    /** For the sheet: our own wording, or the description cut into points for modules added later. */
    fun detailOf(module: OfficialModulesCatalog.OfficialModule): ModuleDetailText {
        val own = ModuleTexts.of(module.id) ?: return splitDescription(module.description)
        return ModuleDetailText(own.points, listOf(own.credit).filter { it.isNotEmpty() })
    }

    /**
     * The description comes with every plugin update, our wording only with a launcher update. Once it
     * no longer is one of the texts our wording was checked against, the sheet offers it as well.
     */
    fun hasNewerDescription(module: OfficialModulesCatalog.OfficialModule): Boolean {
        val own = ModuleTexts.of(module.id) ?: return false
        return module.description.isNotBlank() && module.description.trim().hashCode() !in own.checkedAgainst
    }

    fun splitDescription(text: String): ModuleDetailText {
        val credits = CREDIT.findAll(text).map { it.value.substring(1, it.value.length - 1).trim() }.toList()
        val body = CREDIT.replace(text, "")
        val points = cutOutsideBrackets(body, "；。\n")
            .flatMap { splitLongPoint(it) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return ModuleDetailText(points, credits)
    }

    private fun splitLongPoint(point: String): List<String> {
        if (point.length <= LONG_POINT) return listOf(point)
        val out = ArrayList<String>()
        for (clause in cutOutsideBrackets(point, "，")) {
            val previous = out.lastOrNull()
            val joins = previous != null &&
                (CLAUSE_CONTINUES.containsMatchIn(clause) || clause.length < SHORT_CLAUSE || previous.length < SHORT_CLAUSE)
            if (joins) out[out.size - 1] = "$previous，$clause" else out.add(clause)
        }
        return out
    }

    /** Cuts at [marks], leaving anything inside brackets or quotation marks in one piece. */
    private fun cutOutsideBrackets(text: String, marks: String): List<String> {
        val out = ArrayList<String>()
        val current = StringBuilder()
        var depth = 0
        for (c in text) {
            if (c in "（「『“") depth++
            if (c in "）」』”" && depth > 0) depth--
            if (depth == 0 && c in marks) {
                out.add(current.toString())
                current.setLength(0)
            } else {
                current.append(c)
            }
        }
        out.add(current.toString())
        return out.filter { it.isNotBlank() }.ifEmpty { listOf(text) }
    }

    fun visibleModules(
        modules: List<OfficialModulesCatalog.OfficialModule>,
        enabledIds: Set<String>,
        status: ModuleStatusFilter,
        query: String,
    ): List<OfficialModulesCatalog.OfficialModule> {
        val words = query.trim().lowercase().split(' ', '　').filter { it.isNotEmpty() }
        return modules.filter { module ->
            val statusFits = when (status) {
                ModuleStatusFilter.ALL -> true
                ModuleStatusFilter.ENABLED -> module.id in enabledIds
                ModuleStatusFilter.DISABLED -> module.id !in enabledIds
            }
            statusFits && (words.isEmpty() || searchText(module).let { text -> words.all { it in text } })
        }
    }

    private fun searchText(module: OfficialModulesCatalog.OfficialModule): String =
        (listOf(module.name, summaryOf(module), module.description, module.group) + detailOf(module).points)
            .joinToString("\n")
            .lowercase()

    /** Groups in the order they first appear; flattening the result gives the order on screen. */
    fun grouped(
        modules: List<OfficialModulesCatalog.OfficialModule>,
    ): List<Pair<String, List<OfficialModulesCatalog.OfficialModule>>> =
        modules.groupBy { it.group.ifBlank { "扩展功能" } }.toList()

    /** The module [step] places away in [orderOnScreen], or null at either end. */
    fun neighbour(orderOnScreen: List<String>, currentId: String, step: Int): String? {
        val at = orderOnScreen.indexOf(currentId)
        return if (at < 0) null else orderOnScreen.getOrNull(at + step)
    }

    /** Reads the engine's id to state map; retired modules can be cleaned up but never switched back on. */
    fun enabledIds(states: Map<*, *>): Set<String> = states.entries
        .filter { it.value?.toString()?.trim()?.lowercase() == "enabled" }
        .mapNotNull { it.key?.toString()?.trim()?.lowercase() }
        .filter { OfficialModulesCatalog.isSafeId(it) && it !in OfficialModulesCatalog.RETIRED_IDS }
        .toSet()

    /** Positive when [a] is the newer game version; 0 when equal or when either cannot be read. */
    fun compareVersions(a: String, b: String): Int {
        val left = numbersOf(a) ?: return 0
        val right = numbersOf(b) ?: return 0
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = (left.getOrNull(i) ?: 0).compareTo(right.getOrNull(i) ?: 0)
            if (diff != 0) return diff
        }
        return 0
    }

    private fun numbersOf(version: String): List<Int>? {
        val parts = version.trim().split('.').map { it.toIntOrNull() }
        return if (parts.any { it == null }) null else parts.filterNotNull()
    }

    fun restorePlan(before: Set<String>, now: Set<String>): ModuleRestorePlan =
        ModuleRestorePlan(
            enable = (before - now).filter { OfficialModulesCatalog.isSafeId(it) }.sorted(),
            disable = (now - before).filter { OfficialModulesCatalog.isSafeId(it) }.sorted(),
        )
}
