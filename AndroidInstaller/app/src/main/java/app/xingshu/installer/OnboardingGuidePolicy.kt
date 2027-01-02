package app.xingshu.installer

import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class OnboardingGuideStep(val index: Int, val shortTitle: String) {
    WELCOME(0, "开始之前"),
    SELECT_GAME(1, "选择游戏"),
    AUTHORIZE(2, "授权访问"),
    INSTALL_CORE(3, "核心插件"),
    ;

    companion object {
        fun fromIndex(index: Int): OnboardingGuideStep =
            entries.firstOrNull { it.index == index } ?: WELCOME
    }
}

enum class AuthGuideMethod(val id: String, val label: String) {
    WIRELESS_ADB("wireless", "无线调试"),
    SHIZUKU("shizuku", "Shizuku"),
    ROOT("root", "Root"),
    HARMONY_OS("harmony", "鸿蒙引导"),
    ;

    companion object {
        fun fromId(id: String?): AuthGuideMethod =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: WIRELESS_ADB
    }
}

enum class HarmonyGuideGeneration(val id: String, val label: String) {
    COMPAT_2_TO_4("harmony24", "鸿蒙 2 / 3 / 4"),
    NEXT_5_PLUS("harmonyNext", "纯血鸿蒙 5 / NEXT"),
    ;

    companion object {
        fun fromId(id: String?): HarmonyGuideGeneration =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: COMPAT_2_TO_4
    }
}

data class HarmonyDeviceInfo(
    val isHarmonyOrHuawei: Boolean,
    val isHarmonyNextContainer: Boolean,
    val versionLabel: String,
    val defaultGeneration: HarmonyGuideGeneration,
    val defaultTargetPackage: String,
)

data class OnboardingChecklistState(
    val shouldShow: Boolean,
    val privilegeDone: Boolean,
    val coreDone: Boolean,
    val remainingSteps: Int,
)

data class WirelessVendorTip(
    val brand: String,
    val splitGesture: String,
    val extraSetting: String,
)

object OnboardingGuidePolicy {
    private val HARMONY_MAJOR_REGEX = Regex("(\\d+)(?:\\.\\d+)?")

    fun shouldAutoShowOnFirstLaunch(
        completed: Boolean,
        privilegeReady: Boolean,
        previouslyPaired: Boolean,
        preferRoot: Boolean,
    ): Boolean {
        if (completed || privilegeReady || previouslyPaired || preferRoot) return false
        return true
    }

    /**
     * Auto-advance from step 3 (AUTHORIZE) to step 4 (INSTALL_CORE) when privilege
     * transitions from disconnected -> connected on that step, while avoiding bouncing
     * forward if the user was already connected and intentionally tapped "上一步".
     */
    fun shouldAutoAdvanceFromAuthorize(
        step: OnboardingGuideStep,
        wasConnectedOnEnter: Boolean,
        isConnectedNow: Boolean,
    ): Boolean {
        return step == OnboardingGuideStep.AUTHORIZE && !wasConnectedOnEnter && isConnectedNow
    }

    fun computeChecklistState(
        privilegeReady: Boolean,
        coreInstallState: String?,
    ): OnboardingChecklistState {
        val coreInstalled = coreInstallState.equals("installed", ignoreCase = true) ||
            coreInstallState.equals("upgrade", ignoreCase = true)
        val remaining = (if (privilegeReady) 0 else 1) + (if (coreInstalled) 0 else 1)
        return OnboardingChecklistState(
            shouldShow = remaining > 0,
            privilegeDone = privilegeReady,
            coreDone = coreInstalled,
            remainingSteps = remaining,
        )
    }

    fun filterChannels(
        channels: List<ChannelEntry>,
        query: String,
        recommendedOnly: Boolean,
    ): List<ChannelEntry> {
        val q = query.trim().lowercase()
        val base = if (recommendedOnly) {
            channels.filter { it.hasCatalog || it.packageName == GamePackageCatalog.DEFAULT_PACKAGE }
                .ifEmpty { channels }
        } else {
            channels
        }
        if (q.isEmpty()) return base
        return base.filter {
            it.label.lowercase().contains(q) ||
                it.packageName.lowercase().contains(q) ||
                it.platform.lowercase().contains(q)
        }
    }

    fun recommendedAuthMethod(
        useRoot: Boolean,
        rootConnected: Boolean,
        rootBinaryDetected: Boolean,
        rootManagerDetected: Boolean,
        useShizuku: Boolean,
        shizukuReady: Boolean,
        isHarmonyDevice: Boolean = false,
    ): AuthGuideMethod {
        if (useRoot && rootConnected) return AuthGuideMethod.ROOT
        if (useShizuku && shizukuReady) return AuthGuideMethod.SHIZUKU
        if (rootBinaryDetected || rootManagerDetected) return AuthGuideMethod.ROOT
        if (isHarmonyDevice) return AuthGuideMethod.HARMONY_OS
        return AuthGuideMethod.WIRELESS_ADB
    }

    fun detectHarmonyDevice(
        manufacturer: String,
        brand: String,
        display: String,
        emuiVersion: String,
        harmonyVersion: String,
        extraHints: String = "",
        selectedPackage: String = "",
    ): HarmonyDeviceInfo {
        val mfr = manufacturer.trim().lowercase(Locale.ROOT)
        val br = brand.trim().lowercase(Locale.ROOT)
        val disp = display.trim()
        val emui = emuiVersion.trim()
        val hm = harmonyVersion.trim()
        val extra = extraHints.trim().lowercase(Locale.ROOT)
        val combined = "$mfr $br ${disp.lowercase(Locale.ROOT)} ${emui.lowercase(Locale.ROOT)} ${hm.lowercase(Locale.ROOT)} $extra"

        val hmMajor = HARMONY_MAJOR_REGEX.find(hm)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val containerMarker = combined.contains("zhuoyitong") ||
            combined.contains("droi") ||
            combined.contains("easyabroad") ||
            combined.contains("openharmony") ||
            combined.contains("ohos")
        val isNextContainer = (hmMajor != null && hmMajor >= 5) || containerMarker

        val isHuaweiBrand = mfr.contains("huawei") ||
            br.contains("huawei") ||
            combined.contains("harmony") ||
            emui.isNotEmpty() ||
            hm.isNotEmpty() ||
            selectedPackage.contains("huawei", ignoreCase = true)

        val isHarmonyOrHuawei = isHuaweiBrand || isNextContainer
        val versionLabel = when {
            isNextContainer && hm.isNotEmpty() -> "HarmonyOS $hm（卓易通兼容容器）"
            isNextContainer -> "纯血鸿蒙 5 / NEXT（卓易通）"
            hm.isNotEmpty() -> "HarmonyOS $hm"
            emui.isNotEmpty() -> emui
            isHuaweiBrand -> "华为 / 鸿蒙设备"
            else -> ""
        }
        val defaultGen = if (isNextContainer) {
            HarmonyGuideGeneration.NEXT_5_PLUS
        } else {
            HarmonyGuideGeneration.COMPAT_2_TO_4
        }
        val defaultPkg = when {
            GamePackageCatalog.isValidPackageName(selectedPackage) -> selectedPackage
            isHarmonyOrHuawei -> GamePackageCatalog.HUAWEI_DEFAULT_PACKAGE
            else -> GamePackageCatalog.DEFAULT_PACKAGE
        }
        return HarmonyDeviceInfo(
            isHarmonyOrHuawei = isHarmonyOrHuawei,
            isHarmonyNextContainer = isNextContainer,
            versionLabel = versionLabel,
            defaultGeneration = defaultGen,
            defaultTargetPackage = defaultPkg,
        )
    }

    fun detectCurrentHarmonyDevice(selectedPackage: String = ""): HarmonyDeviceInfo {
        val mfr = runCatching { Build.MANUFACTURER }.getOrNull().orEmpty()
        val brand = runCatching { Build.BRAND }.getOrNull().orEmpty()
        val display = runCatching { Build.DISPLAY }.getOrNull().orEmpty()
        val model = runCatching { Build.MODEL }.getOrNull().orEmpty()
        val fingerprint = runCatching { Build.FINGERPRINT }.getOrNull().orEmpty()
        val emui = readSystemProperty("ro.build.version.emui")
        val harmony = readSystemProperty("hw_sc.build.platform.version")
            .ifEmpty { readSystemProperty("ro.build.ohos.version") }
        val apiVer = readSystemProperty("hw_sc.build.os.apiversion")
        val prodName = readSystemProperty("ro.product.name")
        val extraHints = listOf(model, fingerprint, prodName, if (apiVer.isNotEmpty()) "ohos-api-$apiVer" else "")
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return detectHarmonyDevice(
            manufacturer = mfr,
            brand = brand,
            display = display,
            emuiVersion = emui,
            harmonyVersion = harmony,
            extraHints = extraHints,
            selectedPackage = selectedPackage,
        )
    }

    private fun readSystemProperty(key: String): String {
        return runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String)?.trim().orEmpty()
        }.getOrDefault("")
    }

    fun wirelessVendorTips(): List<WirelessVendorTip> = listOf(
        WirelessVendorTip(
            brand = "小米 / 红米（HyperOS / MIUI）",
            splitGesture = "上滑停顿进入多任务 → 长按「设置」卡片 → 点击分屏图标，下半屏选择「星枢启动器」（或点击顶部「小窗应用」）。",
            extraSetting = "开发者选项中请同时打开「USB 调试」和「USB 调试（安全设置）」，否则无线调试连接后可能提示权限不足。",
        ),
        WirelessVendorTip(
            brand = "OPPO / 一加 / 真我（ColorOS）",
            splitGesture = "多任务界面点击卡片右上角「⋮」→ 选择「分屏」或「浮窗」，让无线调试弹窗与星枢同屏显示。",
            extraSetting = "开发者选项底部建议开启「禁止权限监控」，配对过程保持连接同一个 Wi-Fi。",
        ),
        WirelessVendorTip(
            brand = "vivo / iQOO（OriginOS）",
            splitGesture = "多任务界面点击应用卡片右上角小箭头 → 选择「分屏」或「小窗」，将星枢放到另一半屏填入 6 位配对码。",
            extraSetting = "需先打开「开发者选项 → USB 调试」与「无线调试」，系统弹窗期间不要切回桌面。",
        ),
        WirelessVendorTip(
            brand = "华为 / 荣耀（HarmonyOS / MagicOS）",
            splitGesture = "从屏幕左/右边缘向内滑动停顿呼出智慧多窗侧边栏拖出「悬浮窗」，或在多任务界面右上角开启「分屏」。",
            extraSetting = "连点「关于手机 → HarmonyOS 版本」7 次开启开发者选项，并同时打开「USB 调试」与「仅充电模式下允许 ADB 调试」。纯血鸿蒙 5 / NEXT（卓易通）请直接切到上方「鸿蒙引导」页一键导出手动安装包。",
        ),
    )
}

/**
 * Pure JVM builder for the zero-permission HarmonyOS 5 / NEXT (Zhuoyitong) offline manual install archive.
 * Packs the SHA-256 verified core `__data`, all modular official `xingshu/plugins/xingshu.launcher.<id>.module` markers,
 * and a clear step-by-step README with dynamic target paths so HarmonyOS users never end up with 0 active modules.
 */
object HarmonyManualBundleBuilder {
    const val README_ENTRY_NAME = "华为鸿蒙手动安装说明.txt"
    const val CORE_ENTRY_NAME = "__data"
    private val SAFE_VERSION_CHARS = Regex("[^A-Za-z0-9._-]")

    data class BuildSummary(
        val zipBytes: Long,
        val moduleCount: Int,
        val targetPackage: String,
        val targetFilePath: String,
        val bundleDirPath: String,
        val pluginsPath: String,
    )

    fun modularOfficialIds(modules: List<OfficialModulesCatalog.OfficialModule>): List<String> {
        val out = ArrayList<String>(modules.size)
        val seen = LinkedHashSet<String>()
        for (mod in modules) {
            val id = mod.id.trim().lowercase(Locale.ROOT)
            if (id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID) continue
            if (OfficialModulesCatalog.DESKTOP_ONLY_IDS.contains(id)) continue
            if (OfficialModulesCatalog.RETIRED_IDS.contains(id)) continue
            if (!OfficialModulesCatalog.isSafeId(id)) continue
            if (seen.add(id)) out.add(id)
        }
        return out
    }

    fun suggestedZipFileName(runtimeVersion: String): String {
        val shortVer = CoreRuntimeSpec.formatShortVersion(runtimeVersion).ifBlank { "latest" }
        val clean = SAFE_VERSION_CHARS.replace(shortVer, "_").trim('_').ifBlank { "latest" }
        return "XingShu_HarmonyOS_${clean}.zip"
    }

    fun buildReadmeText(
        targetPackage: String,
        runtimeVersion: String,
        gameVersion: String,
        resourceVersion: String,
        bundleRelativePath: String,
        patchSha256: String,
        moduleIds: List<String>,
    ): String {
        val validPkg = if (GamePackageCatalog.isValidPackageName(targetPackage)) {
            targetPackage
        } else {
            GamePackageCatalog.HUAWEI_DEFAULT_PACKAGE
        }
        val channel = GamePackageCatalog.classifyPackage(validPkg)
        val targetFile = GamePackageCatalog.harmonyCompatTargetPath(validPkg, bundleRelativePath)
        val bundleDir = GamePackageCatalog.harmonyCompatBundleDir(validPkg, bundleRelativePath)
        val filesRoot = GamePackageCatalog.harmonyCompatFilesHint(validPkg)
        val pluginsDir = GamePackageCatalog.harmonyCompatPluginsPath(validPkg)
        return buildString {
            appendLine("=== 星枢 · 华为纯血鸿蒙 5 / NEXT（卓易通）手动安装包 ===")
            appendLine("核心版本：$runtimeVersion（适配游戏 $gameVersion · 资源 $resourceVersion）")
            appendLine("目标渠道：${channel.label}（$validPkg）")
            appendLine("核心 __data SHA-256：${patchSha256.lowercase(Locale.ROOT)}")
            appendLine("内置官方功能模块开关：${moduleIds.size} 项（已全部打包在 xingshu/plugins/）")
            appendLine()
            appendLine("【安装步骤（全程仅用鸿蒙自带「文件管理」，无需电脑 / Root / 无线调试）】")
            appendLine("1. 先打开一次《吉星派对》，完成官方资源更新并进入大厅，然后彻底关闭游戏后台。")
            appendLine("2. 在鸿蒙「文件管理」中解压本压缩包，确认解压出 __data 文件与 xingshu 文件夹。")
            appendLine("3. 打开下方目录，先把原有的 __data 复制到别处留作原版备份，再用压缩包内的 __data 覆盖同名文件：")
            appendLine("   $bundleDir")
            appendLine("   （完整目标文件路径：$targetFile）")
            appendLine("4. 将压缩包内的整个 xingshu 文件夹复制到下方目录并选择合并覆盖（使 xingshu/plugins/*.module 生效）：")
            appendLine("   $filesRoot")
            appendLine("   （复制完成后应存在目录：$pluginsDir）")
            appendLine("5. 重新启动《吉星派对》，进入大厅即可看到星枢悬浮球，点击悬浮球可随时按需开关每一项功能。")
            appendLine()
            appendLine("【后续更新提醒】")
            appendLine("首次安装成功后，游戏内已内置星枢免权限直连热更新，后续出新版本时在大厅弹窗直接点击更新即可，无需再次手动替换文件。")
            appendLine("若使用的是 TapTap 官服而非华为渠道，请将路径中的包名改为 com.feimo.astralparty。")
        }.replace("\r\n", "\n").replace("\n", "\r\n")
    }

    fun writeManualBundleZip(
        output: OutputStream,
        candidateBundleFile: File,
        targetPackage: String,
        runtimeVersion: String,
        gameVersion: String,
        resourceVersion: String,
        bundleRelativePath: String,
        patchSha256: String,
        modules: List<OfficialModulesCatalog.OfficialModule>,
    ): BuildSummary {
        val validPkg = if (GamePackageCatalog.isValidPackageName(targetPackage)) {
            targetPackage
        } else {
            GamePackageCatalog.HUAWEI_DEFAULT_PACKAGE
        }
        val moduleIds = modularOfficialIds(modules)
        val readmeBytes = buildReadmeText(
            targetPackage = validPkg,
            runtimeVersion = runtimeVersion,
            gameVersion = gameVersion,
            resourceVersion = resourceVersion,
            bundleRelativePath = bundleRelativePath,
            patchSha256 = patchSha256,
            moduleIds = moduleIds,
        ).toByteArray(StandardCharsets.UTF_8)

        var countedBytes = 0L
        val countingOut = object : OutputStream() {
            override fun write(b: Int) {
                output.write(b)
                countedBytes += 1L
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                output.write(b, off, len)
                countedBytes += len.toLong()
            }

            override fun flush() = output.flush()
            override fun close() = output.close()
        }

        ZipOutputStream(countingOut).use { zos ->
            // __data is already UnityFS LZ4-compressed; speed level keeps phone export under 1s.
            zos.setLevel(Deflater.BEST_SPEED)

            // 1. Core framework payload named `__data` directly (no rename needed)
            zos.putNextEntry(ZipEntry(CORE_ENTRY_NAME))
            FileInputStream(candidateBundleFile).use { input ->
                val buf = ByteArray(65536)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    zos.write(buf, 0, n)
                }
            }
            zos.closeEntry()

            // 2. Official modular `.module` switch markers under xingshu/plugins/
            for (id in moduleIds) {
                zos.putNextEntry(ZipEntry("xingshu/plugins/xingshu.launcher.$id.module"))
                zos.write("xingshu-module-v1:$id\n".toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            // 3. Human-readable step-by-step guide with exact paths & SHA-256
            zos.putNextEntry(ZipEntry(README_ENTRY_NAME))
            zos.write(readmeBytes)
            zos.closeEntry()
            zos.finish()
        }

        return BuildSummary(
            zipBytes = countedBytes,
            moduleCount = moduleIds.size,
            targetPackage = validPkg,
            targetFilePath = GamePackageCatalog.harmonyCompatTargetPath(validPkg, bundleRelativePath),
            bundleDirPath = GamePackageCatalog.harmonyCompatBundleDir(validPkg, bundleRelativePath),
            pluginsPath = GamePackageCatalog.harmonyCompatPluginsPath(validPkg),
        )
    }
}
