package app.xingshu.installer

/** Notices on the way back into the launcher that the game was updated meanwhile. */
internal object GameVersionCheck {
    enum class Step { NOTHING, UPDATE_VERSIONS, RESCAN }

    /**
     * New versions by package. [read] asks the system and gives null when it cannot tell; such a
     * channel is left alone. [scanned] are the versions a full scan was already done for: the scan
     * reads them another way, and a different spelling must not cause a scan every time.
     */
    fun changed(channels: List<ChannelEntry>, scanned: Map<String, String>, read: (String) -> String?): Map<String, String> =
        buildMap {
            for (channel in channels) {
                val now = read(channel.packageName)?.trim().orEmpty()
                if (now.isNotEmpty() && now != channel.versionName && now != scanned[channel.packageName]) put(channel.packageName, now)
            }
        }

    /** While something else is running nothing is done; the next return into the launcher asks again. */
    fun stepFor(changed: Map<String, String>, authorized: Boolean, busy: Boolean): Step = when {
        changed.isEmpty() || busy -> Step.NOTHING
        authorized -> Step.RESCAN
        else -> Step.UPDATE_VERSIONS
    }

    /** What was found in the game before its update no longer counts, and without authorization it cannot be read again. */
    fun updated(channels: List<ChannelEntry>, changed: Map<String, String>): List<ChannelEntry> =
        channels.map { channel ->
            val version = changed[channel.packageName] ?: return@map channel
            channel.copy(versionName = version, installState = "unverified", installedRuntimeVersion = "", installedSha256 = "")
        }

    /**
     * Whether what the last scan found no longer holds: it went by another manifest than [now], or
     * says "other version" about a game [now] is made for. [scannedBy] is null before the first scan.
     */
    fun outdated(scannedBy: CoreRuntimeSpec?, now: CoreRuntimeSpec, channels: List<ChannelEntry>): Boolean =
        scannedBy == null ||
            (scannedBy !== now && scannedBy.toCanonicalJson() != now.toCanonicalJson()) ||
            channels.any { it.installState == "version_mismatch" && it.versionName == now.gameVersion }
}
