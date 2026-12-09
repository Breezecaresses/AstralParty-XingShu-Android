package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
