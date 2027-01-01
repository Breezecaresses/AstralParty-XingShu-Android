package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadedModLibraryStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val shaA = "a".repeat(64)
    private val shaB = "b".repeat(64)
    private val shaOrphan = "c".repeat(64)

    @Test
    fun roundTripAndUpsertRemove() {
        val storeFile = DownloadedModLibraryStore.storeFile(tmp.root)
        val a = CachedModEntry(
            id = "xingshu.community.senren-murasame-misaki",
            name = "丛雨 v4.3",
            version = "4.3.0",
            versionId = "v4.3-universal",
            sha256 = shaA.uppercase(),
            sizeBytes = 34_239_545L,
            installKind = "skin_pack",
            declaredCount = 96,
            savedAt = 1000L,
        )
        val b = CachedModEntry(
            id = "xingshu.community.nunnan-cards",
            name = "NunNan 卡面",
            version = "1.7.0",
            sha256 = shaB,
            sizeBytes = 55_000_000L,
            installKind = "modimg",
            modImgCount = 118,
            savedAt = 2000L,
        )

        var list = DownloadedModLibraryStore.upsert(emptyList(), a)
        list = DownloadedModLibraryStore.upsert(list, b)
        DownloadedModLibraryStore.save(storeFile, list)

        val reloaded = DownloadedModLibraryStore.load(storeFile)
        assertEquals(2, reloaded.size)
        assertEquals("xingshu.community.nunnan-cards", reloaded[0].id)
        assertEquals(shaA, reloaded[1].sha256)

        val afterRemove = DownloadedModLibraryStore.remove(reloaded, a.id)
        assertEquals(1, afterRemove.size)
        assertEquals(b.id, afterRemove[0].id)
    }

    @Test
    fun mergeForDisplaySupportsCrossChannelToggleReuse() {
        val lib = listOf(
            CachedModEntry(
                id = "xingshu.community.senren-murasame-misaki",
                name = "丛雨 v4.3",
                version = "4.3.0",
                sha256 = shaA,
                sizeBytes = 1024L,
                installKind = "skin_pack",
                declaredCount = 96,
                savedAt = 2000L,
            ),
            CachedModEntry(
                id = "xingshu.community.nunnan-cards",
                name = "NunNan 卡面",
                version = "1.7.0",
                sha256 = shaB,
                sizeBytes = 2048L,
                installKind = "modimg",
                modImgCount = 118,
                savedAt = 1500L,
            ),
        )

        // Simulate switching to a different official game channel where only NunNan is enabled
        val installedInBilibili = listOf(
            InstalledModEntry(
                id = "xingshu.community.nunnan-cards",
                name = "NunNan 卡面",
                version = "1.7.0",
                sha256 = shaB,
                installKind = "modimg",
                declaredCount = 118,
                presentCount = 118,
                modImgCount = 118,
            )
        )

        val merged = DownloadedModLibraryStore.mergeForDisplay(
            installedInChannel = installedInBilibili,
            library = lib,
            hasCachedArchive = { sha, _ -> sha == shaA || sha == shaB },
        )

        assertEquals(2, merged.size)
        // Enabled mod sorted first
        assertEquals("xingshu.community.nunnan-cards", merged[0].id)
        assertTrue(merged[0].enabledInCurrentChannel)
        assertTrue(merged[0].hasLocalCache)
        // Cached-only mod stays visible & toggleable without re-download
        assertEquals("xingshu.community.senren-murasame-misaki", merged[1].id)
        assertFalse(merged[1].enabledInCurrentChannel)
        assertTrue(merged[1].hasLocalCache)
    }

    @Test
    fun clearCachePreservingKeepsLibraryArchivesAndFreesOrphans() {
        val cacheDir = tmp.newFolder("payload-cache")
        val keptFile = File(cacheDir, "$shaA.bin").apply { writeBytes(ByteArray(128)) }
        val orphanFile = File(cacheDir, "$shaOrphan.bin").apply { writeBytes(ByteArray(256)) }
        val tempFile = File(cacheDir, "stale.part").apply { writeBytes(ByteArray(64)) }

        val protectedSet = DownloadedModLibraryStore.protectedSha256s(
            listOf(
                CachedModEntry(
                    id = "xingshu.community.senren-murasame-misaki",
                    name = "丛雨",
                    version = "4.3.0",
                    sha256 = shaA,
                )
            )
        )
        val freed = PayloadDownloadManager.clearCachePreserving(cacheDir, protectedSet)

        assertEquals(320L, freed)
        assertTrue(keptFile.isFile)
        assertFalse(orphanFile.exists())
        assertFalse(tempFile.exists())
    }
}
