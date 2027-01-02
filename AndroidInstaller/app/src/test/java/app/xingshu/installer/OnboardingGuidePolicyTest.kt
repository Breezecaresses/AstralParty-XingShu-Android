package app.xingshu.installer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

class OnboardingGuidePolicyTest {

    @Test
    fun firstLaunchAutoShowOnlyForFreshUnauthorizedInstall() {
        assertTrue(
            OnboardingGuidePolicy.shouldAutoShowOnFirstLaunch(
                completed = false,
                privilegeReady = false,
                previouslyPaired = false,
                preferRoot = false,
            )
        )
        assertFalse(
            OnboardingGuidePolicy.shouldAutoShowOnFirstLaunch(
                completed = true,
                privilegeReady = false,
                previouslyPaired = false,
                preferRoot = false,
            )
        )
        assertFalse(
            OnboardingGuidePolicy.shouldAutoShowOnFirstLaunch(
                completed = false,
                privilegeReady = true,
                previouslyPaired = false,
                preferRoot = false,
            )
        )
        assertFalse(
            OnboardingGuidePolicy.shouldAutoShowOnFirstLaunch(
                completed = false,
                privilegeReady = false,
                previouslyPaired = true,
                preferRoot = false,
            )
        )
        assertFalse(
            OnboardingGuidePolicy.shouldAutoShowOnFirstLaunch(
                completed = false,
                privilegeReady = false,
                previouslyPaired = false,
                preferRoot = true,
            )
        )
    }

    @Test
    fun checklistTracksRemainingPrivilegeAndCoreSteps() {
        val neither = OnboardingGuidePolicy.computeChecklistState(privilegeReady = false, coreInstallState = "unverified")
        assertTrue(neither.shouldShow)
        assertFalse(neither.privilegeDone)
        assertFalse(neither.coreDone)
        assertEquals(2, neither.remainingSteps)

        val privOnly = OnboardingGuidePolicy.computeChecklistState(privilegeReady = true, coreInstallState = "vanilla")
        assertTrue(privOnly.shouldShow)
        assertTrue(privOnly.privilegeDone)
        assertFalse(privOnly.coreDone)
        assertEquals(1, privOnly.remainingSteps)

        val allDone = OnboardingGuidePolicy.computeChecklistState(privilegeReady = true, coreInstallState = "installed")
        assertFalse(allDone.shouldShow)
        assertTrue(allDone.privilegeDone)
        assertTrue(allDone.coreDone)
        assertEquals(0, allDone.remainingSteps)

        val upgradeStillCountsAsCoreDone = OnboardingGuidePolicy.computeChecklistState(privilegeReady = true, coreInstallState = "upgrade")
        assertFalse(upgradeStillCountsAsCoreDone.shouldShow)
    }

    @Test
    fun channelFilteringSupportsRecommendedAndSearchQuery() {
        val channels = listOf(
            ChannelEntry("com.feimo.astralparty", "TapTap / 官服", "TAPTAP", "3.3.0", true, false, "vanilla", ""),
            ChannelEntry("com.feimo.astralparty.bilibili", "B 站渠道服", "BILIBILI", "3.3.0", true, false, "vanilla", ""),
            ChannelEntry("com.feimo.jxpd.mi", "小米渠道服", "XIAOMI", "3.3.0", false, false, "unverified", ""),
        )
        assertEquals(2, OnboardingGuidePolicy.filterChannels(channels, "", recommendedOnly = true).size)
        assertEquals(3, OnboardingGuidePolicy.filterChannels(channels, "", recommendedOnly = false).size)
        assertEquals(
            listOf("com.feimo.jxpd.mi"),
            OnboardingGuidePolicy.filterChannels(channels, "小米", recommendedOnly = false).map { it.packageName },
        )
        assertEquals(
            listOf("com.feimo.astralparty.bilibili"),
            OnboardingGuidePolicy.filterChannels(channels, "bilibili", recommendedOnly = true).map { it.packageName },
        )
    }

    @Test
    fun wirelessVendorTipsCoverMajorAndroidOems() {
        val tips = OnboardingGuidePolicy.wirelessVendorTips()
        assertTrue(tips.size >= 4)
        assertTrue(tips.any { it.brand.contains("小米") && it.splitGesture.contains("分屏") })
        assertTrue(tips.any { it.brand.contains("OPPO") && it.splitGesture.contains("分屏") })
        assertTrue(tips.any { it.brand.contains("vivo") && it.splitGesture.contains("分屏") })
        assertTrue(tips.any { it.brand.contains("华为") && it.splitGesture.contains("分屏") })
    }

    @Test
    fun authorizeStepAutoAdvancesOnlyOnFreshConnectionTransition() {
        assertTrue(
            OnboardingGuidePolicy.shouldAutoAdvanceFromAuthorize(
                step = OnboardingGuideStep.AUTHORIZE,
                wasConnectedOnEnter = false,
                isConnectedNow = true,
            )
        )
        assertFalse(
            OnboardingGuidePolicy.shouldAutoAdvanceFromAuthorize(
                step = OnboardingGuideStep.AUTHORIZE,
                wasConnectedOnEnter = true,
                isConnectedNow = true,
            )
        )
        assertFalse(
            OnboardingGuidePolicy.shouldAutoAdvanceFromAuthorize(
                step = OnboardingGuideStep.AUTHORIZE,
                wasConnectedOnEnter = false,
                isConnectedNow = false,
            )
        )
        assertFalse(
            OnboardingGuidePolicy.shouldAutoAdvanceFromAuthorize(
                step = OnboardingGuideStep.SELECT_GAME,
                wasConnectedOnEnter = false,
                isConnectedNow = true,
            )
        )
    }

    @Test
    fun detectsHarmonyOs2To4AndHarmonyNextContainerSeparately() {
        val hm4 = OnboardingGuidePolicy.detectHarmonyDevice(
            manufacturer = "HUAWEI",
            brand = "HUAWEI",
            display = "ALN-AL00 4.2.0.155(C00E150R4P2)",
            emuiVersion = "EmotionUI_14.0.0",
            harmonyVersion = "4.2.0",
            selectedPackage = "com.jxpd.feimo.huawei",
        )
        assertTrue(hm4.isHarmonyOrHuawei)
        assertFalse(hm4.isHarmonyNextContainer)
        assertEquals(HarmonyGuideGeneration.COMPAT_2_TO_4, hm4.defaultGeneration)
        assertEquals("HarmonyOS 4.2.0", hm4.versionLabel)
        assertEquals("com.jxpd.feimo.huawei", hm4.defaultTargetPackage)

        val hmNext = OnboardingGuidePolicy.detectHarmonyDevice(
            manufacturer = "HUAWEI",
            brand = "HUAWEI",
            display = "HarmonyOS 5.0.0",
            emuiVersion = "",
            harmonyVersion = "5.0.0.123",
            extraHints = "zhuoyitong-compat",
            selectedPackage = "",
        )
        assertTrue(hmNext.isHarmonyOrHuawei)
        assertTrue(hmNext.isHarmonyNextContainer)
        assertEquals(HarmonyGuideGeneration.NEXT_5_PLUS, hmNext.defaultGeneration)
        assertEquals("com.jxpd.feimo.huawei", hmNext.defaultTargetPackage)

        val droiOnly = OnboardingGuidePolicy.detectHarmonyDevice(
            manufacturer = "generic",
            brand = "generic",
            display = "DROI_CONTAINER",
            emuiVersion = "",
            harmonyVersion = "",
            extraHints = "droi easyabroad",
            selectedPackage = "com.feimo.astralparty",
        )
        assertTrue(droiOnly.isHarmonyOrHuawei)
        assertTrue(droiOnly.isHarmonyNextContainer)
        assertEquals("com.feimo.astralparty", droiOnly.defaultTargetPackage)

        val xiaomi = OnboardingGuidePolicy.detectHarmonyDevice(
            manufacturer = "Xiaomi",
            brand = "Redmi",
            display = "OS2.0.100",
            emuiVersion = "",
            harmonyVersion = "",
            selectedPackage = "com.feimo.astralparty",
        )
        assertFalse(xiaomi.isHarmonyOrHuawei)
        assertFalse(xiaomi.isHarmonyNextContainer)

        assertEquals(AuthGuideMethod.HARMONY_OS, AuthGuideMethod.fromId("harmony"))
        assertEquals(
            AuthGuideMethod.HARMONY_OS,
            OnboardingGuidePolicy.recommendedAuthMethod(
                useRoot = false,
                rootConnected = false,
                rootBinaryDetected = false,
                rootManagerDetected = false,
                useShizuku = false,
                shizukuReady = false,
                isHarmonyDevice = true,
            ),
        )
        assertEquals(
            AuthGuideMethod.ROOT,
            OnboardingGuidePolicy.recommendedAuthMethod(
                useRoot = true,
                rootConnected = true,
                rootBinaryDetected = true,
                rootManagerDetected = true,
                useShizuku = false,
                shizukuReady = false,
                isHarmonyDevice = true,
            ),
        )
    }

    @Test
    fun harmonyManualBundleBuilderPacksCoreAllModularSwitchesAndReadme() {
        val samplePayload = "UnityFS-test-harmony-core-payload".toByteArray(StandardCharsets.UTF_8)
        val tmpBundle = File.createTempFile("xs-harmony-core-", ".bin")
        try {
            tmpBundle.writeBytes(samplePayload)
            val baos = ByteArrayOutputStream()
            val relPath = "com.unity.addressables/AssetBundles/4da1f23c112208b0f8df2a1327b4e4ce/17e1b6d405394b39e7d2b37c32e33ba5/__data"
            val sha = "a".repeat(64)
            val summary = HarmonyManualBundleBuilder.writeManualBundleZip(
                output = baos,
                candidateBundleFile = tmpBundle,
                targetPackage = "com.jxpd.feimo.huawei",
                runtimeVersion = "1.0.0-android-preview9.18",
                gameVersion = "3.3.0",
                resourceVersion = "232",
                bundleRelativePath = relPath,
                patchSha256 = sha,
                modules = OfficialModulesCatalog.ALL,
            )

            assertEquals("XingShu_HarmonyOS_preview9.18.zip", HarmonyManualBundleBuilder.suggestedZipFileName("1.0.0-android-preview9.18"))
            assertEquals("com.jxpd.feimo.huawei", summary.targetPackage)
            assertEquals(OfficialModulesCatalog.ALL.size - 1, summary.moduleCount)
            assertTrue(summary.zipBytes > samplePayload.size)

            val entries = LinkedHashMap<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(baos.toByteArray())).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entries[entry.name] = zis.readBytes()
                    zis.closeEntry()
                }
            }

            assertArrayEquals(samplePayload, entries[HarmonyManualBundleBuilder.CORE_ENTRY_NAME])
            assertTrue(entries.containsKey("xingshu/plugins/xingshu.launcher.hand-monitor.module"))
            assertTrue(entries.containsKey("xingshu/plugins/xingshu.launcher.friend-chat.module"))
            assertEquals(
                "xingshu-module-v1:friend-chat\n",
                String(entries["xingshu/plugins/xingshu.launcher.friend-chat.module"]!!, StandardCharsets.UTF_8),
            )
            assertFalse(entries.containsKey("xingshu/plugins/xingshu.launcher.original-artwork.module"))
            assertFalse(entries.containsKey("xingshu/plugins/xingshu.launcher.bring-to-front.module"))

            val readme = String(entries[HarmonyManualBundleBuilder.README_ENTRY_NAME]!!, StandardCharsets.UTF_8)
            assertTrue(readme.contains("com.jxpd.feimo.huawei"))
            assertTrue(readme.contains(relPath))
            assertTrue(readme.contains(sha))
            assertTrue(readme.contains("我的手机/兼容应用数据/android/data/com.jxpd.feimo.huawei/files"))
            assertTrue(readme.contains("免权限直连热更新"))
        } finally {
            tmpBundle.delete()
        }
    }
}
