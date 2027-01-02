package app.xingshu.installer

import android.app.Activity
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.muntashirakon.adb.android.AdbMdns
import org.json.JSONArray
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern
import javax.net.ssl.HttpsURLConnection

data class ChannelEntry(
    val packageName: String,
    val label: String,
    val platform: String,
    val versionName: String,
    val hasCatalog: Boolean,
    val running: Boolean,
    val installState: String,
    val resolvedRel: String,
    val installedRuntimeVersion: String = "",
    val installedSha256: String = "",
)

data class InstalledModEntry(
    val id: String,
    val name: String,
    val version: String,
    val sha256: String,
    val installKind: String,
    val declaredCount: Int,
    val presentCount: Int,
    val modImgCount: Int = 0,
    val bundleCount: Int = 0,
    val pluginCount: Int = 0,
) {
    fun isXspkgModule(): Boolean = installKind.equals("xspkg", ignoreCase = true)
    fun isBundleMod(): Boolean = installKind.equals("bundle_mod", ignoreCase = true) || bundleCount > 0
    fun isPluginMod(): Boolean = installKind.equals("plugin_mod", ignoreCase = true) || pluginCount > 0
    fun isSkinPack(): Boolean = installKind.equals("skin_pack", ignoreCase = true)
}

data class RuntimeProgressState(
    val active: Boolean = false,
    val received: Long = 0L,
    val total: Long = 0L,
    val speed: Long = 0L,
    val stage: String = "",
)

data class ModProgressState(
    val modId: String = "",
    val received: Long = 0L,
    val total: Long = 0L,
    val speed: Long = 0L,
    val stage: String = "",
)

data class ConflictPrompt(
    val packageName: String,
    val hash: String,
    val summary: String,
)

data class ManualCorePrompt(
    val packageName: String,
    val channelLabel: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val stagedFile: File,
)

data class LobbyBgMediaEntry(
    val name: String,
    val kind: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
)

data class LobbyBgConfigState(
    val enabled: Boolean = false,
    val selectedFile: String = "",
    val syncSubPanels: Boolean = false,
    val randomOnLobby: Boolean = false,
    val fillMode: String = "cover",
    val brightness: Float = 1.0f,
    val speed: Float = 1.0f,
    val muted: Boolean = true,
    val volume: Float = 0.70f,
    val muteVanillaBgm: Boolean = false,
)

data class CustomFontFileEntry(
    val name: String,
    val sizeBytes: Long,
)

data class HomeUiDebugState(
    val hideVanillaBgAnim: Boolean = false,
    val compactLobbyBadges: Boolean = false,
    val showDebugOutline: Boolean = false,
    val customHudOpacity: Int = 100,
    val hideLobbyAds: Boolean = false,
)

data class CustomizeTuningState(
    val activeCardProfile: String? = null,
    val cardProfiles: List<String> = emptyList(),
    val activeAudioProfile: String? = null,
    val audioProfiles: List<String> = emptyList(),
    val activeCharacterProfile: String? = null,
    val characterProfiles: List<String> = emptyList(),
    val selectedFontFamily: String? = null,
    val selectedFontFile: String? = null,
    val fontCjkOnly: Boolean = false,
    val fontReplaceHeadings: Boolean = true,
    val homeUiDebug: HomeUiDebugState = HomeUiDebugState(),
)

data class SpeedEngineState(
    val bundleState: String = "unverified",
    val enabled: Boolean = false,
    val scale: Float = 3.0f,
    val protectThinking: Boolean = true,
    val gameRunning: Boolean = false,
    val runtimeAlive: Boolean = false,
    val runtimeEnabled: Boolean = false,
    val runtimeScale: Float = 1.0f,
    val protectedTimers: Long = 0L,
    val catalogVersion: String = "",
    val gameVersion: String = "",
    val hasBackup: Boolean = false,
    val microDllInstalled: Boolean = false,
    val notice: String = "",
)

@Stable
internal class AppController(private val activity: Activity) {
    private val appContext: Context = activity.applicationContext
    private val prefs: SharedPreferences = activity.getPreferences(Context.MODE_PRIVATE)

    private val worker = Executors.newSingleThreadExecutor()
    private val workshopWorker = Executors.newCachedThreadPool()
    private val authWorker = Executors.newSingleThreadExecutor()
    private val updateWorker = Executors.newSingleThreadExecutor()
    private val thumbWorker = Executors.newFixedThreadPool(3)
    private val updateTaskActive = AtomicBoolean(false)

    private val thumbCache = object : LruCache<String, ImageBitmap>(24) {}
    private val thumbPending = mutableSetOf<String>()

    var activeTab by mutableStateOf(NavTab.HOME)
    val subPages = mutableStateListOf<SubPage>()
    val currentSubPage: SubPage?
        get() = subPages.lastOrNull()
    var showAccountMenu by mutableStateOf(false)
    var showChannelSheet by mutableStateOf(false)
    var snackbarMessage by mutableStateOf<String?>(null)
    var snackbarAction by mutableStateOf<SnackbarAction?>(null)

    // Transport & privilege state
    var useRoot by mutableStateOf(false)
    var rootConnected by mutableStateOf(false)
    var rootConnecting by mutableStateOf(false)
    var rootBinaryDetected by mutableStateOf(RootInstaller.isSuBinaryPresent())
    var rootManagerPackage by mutableStateOf<String?>(null)
    var rootManagerLabel by mutableStateOf<String?>(null)
    var rootStatusMessage by mutableStateOf("")
    var rootStatusError by mutableStateOf(false)
    private var rootInstaller: RootInstaller? = null
    var useShizuku by mutableStateOf(false)
    var bindingShizuku by mutableStateOf(false)
    var remoteBinder by mutableStateOf<IInstaller?>(null)
    var shizukuStatusMessage by mutableStateOf("")
    var shizukuStatusError by mutableStateOf(false)
    var shizukuModeLabel by mutableStateOf("")
    var shizukuInstalled by mutableStateOf(false)
    var shizukuBinderAlive by mutableStateOf(false)
    private var shizukuShellInstaller: ShizukuShellInstaller? = null
    private val shizukuBindGeneration = AtomicInteger(0)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingShizukuTimeout: Runnable? = null
    private var localAdb: LocalAdbInstaller? = null
    var adbConnected by mutableStateOf(false)
    var connectedHost by mutableStateOf("127.0.0.1")
    var discoveredConnectPort by mutableIntStateOf(-1)
    var discoveredPairingPort by mutableIntStateOf(-1)
    private var discoveredConnectHost: String? = null
    private var lastAutoTriedPort: Int = -1
    @Volatile private var connectDiscoveryLatch: CountDownLatch? = null

    var connectionPortInput by mutableStateOf("")
    var pairingPortInput by mutableStateOf("")
    var pairingCodeInput by mutableStateOf("")
    var showConnectSheet by mutableStateOf(false)
    var wirelessStatusMessage by mutableStateOf("")
    var wirelessStatusError by mutableStateOf(false)

    // First-run onboarding wizard & split-screen guide state
    var showOnboardingWizard by mutableStateOf(false)
    var onboardingStep by mutableIntStateOf(0)
    var onboardingAuthMethod by mutableStateOf(AuthGuideMethod.WIRELESS_ADB.id)
    var harmonyDeviceInfo by mutableStateOf(
        OnboardingGuidePolicy.detectCurrentHarmonyDevice(GamePackageCatalog.DEFAULT_PACKAGE)
    )
    var harmonyGuideGen by mutableStateOf(harmonyDeviceInfo.defaultGeneration.id)
    var harmonyTargetPackage by mutableStateOf(harmonyDeviceInfo.defaultTargetPackage)
    var harmonyExporting by mutableStateOf(false)
    var harmonyExportPath by mutableStateOf("")
    var harmonyExportStatus by mutableStateOf("")
    var harmonyExportError by mutableStateOf(false)

    private var connectMdns: AdbMdns? = null
    private var legacyConnectMdns: AdbMdns? = null
    private var pairingMdns: AdbMdns? = null

    // Busy / log / diagnostics
    var busy by mutableStateOf(false)
    var modTaskBusy by mutableStateOf(false)
    var batchModsBusy by mutableStateOf(false)
    var nativeAntiCensorEnabled by mutableStateOf(false)
    var nativeAntiCensorBusy by mutableStateOf(false)
    var speedEngine by mutableStateOf(
        SpeedEngineState(
            scale = prefs.getFloat("speedEngineScale", 3.0f).coerceIn(1.0f, 10.0f),
            protectThinking = prefs.getBoolean("speedEngineProtectThinking", true),
        )
    )
    var speedEngineBusy by mutableStateOf(false)
    var statusText by mutableStateOf("就绪：可直接启动官方原版游戏；连接授权后可按需安装官方插件或功能模组。")
    var lastResultText by mutableStateOf("")
    var logExpanded by mutableStateOf(false)
    val logs = mutableStateListOf<String>()
    var runtimeProgress by mutableStateOf(RuntimeProgressState())
    var conflictPrompt by mutableStateOf<ConflictPrompt?>(null)
    var manualCorePrompt by mutableStateOf<ManualCorePrompt?>(null)
    var cacheBytes by mutableLongStateOf(0L)
    var coreSpec by mutableStateOf(CoreRuntimeSpec.embedded())
    @Volatile private var lastShizukuSpecJson: String? = null

    // Game channels
    val channels = mutableStateListOf<ChannelEntry>()
    var selectedPackageName by mutableStateOf(GamePackageCatalog.DEFAULT_PACKAGE)

    // Official modular switches + installed workshop mods
    val officialModuleStates = mutableStateMapOf<String, String>()
    val legacyModuleIds = mutableStateListOf<String>()
    val installedMods = mutableStateListOf<InstalledModEntry>()
    val downloadedModLibrary = mutableStateListOf<CachedModEntry>()
    private var pendingCachedModHintAfterConnect = false
    var activeModuleCount by mutableIntStateOf(0)
    var totalModPngCount by mutableIntStateOf(0)
    var totalModBundleCount by mutableIntStateOf(0)

    // Workshop & Mods sub-tab state
    val workshopMods = mutableStateListOf<AndroidWorkshopClient.WorkshopMod>()
    val officialModules: List<OfficialModulesCatalog.OfficialModule> by derivedStateOf {
        OfficialModulesCatalog.resolveActiveModules(coreSpec.officialModules, workshopMods.toList())
    }
    var workshopLoading by mutableStateOf(false)
    var workshopError by mutableStateOf("")
    var workshopLastSyncTime by mutableStateOf("")
    @Volatile private var lastWorkshopFetchMs: Long = 0L
    var modsSubTab by mutableStateOf("official")
    var modProgress by mutableStateOf(ModProgressState())
    val thumbnails = mutableStateMapOf<String, ImageBitmap>()
    var pendingWorkshopPromptMod by mutableStateOf<AndroidWorkshopClient.WorkshopMod?>(null)
    var workshopDetailMod by mutableStateOf<AndroidWorkshopClient.WorkshopMod?>(null)
    var workshopKindFilter by mutableStateOf("all")

    // XingShu Platform Account & Emote Reactions
    // Read right away: a link may open the feedback page before the rest of [initialize] is done.
    var platformToken by mutableStateOf(prefs.getString("platformToken", "") ?: "")
    var platformUser by mutableStateOf<PlatformAccountClient.PlatformUser?>(null)
    var platformAuthBusy by mutableStateOf(false)
    var platformAuthError by mutableStateOf("")
    var showPlatformLoginDialog by mutableStateOf(false)
    val platformUserReactions = mutableStateMapOf<String, List<String>>()
    var reactionBusyModId by mutableStateOf<String?>(null)
    var emotePickerMod by mutableStateOf<AndroidWorkshopClient.WorkshopMod?>(null)
    var pendingReactionAfterLogin by mutableStateOf<Pair<AndroidWorkshopClient.WorkshopMod, String>?>(null)
    val emoteBitmaps = mutableStateMapOf<String, ImageBitmap>()
    val emoteFiles = mutableStateMapOf<String, File>()
    private val emoteMemCache = object : LruCache<String, ImageBitmap>(120) {}
    private val emotePending = mutableSetOf<String>()

    // Mod Presets (Desktop Hub 1:1 port)
    val modPresets = mutableStateListOf<ModPreset>()
    var activePresetId by mutableStateOf<String?>(null)
    var modSearchQuery by mutableStateOf("")

    // Appearance & Game Customize state
    var themeId by mutableStateOf(ThemePalette.DEFAULT_THEME_ID)
    var customThemeHex by mutableStateOf(ThemePalette.DEFAULT_CUSTOM_HEX)
    var brightnessMode by mutableStateOf(ThemeBrightnessMode.SYSTEM)
    var wallpaperBitmap by mutableStateOf<ImageBitmap?>(null)
    var wallpaperAlpha by mutableFloatStateOf(0.28f)
    var wallpaperBlur by mutableFloatStateOf(24f)
    var customizeSection by mutableStateOf("lobbybg")
    var customizeLoading by mutableStateOf(false)
    var customizeBusy by mutableStateOf(false)
    var customizeProgressText by mutableStateOf("")
    var lobbyBgDir by mutableStateOf("")
    var lobbyBgConfig by mutableStateOf(LobbyBgConfigState())
    val lobbyBgFiles = mutableStateListOf<LobbyBgMediaEntry>()
    val lobbyBgPreviews = mutableStateMapOf<String, ImageBitmap>()
    var cardArtDir by mutableStateOf("")
    var cardArtConfig by mutableStateOf(CardArtPolicy.ConfigState())
    val cardArtFiles = mutableStateListOf<CardArtPolicy.MediaFile>()
    val cardArtPreviews = mutableStateMapOf<String, ImageBitmap>()
    private var pendingCardArtBindKey: String? = null
    var customizeTuning by mutableStateOf(CustomizeTuningState())
    val customFontFiles = mutableStateListOf<CustomFontFileEntry>()
    var fontsDir by mutableStateOf("")

    // Data, Codex & Hot Heroes (Desktop Hub Data tab)
    val codexBundle: CodexBundle by lazy { CodexCatalog.load(appContext) }
    val hotHeroes = mutableStateListOf<HotHeroItem>()
    var hotHeroesLoading by mutableStateOf(false)
    var careerStats by mutableStateOf(CareerStatsSummary())
    @Volatile private var lastHotHeroesFetchMs: Long = 0L

    // Auth / Cloud session
    var boundSession by mutableStateOf<MobileAuthHub.BoundAccount?>(null)
    var cloudSummary by mutableStateOf("")
    var authBusy by mutableStateOf(false)
    var webLoginUrl by mutableStateOf("")
    var qqLinkInput by mutableStateOf("")
    var pendingQqHandoff by mutableStateOf("")
    var pendingQqRequester by mutableStateOf("")
    val detectedTokens = mutableStateListOf<BnSdkTokenExtractor.ChannelToken>()
    var selectedTokenIndex by mutableIntStateOf(0)
    var authStatusText by mutableStateOf("")
    var packetCaptureRunning by mutableStateOf(false)
    var packetCaptureStatusText by mutableStateOf("")
    var packetCaptureInspectedCount by mutableIntStateOf(0)
    @Volatile private var webPollCancelled = false
    @Volatile private var appInForeground = true
    private val webPollGeneration = AtomicInteger(0)
    private val webPollWakeLock = Object()
    private val pendingModuleToggles = LinkedHashMap<String, Boolean>()
    private val pendingModuleRollback = LinkedHashMap<String, String?>()
    private var pendingModuleFlushRunnable: Runnable? = null
    private var moduleFlushInFlight = false

    // Updates
    var previewUpdates by mutableStateOf(false)
    var availableUpdate by mutableStateOf<ReleaseUpdates.Update?>(null)
    var showUpdateModal by mutableStateOf(false)
    var updateDownloading by mutableStateOf(false)
    var updateVerifying by mutableStateOf(false)
    var updateProgressPct by mutableIntStateOf(0)
    var updateStatusText by mutableStateOf("点击检查是否存在官方版本更新")

    @Volatile private var disposed = false
    var onPickLocalArchiveRequest: (() -> Unit)? = null
    var onPickManualCoreRequest: (() -> Unit)? = null
    var onPickWallpaperRequest: (() -> Unit)? = null
    var onPickLobbyBgImageRequest: (() -> Unit)? = null
    var onPickLobbyBgVideoRequest: (() -> Unit)? = null
    var onPickCardArtImageRequest: (() -> Unit)? = null
    var onPickCustomFontRequest: (() -> Unit)? = null
    var onExportLogRequest: ((String) -> Unit)? = null
    val help = HelpCenter(activity, prefs, this)
    var onRequestVpnConsent: ((Intent) -> Unit)? = null

    private val captureStoreListener = ChannelCaptureStore.Listener {
        activity.runOnUiThread {
            if (!disposed) syncPacketCaptureStateFromStore()
        }
    }

    private val shizukuServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, InstallerService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("installer")
        .debuggable(false)
        .version(BuildConfig.VERSION_CODE)

    private val shizukuReceived = Shizuku.OnBinderReceivedListener {
        activity.runOnUiThread {
            shizukuBinderAlive = safeShizukuPing()
            if (shizukuBinderAlive && shizukuStatusError && remoteBinder == null) {
                shizukuStatusError = false
                shizukuStatusMessage = "已检测到 Shizuku 服务在线，可点击下方按钮连接。"
            }
            appendLog("检测到 Shizuku 服务在线。")
        }
    }

    private val shizukuDead = Shizuku.OnBinderDeadListener {
        activity.runOnUiThread {
            cancelShizukuBindTimeout()
            shizukuBindGeneration.incrementAndGet()
            try { shizukuShellInstaller?.close() } catch (_: Throwable) {}
            shizukuShellInstaller = null
            remoteBinder = null
            lastShizukuSpecJson = null
            bindingShizuku = false
            shizukuBinderAlive = false
            shizukuModeLabel = ""
            if (useShizuku) {
                shizukuStatusError = true
                shizukuStatusMessage = "Shizuku 服务连接已断开，请确认 Shizuku 正在后台运行后重新连接。"
            }
            appendLog("Shizuku 服务连接已断开。")
        }
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        activity.runOnUiThread {
            if (disposed) return@runOnUiThread
            if (result == PackageManager.PERMISSION_GRANTED) {
                shizukuStatusError = false
                shizukuStatusMessage = "Shizuku 已授予权限，正在建立特权通道…"
                connectShizuku()
            } else {
                bindingShizuku = false
                useShizuku = false
                shizukuStatusError = true
                shizukuStatusMessage = "未授予 Shizuku 权限，请打开 Shizuku →「已授权应用」开启星枢启动器后重试。"
                toast("未授予 Shizuku 权限，请在 Shizuku 应用管理中允许星枢。")
            }
        }
    }

    private val shizukuConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                val current = remoteBinder
                if (current is ShizukuShellInstaller && current.connected() && !bindingShizuku) {
                    return@runOnUiThread
                }
                cancelShizukuBindTimeout()
                remoteBinder = IInstaller.Stub.asInterface(binder)
                lastShizukuSpecJson = null
                useShizuku = true
                bindingShizuku = false
                shizukuStatusError = false
                shizukuModeLabel = "UserService"
                shizukuStatusMessage = "Shizuku 特权服务已就绪。"
                showConnectSheet = false
                appendLog("Shizuku 授权通道已就绪（UserService）。")
                pendingCachedModHintAfterConnect = true
                scanPackagesAndInspect()
                refreshInstalledModsAsync()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            activity.runOnUiThread {
                if (remoteBinder is ShizukuShellInstaller) return@runOnUiThread
                remoteBinder = null
                lastShizukuSpecJson = null
                bindingShizuku = false
                shizukuModeLabel = ""
            }
        }
    }

    fun initialize(initialIntent: Intent?) {
        boundSession = MobileAuthHub.loadSession(prefs)
        val savedPkg = prefs.getString("selectedPackageName", GamePackageCatalog.DEFAULT_PACKAGE)
        if (GamePackageCatalog.isValidPackageName(savedPkg)) {
            selectedPackageName = savedPkg!!
        }
        themeId = prefs.getString("themeId", ThemePalette.DEFAULT_THEME_ID) ?: ThemePalette.DEFAULT_THEME_ID
        customThemeHex = ThemePalette.normalizeHex(prefs.getString("customThemeHex", ThemePalette.DEFAULT_CUSTOM_HEX))
        brightnessMode = ThemeBrightnessMode.fromPref(
            prefs.getString("brightnessMode", if (prefs.getBoolean("customThemeDark", false)) "dark" else "system")
        )
        wallpaperAlpha = prefs.getFloat("wallpaperAlpha", 0.28f).coerceIn(0.08f, 0.72f)
        wallpaperBlur = prefs.getFloat("wallpaperBlur", 24f).coerceIn(0f, 100f)
        modPresets.clear()
        modPresets.addAll(ModPresetStore.parseJson(prefs.getString(ModPresetStore.PREF_KEY_PRESETS, null)))
        activePresetId = prefs.getString(ModPresetStore.PREF_KEY_ACTIVE_ID, null)?.takeIf { id ->
            modPresets.any { it.id == id }
        }
        downloadedModLibrary.clear()
        downloadedModLibrary.addAll(DownloadedModLibraryStore.load(DownloadedModLibraryStore.storeFile(appContext.filesDir)))
        connectionPortInput = prefs.getString("connectionPort", "") ?: ""
        previewUpdates = prefs.getBoolean("previewUpdates", false)

        loadSavedWallpaperAsync()
        refreshCacheBytes()
        scanOfflinePackages()
        refreshRootEnvironment()
        val preferRoot = prefs.getBoolean("preferRootMode", false)
        harmonyDeviceInfo = OnboardingGuidePolicy.detectCurrentHarmonyDevice(selectedPackageName)
        harmonyGuideGen = harmonyDeviceInfo.defaultGeneration.id
        harmonyTargetPackage = harmonyDeviceInfo.defaultTargetPackage
        val previouslyPaired = prefs.getBoolean("wirelessPaired", false) ||
            !prefs.getString("connectionPort", "").isNullOrEmpty()
        onboardingAuthMethod = OnboardingGuidePolicy.recommendedAuthMethod(
            useRoot = useRoot,
            rootConnected = rootConnected,
            rootBinaryDetected = rootBinaryDetected,
            rootManagerDetected = rootManagerPackage != null,
            useShizuku = useShizuku,
            shizukuReady = remoteBinder != null,
            isHarmonyDevice = harmonyDeviceInfo.isHarmonyOrHuawei,
        ).id
        if (OnboardingGuidePolicy.shouldAutoShowOnFirstLaunch(
                completed = prefs.getBoolean("onboardingCompleted", false),
                privilegeReady = isPrivilegeReady(),
                previouslyPaired = previouslyPaired,
                preferRoot = preferRoot,
            )
        ) {
            onboardingStep = OnboardingGuideStep.WELCOME.index
            showOnboardingWizard = true
        }
        if (preferRoot && (rootBinaryDetected || rootManagerPackage != null)) {
            trySilentRootConnect()
        }

        try {
            Shizuku.addBinderReceivedListenerSticky(shizukuReceived)
            Shizuku.addBinderDeadListener(shizukuDead)
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        } catch (_: Throwable) {
        }
        refreshShizukuEnvironment()

        ChannelCaptureStore.addListener(captureStoreListener)
        syncPacketCaptureStateFromStore()
        handleIntent(initialIntent)
        worker.execute {
            try {
                val previous = coreSpec
                val resolved = resolveCoreSpecBlocking(forceRefresh = true)
                val specChanged = resolved.patchSha256 != previous.patchSha256 || resolved.runtimeVersion != previous.runtimeVersion
                val privConnected = (rootInstaller?.connected() == true) || (localAdb?.connected() == true) || (remoteBinder != null) || isPrivilegeReady()
                val needsRescan = privConnected && (specChanged || channels.any { it.installState == "installed" && it.installedRuntimeVersion.isEmpty() })
                if (needsRescan) {
                    syncCoreSpecToPrivilegeBlocking(resolved)
                    val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                    val modJson = withPrivilegeBlocking({ it.listInstalledMods(selectedPackageName) }, { it.listInstalledMods(selectedPackageName) }, { it.listInstalledMods(selectedPackageName) })
                    activity.runOnUiThread {
                        if (disposed) return@runOnUiThread
                        applyScannedPackages(scanJson, resolved)
                        applyListedMods(modJson)
                        val ch = selectedChannel()
                        if (ch?.installState == "upgrade") {
                            val fromVer = ch.installedRuntimeVersion.ifEmpty { "旧版星枢" }
                            appendLog("检测到核心框架更新：$fromVer -> ${resolved.runtimeVersion}")
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        refreshWorkshopAsync()
        checkAssistantUpdate(silent = true)

        if (boundSession != null) {
            refreshCloudAccountAsync()
        }
        if (platformToken.isNotBlank()) {
            refreshPlatformAccountAsync()
        } else {
            loadGuestReactionsMultiIntoState()
        }
    }

    fun onStart() {
        appInForeground = true
        startMdnsDiscovery()
    }

    fun onStop() {
        appInForeground = false
        stopMdnsDiscovery()
    }

    fun onResume() {
        appInForeground = true
        syncPacketCaptureStateFromStore()
        refreshRootEnvironment()
        refreshShizukuEnvironment()
        if (useRoot && rootConnected && rootInstaller?.connected() == false) {
            rootConnected = false
        }
        if (useShizuku && remoteBinder is ShizukuShellInstaller && (remoteBinder as ShizukuShellInstaller).connected().not()) {
            remoteBinder = null
            shizukuModeLabel = ""
        }
        if (!useRoot && !useShizuku && adbConnected && localAdb?.connected() == false) {
            adbConnected = false
            startMdnsDiscovery()
        }
        if (prefs.getBoolean("waitingInstallPermission", false)) {
            prefs.edit().putBoolean("waitingInstallPermission", false).apply()
            requestInstallPendingUpdateApk()
        }
        resumePendingWebAuthIfNeeded(forceImmediateForegroundPoll = true)
        if (activeTab == NavTab.MODS && modsSubTab == "workshop") {
            refreshWorkshopIfStale(10_000L)
        }
        if (activeTab == NavTab.DATA) {
            refreshHotHeroesIfStale()
        }
        if (isPrivilegeReady() && !speedEngineBusy) {
            refreshSpeedEngineStatusAsync()
        }
        checkGameVersions()
        refreshCoreSpecIfStaleAsync()
        help.onResume()
    }

    /** Game versions a rescan was already done for, as the system spells them. */
    private val scannedVersions = HashMap<String, String>()

    /** The game may have been updated in its store while the launcher stayed open. */
    private fun checkGameVersions() {
        val changed = GameVersionCheck.changed(channels, scannedVersions) { pkg ->
            try {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(pkg, 0).versionName
            } catch (_: Exception) {
                null
            }
        }
        when (GameVersionCheck.stepFor(changed, isPrivilegeReady(), busy)) {
            GameVersionCheck.Step.NOTHING -> Unit
            GameVersionCheck.Step.UPDATE_VERSIONS -> {
                val next = GameVersionCheck.updated(channels, changed)
                channels.clear()
                channels.addAll(next)
            }
            GameVersionCheck.Step.RESCAN -> worker.execute {
                if (disposed || busy) return@execute
                try {
                    val spec = resolveCoreSpecBlocking(forceRefresh = false)
                    syncCoreSpecToPrivilegeBlocking(spec)
                    val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                    activity.runOnUiThread {
                        if (disposed) return@runOnUiThread
                        applyScannedPackages(scanJson, spec)
                        if (MiniJson.stringField(MiniJson.parseObject(scanJson), "error").isEmpty()) scannedVersions.putAll(changed)
                    }
                    refreshInstalledModsAsync()
                } catch (_: Exception) {
                    // Still different, so the next return into the launcher tries again.
                }
            }
        }
    }

    /** Only asks for the manifest; [resolveCoreSpecBlocking] has the game scanned again when that is needed. */
    private fun refreshCoreSpecIfStaleAsync() {
        if (disposed || busy) return
        worker.execute {
            if (disposed || busy) return@execute
            try {
                resolveCoreSpecBlocking(forceRefresh = false)
            } catch (_: Exception) {
            }
        }
    }

    /** The manifest the last scan went by, and whether a scan for a newer one is under way. */
    private var scannedSpec: CoreRuntimeSpec? = null
    private var rescanning = false

    private fun scanOutdated(): Boolean =
        !disposed && !rescanning && isPrivilegeReady() && GameVersionCheck.outdated(scannedSpec, coreSpec, channels)

    /** When it is skipped or fails, the next look at the manifest asks again. */
    private fun rescanIfOutdated() {
        if (busy || batchModsBusy || !scanOutdated()) return
        val spec = coreSpec
        rescanning = true
        worker.execute {
            val scanJson = try {
                if (disposed || busy || batchModsBusy) {
                    null
                } else {
                    syncCoreSpecToPrivilegeBlocking(spec)
                    withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                }
            } catch (_: Exception) {
                null
            }
            activity.runOnUiThread {
                rescanning = false
                if (!disposed && scanJson != null) applyScannedPackages(scanJson, spec)
            }
        }
    }

    fun dispose() {
        disposed = true
        help.dispose()
        webPollCancelled = true
        ChannelCaptureStore.removeListener(captureStoreListener)
        stopMdnsDiscovery()
        try {
            Shizuku.removeBinderReceivedListener(shizukuReceived)
            Shizuku.removeBinderDeadListener(shizukuDead)
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        } catch (_: Throwable) {
        }
        val currentLocal = localAdb
        val currentRoot = rootInstaller
        val currentShizukuShell = shizukuShellInstaller
        val shouldUnbindShizuku = remoteBinder != null && remoteBinder !is ShizukuShellInstaller
        cancelShizukuBindTimeout()
        shizukuBindGeneration.incrementAndGet()
        try {
            Executors.newSingleThreadExecutor().apply {
                execute {
                    try { currentLocal?.close() } catch (_: Exception) {}
                    try { currentRoot?.close() } catch (_: Exception) {}
                    try { currentShizukuShell?.close() } catch (_: Exception) {}
                    try {
                        if (shouldUnbindShizuku && Shizuku.pingBinder()) {
                            Shizuku.unbindUserService(shizukuServiceArgs, shizukuConnection, true)
                        }
                    } catch (_: Exception) {}
                    shutdown()
                }
            }
        } catch (_: Throwable) {
        }
        worker.shutdownNow()
        workshopWorker.shutdownNow()
        authWorker.shutdownNow()
        updateWorker.shutdownNow()
        thumbWorker.shutdownNow()
    }

    fun isPrivilegeReady(): Boolean =
        (useRoot && rootConnected) || (useShizuku && remoteBinder != null) || (!useRoot && !useShizuku && adbConnected)

    fun privilegeChipLabel(): String = when {
        useRoot && rootConnected -> "Root 已连"
        useShizuku && remoteBinder != null -> "Shizuku"
        !useRoot && !useShizuku && adbConnected -> "ADB 已连"
        else -> "未授权"
    }

    fun privilegeStatusDetail(): String = when {
        useRoot && rootConnected -> "当前已连接 Root 超级用户权限"
        useShizuku && remoteBinder != null -> "当前已连接 Shizuku 特权服务"
        !useRoot && !useShizuku && adbConnected -> "当前已连接本机无线调试 ($connectedHost)"
        rootBinaryDetected -> "检测到系统 Root (su)，推荐一键授权 Root；也可使用无线调试或 Shizuku"
        discoveredConnectPort >= 1024 -> "已发现本机调试端口 $discoveredConnectPort · 点击连接"
        else -> "修改游戏目录或安装插件 Mod 时需建立本地授权连接（Root / 无线调试 / Shizuku）"
    }

    fun selectedChannel(): ChannelEntry? =
        channels.firstOrNull { it.packageName == selectedPackageName } ?: channels.firstOrNull()

    fun selectedInstalledCoreVersion(): String =
        selectedChannel()?.installedRuntimeVersion.orEmpty()

    fun hasCoreFrameworkUpdate(): Boolean =
        selectedChannel()?.installState == "upgrade"

    fun selectChannel(packageName: String) {
        if (!GamePackageCatalog.isValidPackageName(packageName)) return
        selectedPackageName = packageName
        harmonyDeviceInfo = OnboardingGuidePolicy.detectCurrentHarmonyDevice(packageName)
        harmonyTargetPackage = packageName
        prefs.edit().putString("selectedPackageName", packageName).apply()
        if (isPrivilegeReady()) {
            inspectSelectedAsync()
            refreshInstalledModsAsync()
            refreshSpeedEngineStatusAsync()
            if (currentSubPage is SubPage.GameLook || currentSubPage is SubPage.UiDebug) {
                refreshCustomizeStateAsync()
            }
        }
    }

    fun selectPrimaryTab(tab: NavTab) {
        clearSubPages()
        activeTab = tab
        if (tab == NavTab.MODS && modsSubTab == "workshop") {
            refreshWorkshopIfStale(5_000L)
        } else if (tab == NavTab.DATA) {
            refreshHotHeroesIfStale()
        }
    }

    fun openSubPage(page: SubPage) {
        if (subPages.lastOrNull() == page) return
        subPages.add(page)
        when (page) {
            is SubPage.GameLook, is SubPage.UiDebug -> refreshCustomizeStateAsync()
            is SubPage.SpeedEngine -> if (isPrivilegeReady()) refreshSpeedEngineStatusAsync()
            is SubPage.Diagnostics -> refreshCacheBytes()
            is SubPage.Feedback -> help.onFeedbackOpened(page.seed)
            else -> Unit
        }
    }

    fun popSubPage(): Boolean {
        if (subPages.isEmpty()) return false
        // The feedback page has a list and details of its own; back leaves those first.
        if (currentSubPage is SubPage.Feedback && help.feedback.stepBack()) return true
        subPages.removeAt(subPages.lastIndex)
        return true
    }

    fun clearSubPages() {
        subPages.clear()
        help.feedback.leave()
    }

    fun toast(msg: String, action: SnackbarAction? = null) {
        snackbarMessage = msg
        snackbarAction = action
        appendLog(msg)
    }

    fun consumeSnackbar() {
        snackbarMessage = null
        snackbarAction = null
    }

    fun appendLog(msg: String) {
        if (disposed || msg.isBlank()) return
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date())
        logs.add(0, "[$stamp] $msg")
        LauncherLogStore.record(msg)
        if (logs.size > 60) {
            logs.removeRange(60, logs.size)
        }
        statusText = msg.lineSequence().firstOrNull() ?: msg
    }

    private val rootReconnectLock = Any()

    private fun requireRoot(): RootInstaller {
        val current = rootInstaller
        if (current != null) return current
        val created = RootInstaller(appContext)
        rootInstaller = created
        return created
    }

    private fun ensureRootReadyBlocking(): RootInstaller {
        synchronized(rootReconnectLock) {
            val root = requireRoot()
            if (root.connected()) return root
            root.connect()
            root.syncCoreSpec(coreSpec)
            activity.runOnUiThread {
                if (!disposed) {
                    rootConnected = true
                }
            }
            return root
        }
    }

    private fun trySilentRootConnect() {
        if (disposed || busy || bindingShizuku) return
        worker.execute {
            if (disposed) return@execute
            try {
                val root = ensureRootReadyBlocking()
                val spec = resolveCoreSpecBlocking(forceRefresh = true)
                root.syncCoreSpec(spec)
                val scanJson = root.scanPackages()
                val modJson = root.listInstalledMods(selectedPackageName)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    useRoot = true
                    useShizuku = false
                    rootConnected = true
                    applyScannedPackages(scanJson, spec)
                    applyListedMods(modJson)
                    appendLog("已自动连接 Root 超级用户授权。")
                }
            } catch (_: Exception) {
                activity.runOnUiThread {
                    if (!disposed) {
                        useRoot = false
                        rootConnected = false
                    }
                }
            }
        }
    }

    private fun refreshRootEnvironment() {
        rootBinaryDetected = RootInstaller.isSuBinaryPresent()
        val mgr = RootInstaller.detectRootManager(appContext)
        rootManagerPackage = mgr?.packageName
        rootManagerLabel = mgr?.label
    }

    fun openRootManager() {
        val pkg = rootManagerPackage ?: RootInstaller.detectRootManager(appContext)?.packageName
        if (pkg.isNullOrBlank()) {
            toast("未检测到 KernelSU / Magisk 等超级用户管理应用")
            return
        }
        try {
            val intent = appContext.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(intent)
                return
            }
        } catch (_: Exception) {
        }
        toast("无法打开 $pkg，请从桌面手动进入并允许「星枢启动器」获取 Root 权限")
    }

    fun connectRoot() {
        if (busy || rootConnecting) return
        refreshRootEnvironment()
        busy = true
        rootConnecting = true
        rootStatusError = false
        rootStatusMessage = "正在尝试获取 Root (su) 超级用户权限…"
        appendLog("正在请求 Root (su) 超级用户权限…")
        worker.execute {
            try {
                val root = requireRoot()
                val spec = resolveCoreSpecBlocking(forceRefresh = false)
                root.connect()
                root.syncCoreSpec(spec)
                val scanJson = root.scanPackages()
                val modJson = root.listInstalledMods(selectedPackageName)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    rootConnecting = false
                    useRoot = true
                    rootConnected = true
                    useShizuku = false
                    adbConnected = false
                    rootBinaryDetected = true
                    rootStatusError = false
                    rootStatusMessage = "Root 超级用户权限已连接（通道：${root.resolvedBinary() ?: "su"}）。"
                    prefs.edit().putBoolean("preferRootMode", true).apply()
                    applyScannedPackages(scanJson, spec)
                    applyListedMods(modJson)
                    showConnectSheet = false
                    if (!notifyPendingCachedModsIfAny("Root 超级用户权限已授权")) {
                        toast("Root 超级用户权限已授权")
                    }
                }
                refreshCustomizeStateAsync()
            } catch (e: Exception) {
                val msg = e.message ?: "Root 权限获取失败"
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    rootConnecting = false
                    useRoot = false
                    rootConnected = false
                    refreshRootEnvironment()
                    rootStatusError = true
                    rootStatusMessage = msg
                    prefs.edit().putBoolean("preferRootMode", false).apply()
                    toast(msg)
                }
            }
        }
    }

    private inline fun <T> withPrivilegeBlocking(
        crossinline shizukuCall: (IInstaller) -> T,
        crossinline rootCall: (RootInstaller) -> T,
        crossinline adbCall: (LocalAdbInstaller) -> T,
    ): T {
        return when {
            useRoot -> rootCall(ensureRootReadyBlocking())
            useShizuku -> {
                val binder = remoteBinder ?: throw IOException("Shizuku 服务未连接")
                shizukuCall(binder)
            }
            else -> adbCall(ensureLocalAdbReadyBlocking())
        }
    }

    private val localAdbReconnectLock = Any()

    private fun requireLocalAdb(): LocalAdbInstaller {
        val current = localAdb
        if (current != null) return current
        val created = LocalAdbInstaller(appContext)
        localAdb = created
        return created
    }

    private fun ensureLocalAdbReadyBlocking(): LocalAdbInstaller {
        synchronized(localAdbReconnectLock) {
            val adb = requireLocalAdb()
            if (adb.connected()) return adb
            val port = listOf(
                discoveredConnectPort,
                LocalAdbInstaller.tryDiscoverSystemAdbPort(),
                connectionPortInput.trim().toIntOrNull() ?: -1,
                prefs.getString("connectionPort", "")?.toIntOrNull() ?: -1,
            ).firstOrNull { it >= 1024 } ?: -1
            val host = discoveredConnectHost ?: connectedHost.ifBlank { null }
            if (port >= 1024) {
                try {
                    val spec = resolveCoreSpecBlocking(forceRefresh = false)
                    adb.connect(host, port)
                    adb.syncCoreSpec(spec)
                    activity.runOnUiThread {
                        if (!disposed) {
                            adbConnected = true
                            connectedHost = adb.connectedHost()
                        }
                    }
                    return adb
                } catch (_: Exception) {
                }
            }
            activity.runOnUiThread {
                if (!disposed) adbConnected = false
            }
            throw IOException("无线调试连接已断开，请确认系统「无线调试」开启后重新连接。")
        }
    }

    private fun scanOfflinePackages() {
        val pm = appContext.packageManager
        val discovered = mutableListOf<ChannelEntry>()
        val knownCandidates = listOf(
            "com.feimo.astralparty",
            "com.feimo.jxpd.mi",
            "com.feimo.astralparty.bilibili",
            "com.feimo.jxpd.bili",
            "com.feimo.astralparty.huawei",
            "com.feimo.jxpd.huawei",
            "com.jxpd.feimo.nearme.gamecenter",
            "com.feimo.astralparty.nearme.gamecenter",
            "com.feimo.jxpd.nearme.gamecenter",
            "com.feimo.astralparty.vivo",
            "com.feimo.jxpd.vivo",
            "com.jxpd.feimo.vivo",
            "com.jxpd.feimo.m4399",
            "com.feimo.jxpd.m4399",
            "com.feimo.astralparty.m4399",
            "com.feimo.jxpd.meizu",
            "com.feimo.jxpd.honor",
            "com.tencent.tmgp.astralparty",
        )
        for (pkg in knownCandidates) {
            try {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(pkg, 0)
                val meta = GamePackageCatalog.classifyPackage(pkg)
                discovered.add(
                    ChannelEntry(
                        packageName = pkg,
                        label = meta.label,
                        platform = meta.platform,
                        versionName = info.versionName ?: "",
                        hasCatalog = false,
                        running = false,
                        installState = "unverified",
                        resolvedRel = "",
                    )
                )
            } catch (_: PackageManager.NameNotFoundException) {
            }
        }
        if (discovered.isNotEmpty()) {
            channels.clear()
            channels.addAll(discovered)
            if (discovered.none { it.packageName == selectedPackageName }) {
                selectedPackageName = discovered.first().packageName
            }
        }
    }

    fun launchSelectedGame() {
        // Flush and await any pending optimistic module toggles before launching so the game
        // never starts with stale switches (and cancel launch if a write fails).
        if (pendingModuleToggles.isNotEmpty() || moduleFlushInFlight) {
            pendingModuleFlushRunnable?.let { mainHandler.removeCallbacks(it) }
            pendingModuleFlushRunnable = null
            flushPendingModuleToggles(onComplete = { ok ->
                if (ok) {
                    launchSelectedGameImmediate()
                } else {
                    toast("有模组开关未写入成功，已取消启动游戏。")
                }
            })
            return
        }
        launchSelectedGameImmediate()
    }

    private fun launchSelectedGameImmediate() {
        val pkg = selectedChannel()?.packageName ?: selectedPackageName
        val session = boundSession
        try {
            val launch = appContext.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                if (session != null && session.token.isNotEmpty()) {
                    authWorker.execute {
                        try {
                            val handoff = MobileAuthHub.prepareGameHandoff(session)
                            val handoffJson = LocalHandoffBridge.buildHandoffJson(handoff.token, handoff.uid)
                            if (isPrivilegeReady()) {
                                val res = withPrivilegeBlocking(
                                    shizukuCall = { it.writeGameHandoff(pkg, handoffJson) },
                                    rootCall = { it.writeGameHandoff(pkg, handoffJson) },
                                    adbCall = { it.writeGameHandoff(pkg, handoffJson) },
                                )
                                if (res == "OK") {
                                    LocalHandoffBridge.publish(handoff.token, handoff.uid)
                                }
                            } else {
                                LocalHandoffBridge.publish(handoff.token, handoff.uid)
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
                activity.startActivity(launch)
                toast("已纯净启动游戏：${GamePackageCatalog.classifyPackage(pkg).label}")
                return
            }
        } catch (_: Exception) {
        }

        if (isPrivilegeReady()) {
            worker.execute {
                val res = try {
                    withPrivilegeBlocking(
                        shizukuCall = { it.launchGame(pkg) },
                        rootCall = { it.launchGame(pkg) },
                        adbCall = { it.launchGame(pkg) },
                    )
                } catch (e: Exception) {
                    "启动失败：${e.message}"
                }
                activity.runOnUiThread {
                    if (!disposed) toast(res)
                }
            }
            return
        }
        toast("未找到所选渠道（$pkg），请确认游戏已安装后点「刷新渠道」。")
    }

    // ---- Root, Shizuku & Wireless ADB ----

    private fun safeShizukuPing(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    private fun refreshShizukuEnvironment() {
        shizukuInstalled = try {
            appContext.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        } catch (_: Throwable) {
            false
        }
        shizukuBinderAlive = safeShizukuPing()
    }

    private fun cancelShizukuBindTimeout() {
        pendingShizukuTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingShizukuTimeout = null
    }

    fun openShizukuApp() {
        try {
            val intent = appContext.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(intent)
                return
            }
        } catch (_: Exception) {
        }
        toast("未找到已安装的 Shizuku 应用。")
    }

    fun connectShizuku() {
        if (busy || bindingShizuku) return
        refreshShizukuEnvironment()
        useRoot = false
        rootConnected = false
        prefs.edit().putBoolean("preferRootMode", false).apply()
        useShizuku = true
        try {
            if (!safeShizukuPing()) {
                useShizuku = false
                shizukuStatusError = true
                shizukuStatusMessage = if (shizukuInstalled) {
                    "未收到 Shizuku 服务信号。若你刚启动 Shizuku，请彻底划掉并重开星枢启动器；也可点下方「打开 Shizuku」确认已显示「Shizuku 正在运行」。"
                } else {
                    "未检测到 Shizuku 服务运行，请先安装并启动 Shizuku，或改用上方「本机无线调试」。"
                }
                toast(shizukuStatusMessage)
                return
            }
            if (Shizuku.isPreV11()) {
                useShizuku = false
                shizukuStatusError = true
                shizukuStatusMessage = "当前 Shizuku 版本过低（低于 v11），请升级 Shizuku 后重试。"
                toast(shizukuStatusMessage)
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                val rationale = try { Shizuku.shouldShowRequestPermissionRationale() } catch (_: Throwable) { false }
                shizukuStatusError = false
                shizukuStatusMessage = if (rationale) {
                    "你此前拒绝了 Shizuku 授权，请点击下方「打开 Shizuku」→「已授权应用」开启星枢启动器后返回重试。"
                } else {
                    "正在请求 Shizuku 授权，请在弹窗中点「始终允许」；若小窗模式下未弹出授权窗，请切回全屏或点击「打开 Shizuku」手动允许星枢。"
                }
                Shizuku.requestPermission(1)
                return
            }
            val current = remoteBinder
            if (current != null && (current !is ShizukuShellInstaller || current.connected())) {
                shizukuStatusError = false
                shizukuStatusMessage = "Shizuku 已连接（${shizukuModeLabel.ifBlank { "特权服务" }}）。"
                showConnectSheet = false
                scanPackagesAndInspect()
                refreshInstalledModsAsync()
                return
            }

            val gen = shizukuBindGeneration.incrementAndGet()
            bindingShizuku = true
            shizukuStatusError = false
            shizukuStatusMessage = "正在绑定 Shizuku 特权服务…"
            appendLog("正在绑定 Shizuku 特权服务…")

            // On HyperOS / Android 15–17, Shizuku UserService (LoadedApk) may hang without firing
            // onServiceConnected; automatically fall back to direct Shizuku shell transport after 3s.
            cancelShizukuBindTimeout()
            val timeoutTask = Runnable {
                if (disposed || gen != shizukuBindGeneration.get() || !bindingShizuku) return@Runnable
                appendLog("Shizuku UserService 响应超时，正在自动切换至 Shizuku 直连模式…")
                shizukuStatusMessage = "UserService 响应超时，正在切换至 Shizuku 直连模式…"
                try {
                    if (safeShizukuPing()) {
                        Shizuku.unbindUserService(shizukuServiceArgs, shizukuConnection, false)
                    }
                } catch (_: Throwable) {
                }
                connectShizukuShellFallback(gen)
            }
            pendingShizukuTimeout = timeoutTask
            mainHandler.postDelayed(timeoutTask, 3000L)

            try {
                Shizuku.bindUserService(shizukuServiceArgs, shizukuConnection)
            } catch (bindErr: Throwable) {
                cancelShizukuBindTimeout()
                appendLog("Shizuku UserService 启动异常（${bindErr.message}），自动切换至直连模式…")
                shizukuStatusMessage = "正在切换至 Shizuku 直连模式…"
                connectShizukuShellFallback(gen)
            }
        } catch (e: Throwable) {
            cancelShizukuBindTimeout()
            bindingShizuku = false
            useShizuku = false
            shizukuStatusError = true
            shizukuStatusMessage = "Shizuku 绑定失败：${e.message ?: e.javaClass.simpleName}"
            toast(shizukuStatusMessage)
        }
    }

    private fun connectShizukuShellFallback(gen: Int) {
        worker.execute {
            try {
                val shell = shizukuShellInstaller ?: ShizukuShellInstaller(appContext).also { shizukuShellInstaller = it }
                shell.connect()
                val uid = shell.resolvedUid()
                activity.runOnUiThread {
                    if (disposed || gen != shizukuBindGeneration.get()) return@runOnUiThread
                    cancelShizukuBindTimeout()
                    remoteBinder = shell
                    lastShizukuSpecJson = null
                    useShizuku = true
                    bindingShizuku = false
                    shizukuStatusError = false
                    shizukuModeLabel = "直连模式 (UID $uid)"
                    shizukuStatusMessage = "Shizuku 授权已就绪（直连模式 · UID $uid）。"
                    showConnectSheet = false
                    appendLog("Shizuku 直连授权通道已就绪（UID $uid）。")
                    pendingCachedModHintAfterConnect = true
                    toast("Shizuku 已连接（直连模式）")
                    scanPackagesAndInspect()
                    refreshInstalledModsAsync()
                }
            } catch (e: Throwable) {
                activity.runOnUiThread {
                    if (disposed || gen != shizukuBindGeneration.get()) return@runOnUiThread
                    cancelShizukuBindTimeout()
                    bindingShizuku = false
                    useShizuku = false
                    shizukuModeLabel = ""
                    shizukuStatusError = true
                    val reason = e.message ?: e.javaClass.simpleName
                    shizukuStatusMessage = "Shizuku 连接未成功：$reason。请打开 Shizuku 确认「已授权应用」中已允许星枢（建议退出小窗切回全屏再点连接），或改用上方「本机无线调试」。"
                    appendLog("Shizuku 直连模式失败：$reason")
                    toast("Shizuku 连接失败：$reason")
                }
            }
        }
    }

    fun startMdnsDiscovery() {
        if (disposed || Build.VERSION.SDK_INT < 30) return
        val sysPort = LocalAdbInstaller.tryDiscoverSystemAdbPort()
        if (sysPort >= 1024) {
            onConnectPortDiscovered(null, sysPort)
        }
        if (connectMdns == null) {
            connectMdns = AdbMdns(appContext, AdbMdns.SERVICE_TYPE_TLS_CONNECT) { addr, port ->
                onConnectPortDiscovered(addr, port)
            }.also { try { it.start() } catch (_: Exception) {} }
        }
        if (legacyConnectMdns == null) {
            legacyConnectMdns = AdbMdns(appContext, AdbMdns.SERVICE_TYPE_ADB) { addr, port ->
                onConnectPortDiscovered(addr, port)
            }.also { try { it.start() } catch (_: Exception) {} }
        }
        if (pairingMdns == null) {
            pairingMdns = AdbMdns(appContext, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { _, port ->
                if (port >= 1024) {
                    activity.runOnUiThread {
                        if (!disposed) {
                            discoveredPairingPort = port
                            if (pairingPortInput.isBlank()) pairingPortInput = port.toString()
                        }
                    }
                }
            }.also { try { it.start() } catch (_: Exception) {} }
        }
    }

    fun stopMdnsDiscovery() {
        try { connectMdns?.stop() } catch (_: Exception) {}
        try { legacyConnectMdns?.stop() } catch (_: Exception) {}
        try { pairingMdns?.stop() } catch (_: Exception) {}
        connectMdns = null
        legacyConnectMdns = null
        pairingMdns = null
    }

    private fun onConnectPortDiscovered(addr: InetAddress?, port: Int) {
        if (port < 1024) return
        val host = (addr as? Inet4Address)?.hostAddress
        discoveredConnectHost = host
        connectDiscoveryLatch?.countDown()
        activity.runOnUiThread {
            if (disposed) return@runOnUiThread
            discoveredConnectPort = port
            if (connectionPortInput.isBlank()) connectionPortInput = port.toString()
            val previouslyPaired = prefs.getBoolean("wirelessPaired", false) ||
                !prefs.getString("connectionPort", "").isNullOrEmpty()
            if (previouslyPaired && discoveredPairingPort < 1024) {
                trySilentAutoConnect(host, port)
            }
        }
    }

    private fun trySilentAutoConnect(host: String?, port: Int) {
        if (disposed || busy || bindingShizuku || useRoot || useShizuku || adbConnected || port < 1024) return
        if (lastAutoTriedPort == port) return
        lastAutoTriedPort = port
        worker.execute {
            if (disposed || useRoot || useShizuku) return@execute
            try {
                val adb = requireLocalAdb()
                if (adb.connected()) return@execute
                val spec = resolveCoreSpecBlocking(forceRefresh = false)
                adb.connect(host, port)
                adb.syncCoreSpec(spec)
                val scanJson = adb.scanPackages()
                val modJson = adb.listInstalledMods(selectedPackageName)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    adbConnected = true
                    connectedHost = adb.connectedHost()
                    prefs.edit().putString("connectionPort", port.toString()).putBoolean("wirelessPaired", true).apply()
                    applyScannedPackages(scanJson, spec)
                    applyListedMods(modJson)
                    appendLog("已自动连接无线调试：${adb.connectedHost()}:$port")
                }
            } catch (_: Exception) {
            }
        }
    }

    fun pairAndConnectLocalAdb() {
        if (busy) return
        val pairPort = try { LocalPort.parse(pairingPortInput.trim()) } catch (e: Exception) {
            val msg = e.message ?: "配对端口无效，请填写弹窗中 IP 冒号后面的 5 位数字。"
            wirelessStatusError = true
            wirelessStatusMessage = msg
            toast(msg)
            return
        }
        val code = pairingCodeInput.trim()
        if (!code.matches(Regex("^\\d{6}$"))) {
            val msg = "请输入系统弹窗中的 6 位数字配对码（请使用分屏/小窗避免弹窗切走失效）。"
            wirelessStatusError = true
            wirelessStatusMessage = msg
            toast(msg)
            return
        }
        busy = true
        wirelessStatusError = false
        wirelessStatusMessage = "正在通过本机无线调试配对端口 $pairPort…"
        appendLog("正在通过本机无线调试配对端口 $pairPort…")
        worker.execute {
            try {
                val adb = requireLocalAdb()
                adb.pair(null, pairPort, code)
                activity.runOnUiThread {
                    prefs.edit().putBoolean("wirelessPaired", true).apply()
                }
                var connPort = discoveredConnectPort
                var connHost = discoveredConnectHost
                if (connPort < 1024) {
                    val latch = CountDownLatch(1)
                    connectDiscoveryLatch = latch
                    try { latch.await(2400, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {}
                    connectDiscoveryLatch = null
                    connPort = discoveredConnectPort
                    connHost = discoveredConnectHost
                }
                if (connPort >= 1024) {
                    val spec = resolveCoreSpecBlocking(forceRefresh = false)
                    adb.connect(connHost, connPort)
                    adb.syncCoreSpec(spec)
                    val scanJson = adb.scanPackages()
                    val modJson = adb.listInstalledMods(selectedPackageName)
                    activity.runOnUiThread {
                        if (disposed) return@runOnUiThread
                        busy = false
                        adbConnected = true
                        useRoot = false
                        rootConnected = false
                        useShizuku = false
                        prefs.edit().putBoolean("preferRootMode", false).apply()
                        connectedHost = adb.connectedHost()
                        connectionPortInput = connPort.toString()
                        prefs.edit().putString("connectionPort", connPort.toString()).apply()
                        applyScannedPackages(scanJson, spec)
                        applyListedMods(modJson)
                        showConnectSheet = false
                        wirelessStatusError = false
                        wirelessStatusMessage = "配对并连接无线调试成功（${adb.connectedHost()}:$connPort）。"
                        if (!notifyPendingCachedModsIfAny("配对并连接无线调试成功（${adb.connectedHost()}:$connPort）")) {
                            toast("配对并连接无线调试成功（${adb.connectedHost()}:$connPort）")
                        }
                    }
                } else {
                    activity.runOnUiThread {
                        busy = false
                        wirelessStatusError = false
                        wirelessStatusMessage = "配对成功！请关闭系统配对弹窗，再切换到「已配对，直接连接」点「一键连接无线调试」。"
                        toast("配对成功！请关闭系统配对弹窗并点击「连接无线调试」。")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    busy = false
                    val msg = e.message ?: "无线调试配对失败，请确认使用分屏/小窗且 6 位配对码未刷新。"
                    wirelessStatusError = true
                    wirelessStatusMessage = msg
                    toast(msg)
                }
            }
        }
    }

    fun connectLocalAdb() {
        if (busy) return
        val manualPort = if (connectionPortInput.isNotBlank()) {
            try { LocalPort.parse(connectionPortInput.trim()) } catch (e: Exception) {
                val msg = e.message ?: "连接端口无效"
                wirelessStatusError = true
                wirelessStatusMessage = msg
                toast(msg)
                return
            }
        } else null
        busy = true
        wirelessStatusError = false
        wirelessStatusMessage = "正在查找并连接本机无线调试…"
        appendLog("正在查找并连接本机无线调试…")
        worker.execute {
            try {
                var targetPort = manualPort ?: discoveredConnectPort
                var targetHost = discoveredConnectHost
                if (targetPort < 1024) {
                    val latch = CountDownLatch(1)
                    connectDiscoveryLatch = latch
                    activity.runOnUiThread { startMdnsDiscovery() }
                    try { latch.await(2600, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) {}
                    connectDiscoveryLatch = null
                    targetPort = discoveredConnectPort
                    targetHost = discoveredConnectHost
                }
                if (targetPort < 1024) {
                    targetPort = LocalAdbInstaller.tryDiscoverSystemAdbPort()
                }
                if (targetPort < 1024) {
                    throw IOException("未发现可用无线调试端口，请开启开发者选项「无线调试」并核对端口号。")
                }
                val adb = requireLocalAdb()
                val spec = resolveCoreSpecBlocking(forceRefresh = false)
                adb.connect(targetHost, targetPort)
                adb.syncCoreSpec(spec)
                val scanJson = adb.scanPackages()
                val modJson = adb.listInstalledMods(selectedPackageName)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    adbConnected = true
                    useRoot = false
                    rootConnected = false
                    useShizuku = false
                    prefs.edit().putBoolean("preferRootMode", false).apply()
                    connectedHost = adb.connectedHost()
                    connectionPortInput = targetPort.toString()
                    prefs.edit().putString("connectionPort", targetPort.toString()).putBoolean("wirelessPaired", true).apply()
                    applyScannedPackages(scanJson, spec)
                    applyListedMods(modJson)
                    showConnectSheet = false
                    wirelessStatusError = false
                    wirelessStatusMessage = "无线调试已连接（${adb.connectedHost()}:$targetPort）。"
                    if (!notifyPendingCachedModsIfAny("无线调试已连接（${adb.connectedHost()}:$targetPort）")) {
                        toast("无线调试已连接（${adb.connectedHost()}:$targetPort）")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    busy = false
                    adbConnected = false
                    val msg = e.message ?: "无线调试连接失败"
                    wirelessStatusError = true
                    wirelessStatusMessage = msg
                    toast(msg)
                }
            }
        }
    }

    fun openOnboardingWizard(step: Int = OnboardingGuideStep.WELCOME.index, authMethod: String? = null) {
        showConnectSheet = false
        onboardingStep = OnboardingGuideStep.fromIndex(step).index
        if (!authMethod.isNullOrBlank()) {
            onboardingAuthMethod = AuthGuideMethod.fromId(authMethod).id
        }
        showOnboardingWizard = true
    }

    fun openHarmonyGuide(generation: HarmonyGuideGeneration? = null) {
        showConnectSheet = false
        val info = OnboardingGuidePolicy.detectCurrentHarmonyDevice(selectedPackageName)
        harmonyDeviceInfo = info
        harmonyTargetPackage = if (GamePackageCatalog.isValidPackageName(selectedPackageName)) {
            selectedPackageName
        } else {
            info.defaultTargetPackage
        }
        harmonyGuideGen = (generation ?: info.defaultGeneration).id
        onboardingStep = OnboardingGuideStep.AUTHORIZE.index
        onboardingAuthMethod = AuthGuideMethod.HARMONY_OS.id
        showOnboardingWizard = true
    }

    fun copyTextToClipboard(label: String, text: String) {
        val board = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val copied = board != null && runCatching {
            board.setPrimaryClip(ClipData.newPlainText(label, text))
        }.isSuccess
        toast(if (copied) "已复制$label" else "复制失败，请长按手动复制")
    }

    fun exportHarmonyManualBundle(targetPackage: String = harmonyTargetPackage) {
        if (harmonyExporting) return
        val validPkg = if (GamePackageCatalog.isValidPackageName(targetPackage)) {
            targetPackage
        } else {
            GamePackageCatalog.HUAWEI_DEFAULT_PACKAGE
        }
        val modulesSnapshot = officialModules.ifEmpty { OfficialModulesCatalog.ALL }.toList()
        harmonyTargetPackage = validPkg
        harmonyExporting = true
        harmonyExportError = false
        harmonyExportStatus = "正在获取最新核心清单并校验文件…"
        appendLog("开始导出华为鸿蒙手动安装包（目标渠道：$validPkg）")

        workshopWorker.execute {
            try {
                val spec = resolveCoreSpecBlocking(false)
                val cacheDir = PayloadDownloadManager.cacheDir(appContext)
                val shortVer = CoreRuntimeSpec.shortVersionLabel(spec.runtimeVersion)
                val candidateFile = PayloadDownloadManager.ensureDownloaded(
                    cacheDir,
                    spec.candidateUrl,
                    spec.patchSha256,
                    spec.candidateSize,
                    "星枢核心 $shortVer",
                ) { received, total, speed, stage ->
                    activity.runOnUiThread {
                        if (!disposed) {
                            runtimeProgress = RuntimeProgressState(
                                active = true,
                                stage = stage,
                                received = received,
                                total = total,
                                speed = speed,
                            )
                            harmonyExportStatus = stage
                        }
                    }
                }

                activity.runOnUiThread {
                    if (!disposed) {
                        harmonyExportStatus = "正在打包 __data 与全部官方模块开关…"
                    }
                }

                val fileName = HarmonyManualBundleBuilder.suggestedZipFileName(spec.runtimeVersion)
                val savedLocation: String
                val summary: HarmonyManualBundleBuilder.BuildSummary

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = appContext.contentResolver
                    val relativeDir = Environment.DIRECTORY_DOWNLOADS + "/XingShu"
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                        put(MediaStore.Downloads.RELATIVE_PATH, relativeDir)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("系统拒绝写入下载目录，请稍后重试")
                    try {
                        val outStream = resolver.openOutputStream(uri, "w")
                            ?: throw IOException("无法打开导出文件流")
                        summary = HarmonyManualBundleBuilder.writeManualBundleZip(
                            output = outStream,
                            candidateBundleFile = candidateFile,
                            targetPackage = validPkg,
                            runtimeVersion = spec.runtimeVersion,
                            gameVersion = spec.gameVersion,
                            resourceVersion = spec.resourceVersion,
                            bundleRelativePath = spec.bundleRelativePath,
                            patchSha256 = spec.patchSha256,
                            modules = modulesSnapshot,
                        )
                        val commit = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                        resolver.update(uri, commit, null, null)
                    } catch (e: Exception) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw e
                    }
                    savedLocation = "Download/XingShu/$fileName"
                } else {
                    val baseDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: appContext.filesDir
                    val outDir = File(baseDir, "XingShu")
                    if (!outDir.isDirectory && !outDir.mkdirs()) {
                        throw IOException("无法创建导出目录：${outDir.absolutePath}")
                    }
                    val dest = File(outDir, fileName)
                    val tmp = File(outDir, "$fileName.${System.nanoTime()}.tmp")
                    try {
                        summary = HarmonyManualBundleBuilder.writeManualBundleZip(
                            output = FileOutputStream(tmp),
                            candidateBundleFile = candidateFile,
                            targetPackage = validPkg,
                            runtimeVersion = spec.runtimeVersion,
                            gameVersion = spec.gameVersion,
                            resourceVersion = spec.resourceVersion,
                            bundleRelativePath = spec.bundleRelativePath,
                            patchSha256 = spec.patchSha256,
                            modules = modulesSnapshot,
                        )
                        if (dest.exists() && !dest.delete()) {
                            throw IOException("无法覆盖旧的导出包")
                        }
                        if (!tmp.renameTo(dest)) {
                            throw IOException("无法保存导出包")
                        }
                    } finally {
                        if (tmp.exists()) tmp.delete()
                    }
                    savedLocation = dest.absolutePath
                }

                val sizeText = PayloadDownloadManager.formatBytes(summary.zipBytes)
                val cacheSize = PayloadDownloadManager.getCacheTotalBytes(cacheDir)
                activity.runOnUiThread {
                    if (!disposed) {
                        runtimeProgress = RuntimeProgressState()
                        cacheBytes = cacheSize
                        harmonyExporting = false
                        harmonyExportError = false
                        harmonyExportPath = savedLocation
                        harmonyExportStatus = "已导出 $fileName（$sizeText，含 __data 与 ${summary.moduleCount} 项官方模块开关）。请打开鸿蒙「文件管理」，在「我的手机/兼容应用数据/$savedLocation」或「我的手机/$savedLocation」找到并解压。"
                        toast("已导出鸿蒙手动安装包至 $savedLocation")
                    }
                }
            } catch (e: Exception) {
                val msg = e.message ?: "导出鸿蒙手动安装包失败"
                activity.runOnUiThread {
                    if (!disposed) {
                        runtimeProgress = RuntimeProgressState()
                        harmonyExporting = false
                        harmonyExportError = true
                        harmonyExportStatus = "导出失败：$msg"
                        toast("导出失败：$msg")
                    }
                }
            }
        }
    }

    fun completeOnboardingWizard() {
        prefs.edit().putBoolean("onboardingCompleted", true).apply()
        showOnboardingWizard = false
    }

    fun deferOnboardingWizard() {
        showOnboardingWizard = false
    }

    fun openSystemSettings() {
        try {
            activity.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        } catch (_: Exception) {
            try { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    fun openWirelessSettings() {
        try {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (_: Exception) {
            try { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    // ---- Scanning & Core Plugin Mod ----

    private fun resolveCoreSpecBlocking(forceRefresh: Boolean): CoreRuntimeSpec {
        val resolved = CoreRuntimeSpec.resolve(appContext.filesDir, BuildConfig.VERSION_CODE, forceRefresh)
        activity.runOnUiThread {
            if (!disposed) {
                coreSpec = resolved
                // Behind whatever is running now, which often scans by itself.
                if (scanOutdated()) worker.execute { activity.runOnUiThread { rescanIfOutdated() } }
            }
        }
        return resolved
    }

    private fun syncCoreSpecToPrivilegeBlocking(spec: CoreRuntimeSpec) {
        when {
            useRoot -> ensureRootReadyBlocking().syncCoreSpec(spec)
            useShizuku -> {
                val binder = remoteBinder ?: throw IOException("Shizuku 服务未就绪")
                val canonical = spec.toCanonicalJson()
                if (canonical != lastShizukuSpecJson) {
                    val parsed = MiniJson.parseObject(binder.setCoreSpec(canonical))
                    if (parsed["ok"] != true) {
                        throw IOException(MiniJson.stringField(parsed, "error").ifEmpty { "同步核心组件清单失败" })
                    }
                    lastShizukuSpecJson = canonical
                }
            }
            else -> ensureLocalAdbReadyBlocking().syncCoreSpec(spec)
        }
    }

    fun scanPackagesAndInspect() {
        if (!isPrivilegeReady()) {
            scanOfflinePackages()
            worker.execute {
                try {
                    resolveCoreSpecBlocking(forceRefresh = true)
                } catch (_: Exception) {
                }
            }
            toast("已刷新本地已安装渠道列表；授权 Root / 无线调试 / Shizuku 后可管理模组。")
            return
        }
        val pkg = selectedPackageName
        busy = true
        worker.execute {
            try {
                val spec = resolveCoreSpecBlocking(forceRefresh = true)
                syncCoreSpecToPrivilegeBlocking(spec)
                val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                val inspectOut = withPrivilegeBlocking({ it.inspect(pkg) }, { it.inspect(pkg) }, { it.inspect(pkg) })
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    applyScannedPackages(scanJson, spec)
                    lastResultText = inspectOut
                    appendLog("渠道检测完成：${inspectOut.lineSequence().firstOrNull() ?: ""}")
                }
                refreshInstalledModsAsync()
                refreshSpeedEngineStatusAsync()
            } catch (e: Exception) {
                activity.runOnUiThread {
                    busy = false
                    toast("扫描失败：${e.message}")
                }
            }
        }
    }

    fun inspectSelectedAsync() {
        if (!isPrivilegeReady() || busy) return
        val pkg = selectedPackageName
        busy = true
        worker.execute {
            var scanned: (() -> Unit)? = null
            val out = try {
                val spec = resolveCoreSpecBlocking(forceRefresh = true)
                syncCoreSpecToPrivilegeBlocking(spec)
                // The home and mods pages go by the scan and must not contradict this result.
                val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                scanned = { applyScannedPackages(scanJson, spec) }
                withPrivilegeBlocking({ it.inspect(pkg) }, { it.inspect(pkg) }, { it.inspect(pkg) })
            } catch (e: Exception) {
                "检查未通过：${e.message}"
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                busy = false
                scanned?.invoke()
                lastResultText = out
                appendLog(out.lineSequence().take(2).joinToString(" "))
            }
        }
    }

    fun installOrRestoreCorePlugin(restore: Boolean, conflictHash: String? = null) {
        if (busy) return
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接 Root、无线调试或 Shizuku 服务。")
            return
        }
        val pkg = selectedPackageName
        busy = true
        worker.execute {
            try {
                val spec = resolveCoreSpecBlocking(forceRefresh = true)
                syncCoreSpecToPrivilegeBlocking(spec)
                if (!restore && conflictHash == null) {
                    val preflight = withPrivilegeBlocking({ it.inspect(pkg) }, { it.inspect(pkg) }, { it.inspect(pkg) })
                    if (!preflight.startsWith("游戏版本匹配") || preflight.contains("游戏仍在运行")) {
                        activity.runOnUiThread {
                            busy = false
                            lastResultText = preflight
                            toast(preflight)
                        }
                        return@execute
                    }
                    if (preflight.contains("同位置覆盖冲突")) {
                        val m = Pattern.compile("冲突文件SHA256：([a-f0-9]{64})").matcher(preflight)
                        if (m.find()) {
                            val hash = m.group(1)!!
                            activity.runOnUiThread {
                                busy = false
                                lastResultText = preflight
                                conflictPrompt = ConflictPrompt(pkg, hash, preflight)
                            }
                            return@execute
                        }
                    }
                }

                val out = applyCorePluginBlocking(pkg, restore, conflictHash, spec)
                val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    runtimeProgress = RuntimeProgressState()
                    lastResultText = out
                    applyScannedPackages(scanJson, spec)
                    refreshCacheBytes()
                    toast(out.lineSequence().firstOrNull() ?: out)
                }
                refreshInstalledModsAsync()
                refreshSpeedEngineStatusAsync()
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    runtimeProgress = RuntimeProgressState()
                    toast(e.message ?: "操作未完成")
                }
            }
        }
    }

    private fun applyCorePluginBlocking(
        pkg: String,
        restore: Boolean,
        conflictHash: String?,
        spec: CoreRuntimeSpec = resolveCoreSpecBlocking(forceRefresh = false),
    ): String {
        val cacheDir = PayloadDownloadManager.cacheDir(appContext)
        val total = if (restore) spec.vanillaSize else spec.candidateSize
        activity.runOnUiThread {
            runtimeProgress = RuntimeProgressState(
                active = true,
                received = 0L,
                total = total,
                speed = 0L,
                stage = if (restore) "正在下载官方原版还原包…" else "正在下载星枢官方插件 Mod ${spec.runtimeVersion}…",
            )
        }
        val listener = PayloadDownloadManager.ProgressListener { rec, tot, spd, st ->
            activity.runOnUiThread {
                runtimeProgress = RuntimeProgressState(true, rec, tot, spd, st)
            }
        }
        val candidateFile = if (restore) null else PayloadDownloadManager.ensureDownloaded(
            cacheDir,
            spec.candidateUrl,
            spec.patchSha256,
            spec.candidateSize,
            "星枢官方插件 Mod ${spec.runtimeVersion}",
            listener,
        )
        val vanillaFile = if (restore) PayloadDownloadManager.ensureDownloaded(
            cacheDir,
            spec.vanillaUrl,
            spec.vanillaSha256,
            spec.vanillaSize,
            "官方原版备份",
            listener,
        ) else null

        activity.runOnUiThread {
            runtimeProgress = RuntimeProgressState(
                active = true,
                received = total,
                total = total,
                speed = 0L,
                stage = if (restore) "正在无损还原官方原版…" else "正在校验并安装星枢官方插件 Mod…",
            )
        }
        if (useRoot) {
            return ensureRootReadyBlocking().apply(pkg, restore, conflictHash, candidateFile, vanillaFile)
        }
        if (!useShizuku) {
            return ensureLocalAdbReadyBlocking().apply(pkg, restore, conflictHash, candidateFile, vanillaFile)
        }
        val binder = remoteBinder!!
        val pfdCandidate = candidateFile?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        val pfdVanilla = vanillaFile?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        return try {
            binder.apply(pkg, restore, conflictHash, pfdCandidate, pfdVanilla)
        } finally {
            try { pfdCandidate?.close() } catch (_: Exception) {}
            try { pfdVanilla?.close() } catch (_: Exception) {}
        }
    }

    // ---- 18 Official Modules & Mods Management ----

    fun refreshInstalledModsAsync() {
        if (!isPrivilegeReady()) return
        val pkg = selectedPackageName
        worker.execute {
            try {
                val json = withPrivilegeBlocking(
                    { it.listInstalledMods(pkg) },
                    { it.listInstalledMods(pkg) },
                    { it.listInstalledMods(pkg) },
                )
                activity.runOnUiThread {
                    if (!disposed) applyListedMods(json)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun toggleNativeAntiCensor(enable: Boolean) {
        if (busy || batchModsBusy || nativeAntiCensorBusy) return
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接 Root、无线调试或 Shizuku，即可免框架开启「原版立绘反和谐」。")
            return
        }
        val pkg = selectedPackageName
        nativeAntiCensorBusy = true
        worker.execute {
            try {
                val respJson = withPrivilegeBlocking(
                    { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, enable, false) },
                    { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, enable, false) },
                    { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, enable, false) },
                )
                val parsed = MiniJson.parseObject(respJson)
                activity.runOnUiThread {
                    nativeAntiCensorBusy = false
                    if (disposed) return@runOnUiThread
                    if (parsed["ok"] == true) {
                        nativeAntiCensorEnabled = parsed["nativeAntiCensor"] == true
                        if (parsed["officialModules"] is Map<*, *>) {
                            applyOfficialModulesMap(parsed["officialModules"])
                        } else if (nativeAntiCensorEnabled) {
                            officialModuleStates[OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID] = "enabled"
                            activeModuleCount = officialModules.count { officialModuleStates[it.id] == "enabled" }
                        } else {
                            officialModuleStates.remove(OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID)
                            activeModuleCount = officialModules.count { officialModuleStates[it.id] == "enabled" }
                        }
                        toast(
                            if (nativeAntiCensorEnabled) {
                                "已开启「原版立绘反和谐」并解锁设置内「直播模式」开关（免框架），重进游戏即生效"
                            } else {
                                "已关闭「原版立绘反和谐」，已无损还原原生配置与设置界面"
                            },
                        )
                    } else {
                        toast(MiniJson.stringField(parsed, "error").ifEmpty { "切换原版立绘反和谐失败" })
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    nativeAntiCensorBusy = false
                    toast("切换失败：${e.message}")
                }
            }
        }
    }

    fun toggleOfficialModule(id: String, enable: Boolean) {
        if (id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID) {
            toggleNativeAntiCensor(enable)
            return
        }
        if (!OfficialModulesCatalog.isSafeId(id) || busy) return
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接 Root、无线调试或 Shizuku，再启停功能模组。")
            return
        }
        // Optimistic 0ms UI flip + 140ms coalesced batch flush for instant feel
        if (!pendingModuleRollback.containsKey(id)) {
            pendingModuleRollback[id] = officialModuleStates[id]
        }
        officialModuleStates[id] = if (enable) "enabled" else "disabled"
        activeModuleCount = officialModules.count { officialModuleStates[it.id] == "enabled" }
        pendingModuleToggles[id] = enable
        if (id == "static-portraits" && !enable) {
            val deps = activeStaticPortraitDependentMods()
            if (deps.isNotEmpty()) {
                val first = deps.first().name.ifBlank { deps.first().id }
                toast("已关闭「立绘替换」：当前有 ${deps.size} 个卡面/皮肤模组（如「$first」）依赖它才能在游戏里显示。")
            }
        }

        pendingModuleFlushRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { flushPendingModuleToggles() }
        pendingModuleFlushRunnable = r
        mainHandler.postDelayed(r, 140L)
    }

    private val pendingFlushCallbacks = ArrayList<(Boolean) -> Unit>()

    private fun flushPendingModuleToggles(onComplete: ((Boolean) -> Unit)? = null) {
        if (onComplete != null) pendingFlushCallbacks.add(onComplete)
        pendingModuleFlushRunnable = null
        if (disposed) {
            drainFlushCallbacks(false)
            return
        }
        if (moduleFlushInFlight) return
        if (pendingModuleToggles.isEmpty()) {
            drainFlushCallbacks(true)
            return
        }
        if (!isPrivilegeReady()) {
            // Roll back optimistic state if privilege disconnected mid-debounce
            for ((id, prev) in pendingModuleRollback) {
                if (prev == null) officialModuleStates.remove(id) else officialModuleStates[id] = prev
            }
            pendingModuleToggles.clear()
            pendingModuleRollback.clear()
            activeModuleCount = officialModules.count { officialModuleStates[it.id] == "enabled" }
            drainFlushCallbacks(false)
            return
        }

        val pkg = selectedPackageName
        val batch = LinkedHashMap(pendingModuleToggles)
        val rollback = LinkedHashMap(pendingModuleRollback)
        pendingModuleToggles.clear()
        pendingModuleRollback.clear()

        val toEnable = batch.filterValues { it }.keys.toList()
        val toDisable = batch.filterValues { !it }.keys.toList()
        val newlyActivated = toEnable.filter { rollback[it] != "enabled" }
        moduleFlushInFlight = true

        worker.execute {
            try {
                var lastParsed: Map<String, Any?>? = null
                var errorMsg: String? = null
                if (toEnable.isNotEmpty()) {
                    val csv = OfficialModulesCatalog.toSafeCsv(toEnable)
                    if (csv.isNotEmpty()) {
                        val respJson = withPrivilegeBlocking(
                            { it.setOfficialModules(pkg, csv, true, false) },
                            { it.setOfficialModules(pkg, csv, true, false) },
                            { it.setOfficialModules(pkg, csv, true, false) },
                        )
                        val parsed = MiniJson.parseObject(respJson)
                        if (parsed["ok"] == true) {
                            lastParsed = parsed
                        } else {
                            errorMsg = MiniJson.stringField(parsed, "error").ifEmpty { "开启模组失败" }
                        }
                    }
                }
                if (errorMsg == null && toDisable.isNotEmpty()) {
                    val csv = OfficialModulesCatalog.toSafeCsv(toDisable)
                    if (csv.isNotEmpty()) {
                        val respJson = withPrivilegeBlocking(
                            { it.setOfficialModules(pkg, csv, false, false) },
                            { it.setOfficialModules(pkg, csv, false, false) },
                            { it.setOfficialModules(pkg, csv, false, false) },
                        )
                        val parsed = MiniJson.parseObject(respJson)
                        if (parsed["ok"] == true) {
                            lastParsed = parsed
                        } else {
                            errorMsg = MiniJson.stringField(parsed, "error").ifEmpty { "关闭模组失败" }
                        }
                    }
                }
                if (errorMsg == null && newlyActivated.isNotEmpty()) {
                    reportOfficialModulesCountAsync(newlyActivated)
                }
                val finalParsed = lastParsed
                val finalError = errorMsg
                activity.runOnUiThread {
                    moduleFlushInFlight = false
                    if (disposed) {
                        drainFlushCallbacks(false)
                        return@runOnUiThread
                    }
                    val ok = finalError == null && finalParsed != null
                    if (ok) {
                        val preserveNative = finalParsed!!["nativeAntiCensorUnchanged"] == true
                        applyOfficialModulesMap(
                            raw = finalParsed["officialModules"],
                            preserveNativeAntiCensor = preserveNative,
                            keepPendingOverrides = true,
                        )
                    } else {
                        for ((id, prev) in rollback) {
                            if (pendingModuleToggles.containsKey(id)) continue
                            if (prev == null) officialModuleStates.remove(id) else officialModuleStates[id] = prev
                        }
                        activeModuleCount = officialModules.count { officialModuleStates[it.id] == "enabled" }
                        toast(finalError ?: "切换模组失败")
                    }
                    if (pendingModuleToggles.isNotEmpty()) {
                        flushPendingModuleToggles()
                    } else {
                        drainFlushCallbacks(ok)
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    moduleFlushInFlight = false
                    if (disposed) {
                        drainFlushCallbacks(false)
                        return@runOnUiThread
                    }
                    for ((id, prev) in rollback) {
                        if (pendingModuleToggles.containsKey(id)) continue
                        if (prev == null) officialModuleStates.remove(id) else officialModuleStates[id] = prev
                    }
                    activeModuleCount = officialModules.count { officialModuleStates[it.id] == "enabled" }
                    toast("切换失败：${e.message}")
                    if (pendingModuleToggles.isNotEmpty()) {
                        flushPendingModuleToggles()
                    } else {
                        drainFlushCallbacks(false)
                    }
                }
            }
        }
    }

    private fun drainFlushCallbacks(ok: Boolean) {
        if (pendingFlushCallbacks.isEmpty()) return
        val copy = ArrayList(pendingFlushCallbacks)
        pendingFlushCallbacks.clear()
        copy.forEach { it(ok) }
    }

    private fun applyModuleRestorePlan(plan: ModuleRestorePlan) {
        if (plan.isEmpty || busy || batchModsBusy || !isPrivilegeReady()) return
        val pkg = selectedPackageName
        batchModsBusy = true
        worker.execute {
            try {
                var lastParsed: Map<String, Any?>? = null
                var preserveNative = true
                val enableModular = plan.enable.filter { it != OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID }
                val disableModular = plan.disable.filter { it != OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID }
                if (enableModular.isNotEmpty()) {
                    val csv = OfficialModulesCatalog.toSafeCsv(enableModular)
                    val resp = withPrivilegeBlocking(
                        { it.setOfficialModules(pkg, csv, true, false) },
                        { it.setOfficialModules(pkg, csv, true, false) },
                        { it.setOfficialModules(pkg, csv, true, false) },
                    )
                    lastParsed = MiniJson.parseObject(resp)
                    preserveNative = lastParsed["nativeAntiCensorUnchanged"] == true
                }
                if (disableModular.isNotEmpty()) {
                    val csv = OfficialModulesCatalog.toSafeCsv(disableModular)
                    val resp = withPrivilegeBlocking(
                        { it.setOfficialModules(pkg, csv, false, false) },
                        { it.setOfficialModules(pkg, csv, false, false) },
                        { it.setOfficialModules(pkg, csv, false, false) },
                    )
                    lastParsed = MiniJson.parseObject(resp)
                    preserveNative = lastParsed["nativeAntiCensorUnchanged"] == true
                }
                val wantAnti = when {
                    plan.enable.contains(OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID) -> true
                    plan.disable.contains(OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID) -> false
                    else -> null
                }
                if (wantAnti != null) {
                    val resp = withPrivilegeBlocking(
                        { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, wantAnti, false) },
                        { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, wantAnti, false) },
                        { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, wantAnti, false) },
                    )
                    lastParsed = MiniJson.parseObject(resp)
                    preserveNative = false
                }
                val finalParsed = lastParsed
                val finalPreserve = preserveNative
                activity.runOnUiThread {
                    batchModsBusy = false
                    if (!disposed && finalParsed != null && finalParsed["ok"] == true) {
                        applyOfficialModulesMap(finalParsed["officialModules"], preserveNativeAntiCensor = finalPreserve)
                        toast("已撤销刚才的批量模组更改")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    batchModsBusy = false
                    toast("撤销失败：${e.message}")
                }
            }
        }
    }

    fun installAllOfficialModules(includeCore: Boolean = true) {
        if (busy || batchModsBusy) return
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，即可一键安装全部 ${officialModules.size} 项官方模组。")
            return
        }
        val pkg = selectedPackageName
        val currentState = selectedChannel()?.installState ?: ""
        val prevRuntime = coreSpec.runtimeVersion
        val beforeActiveIds = officialModuleStates.filterValues { it == "enabled" }.keys.toSet()
        batchModsBusy = true
        worker.execute {
            try {
                val spec = resolveCoreSpecBlocking(forceRefresh = true)
                syncCoreSpecToPrivilegeBlocking(spec)
                val targetModules = OfficialModulesCatalog.resolveActiveModules(spec.officialModules, workshopMods.toList())
                var coreInstalledNow = false
                if (includeCore && (currentState != "installed" || spec.runtimeVersion != prevRuntime)) {
                    val out = applyCorePluginBlocking(pkg, restore = false, conflictHash = null, spec = spec)
                    if (out.startsWith("未完成") || out.startsWith("检查未通过") || out.contains("同位置覆盖冲突")) {
                        val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                        activity.runOnUiThread {
                            batchModsBusy = false
                            runtimeProgress = RuntimeProgressState()
                            applyScannedPackages(scanJson, spec)
                            toast(out)
                        }
                        return@execute
                    }
                    coreInstalledNow = true
                }
                val csv = OfficialModulesCatalog.idsCsv(targetModules)
                val respJson = withPrivilegeBlocking(
                    { it.setOfficialModules(pkg, csv, true, false) },
                    { it.setOfficialModules(pkg, csv, true, false) },
                    { it.setOfficialModules(pkg, csv, true, false) },
                )
                val parsed = MiniJson.parseObject(respJson)
                val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                if (parsed["ok"] == true) {
                    val newlyEnabled = targetModules
                        .map { it.id }
                        .filter { it !in beforeActiveIds }
                    if (newlyEnabled.isNotEmpty()) {
                        reportOfficialModulesCountAsync(newlyEnabled)
                    }
                }
                activity.runOnUiThread {
                    batchModsBusy = false
                    runtimeProgress = RuntimeProgressState()
                    if (disposed) return@runOnUiThread
                    applyScannedPackages(scanJson, spec)
                    if (parsed["ok"] == true) {
                        applyOfficialModulesMap(
                            raw = parsed["officialModules"],
                            preserveNativeAntiCensor = parsed["nativeAntiCensorUnchanged"] == true,
                        )
                        val restorePlan = ModuleReading.restorePlan(beforeActiveIds, currentEnabledOfficialIds())
                        val undoAction = if (!restorePlan.isEmpty) SnackbarAction("撤销") { applyModuleRestorePlan(restorePlan) } else null
                        toast(
                            if (coreInstalledNow) {
                                "已一键安装「星枢官方插件 Mod」并启用全部 ${targetModules.size} 项官方模组！"
                            } else {
                                "已一键安装并启用全部 ${targetModules.size} 项官方模组！"
                            },
                            action = undoAction,
                        )
                    } else {
                        toast(MiniJson.stringField(parsed, "error").ifEmpty { "一键安装未完成" })
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    batchModsBusy = false
                    runtimeProgress = RuntimeProgressState()
                    toast("一键安装失败：${e.message}")
                }
            }
        }
    }

    fun uninstallAllOfficialModules() {
        if (busy || batchModsBusy) return
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接 Root、无线调试或 Shizuku。")
            return
        }
        val pkg = selectedPackageName
        val beforeActiveIds = currentEnabledOfficialIds()
        batchModsBusy = true
        worker.execute {
            try {
                val respJson = withPrivilegeBlocking(
                    { it.setOfficialModules(pkg, "all", false, true) },
                    { it.setOfficialModules(pkg, "all", false, true) },
                    { it.setOfficialModules(pkg, "all", false, true) },
                )
                val parsed = MiniJson.parseObject(respJson)
                activity.runOnUiThread {
                    batchModsBusy = false
                    if (disposed) return@runOnUiThread
                    if (parsed["ok"] == true) {
                        applyOfficialModulesMap(parsed["officialModules"])
                        val restorePlan = ModuleReading.restorePlan(beforeActiveIds, currentEnabledOfficialIds())
                        val undoAction = if (!restorePlan.isEmpty) SnackbarAction("撤销") { applyModuleRestorePlan(restorePlan) } else null
                        val deps = activeStaticPortraitDependentMods()
                        val depWarn = if (deps.isNotEmpty()) "注意：${deps.size} 个已装卡面/皮肤模组依赖「立绘替换」才能显示。" else ""
                        toast("已停用全部星枢官方功能模组（${depWarn}如需还原纯净原版可点击菜单还原核心）。", action = undoAction)
                    } else {
                        toast(MiniJson.stringField(parsed, "error").ifEmpty { "卸载未完成" })
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    batchModsBusy = false
                    toast("卸载失败：${e.message}")
                }
            }
        }
    }

    fun cleanLegacyOfficialModules() {
        if (busy || batchModsBusy) return
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接 Root、无线调试或 Shizuku。")
            return
        }
        val pkg = selectedPackageName
        batchModsBusy = true
        worker.execute {
            try {
                val respJson = withPrivilegeBlocking(
                    { it.setOfficialModules(pkg, "legacy", false, true) },
                    { it.setOfficialModules(pkg, "legacy", false, true) },
                    { it.setOfficialModules(pkg, "legacy", false, true) },
                )
                val parsed = MiniJson.parseObject(respJson)
                activity.runOnUiThread {
                    batchModsBusy = false
                    if (disposed) return@runOnUiThread
                    if (parsed["ok"] == true) {
                        val cleared = MiniJson.longField(parsed, "changedCount", 0L)
                        applyOfficialModulesMap(
                            raw = parsed["officialModules"],
                            preserveNativeAntiCensor = parsed["nativeAntiCensorUnchanged"] == true,
                        )
                        toast(if (cleared > 0L) "已清理 $cleared 个旧版残留功能模块" else "未发现可清理的旧版残留模块")
                    } else {
                        toast(MiniJson.stringField(parsed, "error").ifEmpty { "清理残留未完成" })
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    batchModsBusy = false
                    toast("清理失败：${e.message}")
                }
            }
        }
    }

    private fun persistDownloadedModLibrary() {
        val snapshot = downloadedModLibrary.toList()
        val storeFile = DownloadedModLibraryStore.storeFile(appContext.filesDir)
        workshopWorker.execute {
            DownloadedModLibraryStore.save(storeFile, snapshot)
        }
    }

    private fun upsertDownloadedModEntry(entry: CachedModEntry) {
        val prev = downloadedModLibrary.firstOrNull { it.id.equals(entry.id, ignoreCase = true) }
        val updated = DownloadedModLibraryStore.upsert(downloadedModLibrary.toList(), entry)
        downloadedModLibrary.clear()
        downloadedModLibrary.addAll(updated)
        persistDownloadedModLibrary()
        val oldSha = prev?.sha256?.lowercase(Locale.ROOT).orEmpty()
        val newSha = entry.sha256.lowercase(Locale.ROOT)
        if (oldSha.isNotEmpty() && oldSha != newSha) {
            val stillUsed = downloadedModLibrary.any { it.sha256.equals(oldSha, ignoreCase = true) } ||
                installedMods.any { it.sha256.equals(oldSha, ignoreCase = true) }
            if (!stillUsed) {
                val cacheDir = PayloadDownloadManager.cacheDir(appContext)
                workshopWorker.execute {
                    PayloadDownloadManager.deleteCachedHash(cacheDir, oldSha)
                    activity.runOnUiThread {
                        if (!disposed) refreshCacheBytes()
                    }
                }
            }
        }
    }

    fun activeStaticPortraitDependentMods(): List<InstalledModEntry> =
        installedMods.filter { !it.isXspkgModule() && (it.isSkinPack() || it.modImgCount > 0) }

    fun cachedDisabledExternalModsCount(): Int =
        managedExternalMods().count { !it.enabledInCurrentChannel && it.hasLocalCache }

    private fun notifyPendingCachedModsIfAny(prefix: String = "授权已连接"): Boolean {
        if (!isPrivilegeReady()) return false
        val pendingCount = cachedDisabledExternalModsCount()
        pendingCachedModHintAfterConnect = false
        if (pendingCount <= 0) return false
        toast(
            "$prefix：检测到 $pendingCount 个已下载模组尚未装入当前渠道，请到「我的模组」打开开关秒装。",
            action = SnackbarAction("去开启") {
                clearSubPages()
                activeTab = NavTab.MODS
                modsSubTab = "official"
            },
        )
        return true
    }

    fun managedExternalMods(): List<ManagedExternalMod> {
        val cacheDir = PayloadDownloadManager.cacheDir(appContext)
        // Touch cacheBytes so Compose recomposes cache status cleanly after downloads or cache cleanup
        @Suppress("UNUSED_VARIABLE")
        val _cacheTick = cacheBytes
        return DownloadedModLibraryStore.mergeForDisplay(
            installedInChannel = installedMods.toList(),
            library = downloadedModLibrary.toList(),
            hasCachedArchive = { sha, sz -> PayloadDownloadManager.hasCachedFile(cacheDir, sha, sz) },
        )
    }

    fun toggleExternalMod(item: ManagedExternalMod, enable: Boolean) {
        if (busy || modTaskBusy) {
            toast("已有 Mod 操作正在进行中，请稍候。")
            return
        }
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接 Root、无线调试或 Shizuku。")
            return
        }
        val pkg = selectedPackageName
        val label = item.name.ifBlank { item.id }
        val cacheDir = PayloadDownloadManager.cacheDir(appContext)

        if (!enable) {
            if (!item.enabledInCurrentChannel) return
            modTaskBusy = true
            modProgress = ModProgressState(item.id, 0L, 0L, 0L, "正在停用 $label…")
            worker.execute {
                try {
                    val respJson = withPrivilegeBlocking(
                        { it.removeModPack(pkg, item.id) },
                        { it.removeModPack(pkg, item.id) },
                        { it.removeModPack(pkg, item.id) },
                    )
                    val parsed = MiniJson.parseObject(respJson)
                    val listJson = withPrivilegeBlocking(
                        { it.listInstalledMods(pkg) },
                        { it.listInstalledMods(pkg) },
                        { it.listInstalledMods(pkg) },
                    )
                    activity.runOnUiThread {
                        modTaskBusy = false
                        modProgress = ModProgressState()
                        if (disposed) return@runOnUiThread
                        applyListedMods(listJson)
                        if (parsed["ok"] == true) {
                            val restored = MiniJson.longField(parsed, "restoredBundles", 0L)
                            val hasCache = PayloadDownloadManager.hasCachedFile(cacheDir, item.sha256, item.sizeBytes)
                            val extra = buildString {
                                if (restored > 0L) append("，已还原 $restored 个原版资源")
                                if (hasCache) append("，已保留本地缓存可随时秒开")
                            }
                            toast("已停用「$label」$extra")
                        } else {
                            toast(MiniJson.stringField(parsed, "error").ifEmpty { "停用模组失败" })
                        }
                    }
                } catch (e: Exception) {
                    activity.runOnUiThread {
                        modTaskBusy = false
                        modProgress = ModProgressState()
                        toast("停用失败：${e.message}")
                    }
                }
            }
            return
        }

        // Enabling: prefer verified local cache (zero re-download across game channels!)
        modTaskBusy = true
        modProgress = ModProgressState(item.id, 0L, item.sizeBytes, 0L, "正在校验本地缓存并启用 $label…")
        workshopWorker.execute {
            try {
                val cachedZip = PayloadDownloadManager.getCachedIfValid(cacheDir, item.sha256, item.sizeBytes)
                if (cachedZip == null) {
                    val wsMatch = workshopMods.firstOrNull {
                        it.id.equals(item.id, ignoreCase = true) && it.androidInstallable
                    }
                    activity.runOnUiThread {
                        modTaskBusy = false
                        modProgress = ModProgressState()
                        if (disposed) return@runOnUiThread
                        if (wsMatch != null) {
                            toast("本地缓存未找到，正在从工坊重新下载「$label」…")
                            downloadAndInstallWorkshopMod(wsMatch)
                        } else {
                            toast("「$label」的本地缓存文件已缺失，请前往工坊重新下载或重新导入。")
                        }
                    }
                    return@execute
                }

                activity.runOnUiThread {
                    val sz = cachedZip.length()
                    modProgress = ModProgressState(item.id, sz, sz, 0L, "正在从本地缓存写入 $label…")
                }

                val metaJson = MiniJson.stringify(
                    mapOf(
                        "id" to item.id,
                        "name" to label,
                        "version" to item.version,
                        "sha256" to item.sha256,
                        "installKind" to item.installKind,
                    )
                )
                val respJson = withPrivilegeBlocking(
                    shizukuCall = { binder ->
                        ParcelFileDescriptor.open(cachedZip, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            binder.installModPack(pkg, metaJson, pfd)
                        }
                    },
                    rootCall = { it.installModPack(pkg, metaJson, cachedZip) },
                    adbCall = { it.installModPack(pkg, metaJson, cachedZip) },
                )
                val parsed = MiniJson.parseObject(respJson)
                val listJson = withPrivilegeBlocking(
                    { it.listInstalledMods(pkg) },
                    { it.listInstalledMods(pkg) },
                    { it.listInstalledMods(pkg) },
                )
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    if (disposed) return@runOnUiThread
                    applyListedMods(listJson)
                    if (parsed["ok"] == true) {
                        val fileCount = MiniJson.longField(parsed, "fileCount", 0L).toInt()
                        val installedKind = MiniJson.stringField(parsed, "installKind").ifEmpty { item.installKind }
                        val modImgCount = MiniJson.longField(parsed, "modImgCount", 0L).toInt()
                        val bundleCount = MiniJson.longField(parsed, "bundleCount", 0L).toInt()
                        val pluginCount = MiniJson.longField(parsed, "pluginCount", 0L).toInt()
                        val autoStatic = parsed["autoEnabledStaticPortraits"] == true
                        val runningNow = parsed["gameRunning"] == true || selectedChannel()?.running == true
                        val isModImgOrSkin = installedKind.equals("skin_pack", ignoreCase = true) || modImgCount > 0
                        upsertDownloadedModEntry(
                            CachedModEntry(
                                id = item.id,
                                name = label,
                                version = item.version,
                                versionId = item.versionId,
                                sha256 = item.sha256,
                                sizeBytes = cachedZip.length(),
                                installKind = installedKind,
                                fileName = item.fileName,
                                downloadUrl = item.downloadUrl,
                                source = item.source,
                                declaredCount = fileCount,
                                modImgCount = modImgCount,
                                bundleCount = bundleCount,
                                pluginCount = pluginCount,
                                savedAt = System.currentTimeMillis(),
                            )
                        )
                        val staticHint = if (autoStatic) "，已自动开启「立绘替换」" else ""
                        val restartHint = if (isModImgOrSkin && (runningNow || autoStatic || modImgCount > 0)) {
                            "，如游戏正在运行，请重启游戏生效"
                        } else {
                            ""
                        }
                        toast("已启用「$label」（本地缓存秒装 · $fileCount 项$staticHint$restartHint）")
                    } else {
                        toast("启用失败：${MiniJson.stringField(parsed, "error").ifEmpty { "未知错误" }}")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    toast("启用「$label」失败：${e.message}")
                }
            }
        }
    }

    fun deleteExternalModPermanently(item: ManagedExternalMod) {
        if (busy || modTaskBusy) {
            toast("已有 Mod 操作正在进行中，请稍候。")
            return
        }
        val pkg = selectedPackageName
        val label = item.name.ifBlank { item.id }
        val cacheDir = PayloadDownloadManager.cacheDir(appContext)

        // If only cached (not enabled in current channel), remove local vault entry & cache immediately without needing privilege
        if (!item.enabledInCurrentChannel) {
            val remaining = DownloadedModLibraryStore.remove(downloadedModLibrary.toList(), item.id)
            downloadedModLibrary.clear()
            downloadedModLibrary.addAll(remaining)
            persistDownloadedModLibrary()
            val sha = item.sha256.lowercase(Locale.ROOT)
            val stillUsed = sha.isNotEmpty() && (
                downloadedModLibrary.any { it.sha256.equals(sha, ignoreCase = true) } ||
                    installedMods.any { it.sha256.equals(sha, ignoreCase = true) }
                )
            workshopWorker.execute {
                if (sha.isNotEmpty() && !stillUsed) {
                    PayloadDownloadManager.deleteCachedHash(cacheDir, sha)
                }
                activity.runOnUiThread {
                    if (!disposed) {
                        refreshCacheBytes()
                        toast("已删除本地缓存模组：$label")
                    }
                }
            }
            return
        }

        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("移除已启用模组前，请先连接 Root、无线调试或 Shizuku。")
            return
        }
        modTaskBusy = true
        modProgress = ModProgressState(item.id, 0L, 0L, 0L, "正在彻底移除 $label…")
        worker.execute {
            try {
                val respJson = withPrivilegeBlocking(
                    { it.removeModPack(pkg, item.id) },
                    { it.removeModPack(pkg, item.id) },
                    { it.removeModPack(pkg, item.id) },
                )
                val parsed = MiniJson.parseObject(respJson)
                val listJson = withPrivilegeBlocking(
                    { it.listInstalledMods(pkg) },
                    { it.listInstalledMods(pkg) },
                    { it.listInstalledMods(pkg) },
                )
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    if (disposed) return@runOnUiThread
                    applyListedMods(listJson)
                    if (parsed["ok"] == true) {
                        val remaining = DownloadedModLibraryStore.remove(downloadedModLibrary.toList(), item.id)
                        downloadedModLibrary.clear()
                        downloadedModLibrary.addAll(remaining)
                        persistDownloadedModLibrary()
                        val sha = item.sha256.lowercase(Locale.ROOT)
                        val stillUsed = sha.isNotEmpty() && (
                            downloadedModLibrary.any { it.sha256.equals(sha, ignoreCase = true) } ||
                                installedMods.any { it.sha256.equals(sha, ignoreCase = true) }
                            )
                        if (sha.isNotEmpty() && !stillUsed) {
                            workshopWorker.execute {
                                PayloadDownloadManager.deleteCachedHash(cacheDir, sha)
                                activity.runOnUiThread { if (!disposed) refreshCacheBytes() }
                            }
                        } else {
                            refreshCacheBytes()
                        }
                        val restored = MiniJson.longField(parsed, "restoredBundles", 0L)
                        val missing = MiniJson.longField(parsed, "missingBackups", 0L)
                        val suffix = when {
                            restored > 0L -> "（已无损还原 $restored 个原版资源并清理缓存）"
                            missing > 0L -> "（已清理缓存；部分原版备份缺失，如未恢复请在游戏内修复资源）"
                            else -> "（已移除文件并清理本地缓存）"
                        }
                        toast("已彻底删除「$label」$suffix")
                    } else {
                        toast(MiniJson.stringField(parsed, "error").ifEmpty { "移除 Mod 失败" })
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    toast("移除失败：${e.message}")
                }
            }
        }
    }

    fun removeInstalledMod(entry: InstalledModEntry) {
        deleteExternalModPermanently(
            ManagedExternalMod(
                id = entry.id,
                name = entry.name,
                version = entry.version,
                sha256 = entry.sha256,
                installKind = entry.installKind,
                declaredCount = entry.declaredCount,
                presentCount = entry.presentCount,
                modImgCount = entry.modImgCount,
                bundleCount = entry.bundleCount,
                pluginCount = entry.pluginCount,
                enabledInCurrentChannel = true,
            )
        )
    }

    fun requestPickManualCoreBundle() {
        if (busy || batchModsBusy) return
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("手动替换核心文件前，请先连接 Root、无线调试或 Shizuku。")
            return
        }
        onPickManualCoreRequest?.invoke()
    }

    fun dismissManualCorePrompt() {
        val pending = manualCorePrompt
        manualCorePrompt = null
        if (pending != null) {
            try { pending.stagedFile.delete() } catch (_: Exception) {}
        }
    }

    fun prepareManualCoreBundleUri(uri: Uri) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            return
        }
        if (busy || batchModsBusy) {
            toast("已有核心操作正在执行，请稍候。")
            return
        }
        busy = true
        val pkg = selectedPackageName
        val label = selectedChannel()?.label ?: GamePackageCatalog.classifyPackage(pkg).label
        worker.execute {
            var tempFile: File? = null
            try {
                val displayName = resolveDisplayName(uri) ?: "__data"
                val cacheDir = PayloadDownloadManager.cacheDir(appContext).apply { mkdirs() }
                tempFile = File.createTempFile("manual-core-", ".__data", cacheDir)
                val digest = MessageDigest.getInstance("SHA-256")
                var bytes = 0L
                appContext.contentResolver.openInputStream(uri).use { input ->
                    if (input == null) throw IOException("无法读取选中的文件")
                    FileOutputStream(tempFile).use { output ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            bytes += n
                            if (bytes > InstallerEngine.MAX_MANUAL_CORE_BYTES) {
                                throw IOException("文件超过 64 MB 限制，请确认选择的是星枢核心 __data 文件。")
                            }
                            digest.update(buf, 0, n)
                            output.write(buf, 0, n)
                        }
                        output.flush()
                    }
                }
                InstallerEngine.validateManualUnityFsHeader(tempFile)
                val sha = PayloadDownloadManager.hex(digest.digest())
                val staged = tempFile
                tempFile = null
                activity.runOnUiThread {
                    busy = false
                    if (disposed) {
                        try { staged.delete() } catch (_: Exception) {}
                        return@runOnUiThread
                    }
                    dismissManualCorePrompt()
                    manualCorePrompt = ManualCorePrompt(
                        packageName = pkg,
                        channelLabel = label,
                        fileName = displayName,
                        sizeBytes = bytes,
                        sha256 = sha,
                        stagedFile = staged,
                    )
                }
            } catch (e: Exception) {
                try { tempFile?.delete() } catch (_: Exception) {}
                activity.runOnUiThread {
                    busy = false
                    if (!disposed) toast(e.message ?: "校验所选核心文件失败")
                }
            }
        }
    }

    fun confirmManualCoreReplace() {
        val prompt = manualCorePrompt ?: return
        if (busy || batchModsBusy) return
        manualCorePrompt = null
        busy = true
        worker.execute {
            try {
                activity.runOnUiThread {
                    runtimeProgress = RuntimeProgressState(
                        active = true,
                        received = prompt.sizeBytes,
                        total = prompt.sizeBytes,
                        speed = 0L,
                        stage = "正在备份并手动替换核心插件文件…",
                    )
                }
                val out = withPrivilegeBlocking(
                    shizukuCall = { binder ->
                        ParcelFileDescriptor.open(prompt.stagedFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            binder.replaceCoreManual(prompt.packageName, pfd)
                        }
                    },
                    rootCall = { it.replaceCoreManual(prompt.packageName, prompt.stagedFile) },
                    adbCall = { it.replaceCoreManual(prompt.packageName, prompt.stagedFile) },
                )
                val scanJson = withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    runtimeProgress = RuntimeProgressState()
                    lastResultText = out
                    applyScannedPackages(scanJson)
                    refreshCacheBytes()
                    toast(out.lineSequence().firstOrNull() ?: out)
                }
                refreshInstalledModsAsync()
                refreshSpeedEngineStatusAsync()
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    busy = false
                    runtimeProgress = RuntimeProgressState()
                    toast(e.message ?: "手动替换未完成")
                }
            } finally {
                try { prompt.stagedFile.delete() } catch (_: Exception) {}
            }
        }
    }

    fun requestImportLocalArchive() {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("导入本地 Mod 包前，请先连接无线调试或 Shizuku。")
            return
        }
        onPickLocalArchiveRequest?.invoke()
    }

    fun installLocalArchiveUri(uri: Uri) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            return
        }
        if (modTaskBusy) {
            toast("已有 Mod 操作正在执行，请稍候。")
            return
        }
        modTaskBusy = true
        val pkg = selectedPackageName
        workshopWorker.execute {
            var tempFile: File? = null
            try {
                val displayName = resolveDisplayName(uri) ?: "local-mod.zip"
                val cacheDir = PayloadDownloadManager.cacheDir(appContext).apply { mkdirs() }
                tempFile = File.createTempFile("import-mod-", ".zip", cacheDir)
                val digest = MessageDigest.getInstance("SHA-256")
                var bytes = 0L
                appContext.contentResolver.openInputStream(uri).use { input ->
                    if (input == null) throw IOException("无法读取选中的文件")
                    FileOutputStream(tempFile).use { output ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            bytes += n
                            if (bytes > PayloadDownloadManager.MAX_PAYLOAD_BYTES) {
                                throw IOException("导入文件超过 1GB 上限")
                            }
                            digest.update(buf, 0, n)
                            output.write(buf, 0, n)
                        }
                        output.flush()
                    }
                }
                val sha = PayloadDownloadManager.hex(digest.digest())
                val cleanName = displayName.substringBeforeLast('.').ifBlank { "本地模组包" }
                val modId = "local.${sha.take(12)}"
                val cachedArchive = PayloadDownloadManager.storeVerifiedCopyToCache(cacheDir, tempFile, sha)
                activity.runOnUiThread {
                    modProgress = ModProgressState(modId, bytes, bytes, 0L, "正在校验并写入本地模组 $cleanName…")
                }
                val metaJson = MiniJson.stringify(
                    mapOf(
                        "id" to modId,
                        "name" to cleanName,
                        "version" to "1.0.0",
                        "sha256" to sha,
                        "installKind" to if (displayName.endsWith(".xspkg", true)) "xspkg" else "",
                    )
                )
                val respJson = withPrivilegeBlocking(
                    shizukuCall = { binder ->
                        ParcelFileDescriptor.open(cachedArchive, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            binder.installModPack(pkg, metaJson, pfd)
                        }
                    },
                    rootCall = { it.installModPack(pkg, metaJson, cachedArchive) },
                    adbCall = { it.installModPack(pkg, metaJson, cachedArchive) },
                )
                val parsed = MiniJson.parseObject(respJson)
                val listJson = withPrivilegeBlocking({ it.listInstalledMods(pkg) }, { it.listInstalledMods(pkg) }, { it.listInstalledMods(pkg) })
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    refreshCacheBytes()
                    if (disposed) return@runOnUiThread
                    applyListedMods(listJson)
                    if (parsed["ok"] == true) {
                        modsSubTab = "official"
                        val fileCount = MiniJson.longField(parsed, "fileCount", 0L)
                        val bundleCount = MiniJson.longField(parsed, "bundleCount", 0L)
                        val modImgCount = MiniJson.longField(parsed, "modImgCount", 0L)
                        val pluginCount = MiniJson.longField(parsed, "pluginCount", 0L)
                        val installedKind = MiniJson.stringField(parsed, "installKind")
                        val autoStatic = parsed["autoEnabledStaticPortraits"] == true
                        val runningNow = parsed["gameRunning"] == true || selectedChannel()?.running == true
                        val isModImgOrSkin = installedKind.equals("skin_pack", ignoreCase = true) || modImgCount > 0L
                        if (!installedKind.equals("xspkg", ignoreCase = true)) {
                            upsertDownloadedModEntry(
                                CachedModEntry(
                                    id = modId,
                                    name = cleanName,
                                    version = "1.0.0",
                                    sha256 = sha,
                                    sizeBytes = bytes,
                                    installKind = installedKind,
                                    fileName = displayName,
                                    source = "local",
                                    declaredCount = fileCount.toInt(),
                                    modImgCount = modImgCount.toInt(),
                                    bundleCount = bundleCount.toInt(),
                                    pluginCount = pluginCount.toInt(),
                                    savedAt = System.currentTimeMillis(),
                                )
                            )
                        }
                        val staticHint = if (autoStatic) "，已自动开启「立绘替换」" else ""
                        val restartHint = if (isModImgOrSkin && (runningNow || autoStatic || modImgCount > 0L)) {
                            "，如游戏正在运行，请重启游戏生效"
                        } else {
                            ""
                        }
                        val detail = when {
                            installedKind.equals("plugin_mod", ignoreCase = true) || pluginCount > 0L ->
                                "已写入星枢外部插件目录（$pluginCount 个插件 · 共 $fileCount 项，重启游戏生效）"
                            installedKind.equals("skin_pack", ignoreCase = true) ->
                                "已写入星枢精细皮肤目录（共 $fileCount 项$staticHint$restartHint）"
                            bundleCount > 0L && modImgCount > 0L ->
                                "写入 $modImgCount 张立绘 + $bundleCount 个资源包$staticHint$restartHint"
                            bundleCount > 0L ->
                                "替换 $bundleCount 个游戏资源包，已自动备份原版"
                            else ->
                                "写入 $fileCount 个文件$staticHint$restartHint"
                        }
                        toast("本地 Mod 导入成功：$cleanName（$detail）")
                    } else {
                        toast(MiniJson.stringField(parsed, "error").ifEmpty { "导入失败" })
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    toast("导入本地 Mod 失败：${e.message}")
                }
            } finally {
                tempFile?.delete()
            }
        }
    }

    // ---- Workshop & Lightweight Thumbnail Cache ----

    fun refreshWorkshopAsync(userInitiated: Boolean = false) {
        if (workshopLoading) return
        workshopLoading = true
        workshopError = ""
        workshopWorker.execute {
            try {
                val items = AndroidWorkshopClient.fetchAndroidMods()
                val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    workshopLoading = false
                    workshopMods.clear()
                    workshopMods.addAll(items)
                    workshopLastSyncTime = stamp
                    lastWorkshopFetchMs = SystemClock.elapsedRealtime()
                    if (userInitiated) {
                        val mobileCount = items.count { it.androidInstallable }
                        toast("工坊已实时同步：共 ${items.size} 项（手机可直装 $mobileCount 项）")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    workshopLoading = false
                    workshopError = e.message ?: "无法连接工坊"
                    if (userInitiated) {
                        toast("工坊同步失败：$workshopError")
                    }
                }
            }
        }
    }

    fun refreshWorkshopIfStale(maxAgeMs: Long = 10_000L) {
        if (workshopLoading) return
        if (workshopMods.isEmpty() || SystemClock.elapsedRealtime() - lastWorkshopFetchMs >= maxAgeMs) {
            refreshWorkshopAsync(userInitiated = false)
        }
    }

    fun openWorkshopCategory(filterKey: String) {
        workshopKindFilter = filterKey
        clearSubPages()
        activeTab = NavTab.MODS
        modsSubTab = "workshop"
        refreshWorkshopIfStale(5_000L)
    }

    fun openWorkshopModByDeepLink(modRef: String) {
        val clean = modRef.trim()
        if (!AndroidWorkshopClient.isSafeModId(clean)) return
        clearSubPages()
        activeTab = NavTab.MODS
        modsSubTab = "workshop"
        val lower = clean.lowercase(Locale.ROOT)
        val officialPrefixed = if (lower.startsWith("xingshu.launcher.")) lower else "xingshu.launcher.$lower"
        val strippedOfficial = if (lower.startsWith("xingshu.launcher.")) lower.removePrefix("xingshu.launcher.") else lower
        val localHit = workshopMods.firstOrNull { mod ->
            val idLow = mod.id.lowercase(Locale.ROOT)
            val slugLow = mod.slug.lowercase(Locale.ROOT)
            idLow == lower || slugLow == lower || idLow == officialPrefixed || slugLow == strippedOfficial
        }
        if (localHit != null) {
            workshopDetailMod = localHit
            openSubPage(SubPage.WorkshopDetail(localHit.id))
            toast("已从星枢工坊定位「${localHit.name}」，请核对后确认安装。")
            return
        }
        toast("正在从星枢工坊定位模组「$clean」…")
        workshopWorker.execute {
            try {
                val fetched = AndroidWorkshopClient.fetchModDetailByRef(clean)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    if (fetched != null) {
                        if (workshopMods.none { it.id.equals(fetched.id, ignoreCase = true) }) {
                            workshopMods.add(0, fetched)
                        }
                        workshopDetailMod = fetched
                        openSubPage(SubPage.WorkshopDetail(fetched.id))
                        toast("已定位模组「${fetched.name}」，请核对后确认安装。")
                    } else {
                        toast("未在星枢工坊找到模组「$clean」")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!disposed) {
                        toast("无法加载模组「$clean」：${e.message}")
                    }
                }
            }
        }
        refreshWorkshopIfStale(5_000L)
    }

    // ---- XingShu Platform Account & Emote Reactions ----

    internal fun getOrCreateGuestReactionId(): String {
        val existing = prefs.getString("workshopGuestReactionId", "")?.trim().orEmpty()
        if (existing.matches(Regex("^[A-Za-z0-9_-]{8,64}$"))) {
            return existing
        }
        val created = "g_" + UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString("workshopGuestReactionId", created).apply()
        return created
    }

    private fun loadGuestReactionsMultiIntoState() {
        platformUserReactions.clear()
        val raw = prefs.getString("workshopGuestReactionsMulti", "")?.trim().orEmpty()
        if (!raw.startsWith("{")) return
        try {
            val parsed = MiniJson.parseObject(raw)
            val multi = PlatformAccountClient.parseUserReactionsMulti(parsed, null)
            platformUserReactions.putAll(multi)
        } catch (_: Exception) {
        }
    }

    private fun saveGuestReactionsMultiFromState() {
        try {
            val obj = JSONObject()
            for ((modId, emotes) in platformUserReactions) {
                if (modId.isBlank() || emotes.isEmpty()) continue
                val arr = JSONArray()
                emotes.forEach { if (it.isNotBlank()) arr.put(it) }
                if (arr.length() > 0) obj.put(modId, arr)
            }
            prefs.edit().putString("workshopGuestReactionsMulti", obj.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun applyPlatformSession(session: PlatformAccountClient.SessionResult) {
        val changed = platformToken.trim() != session.token.trim() || platformUser?.id != session.user?.id
        platformToken = session.token
        prefs.edit().putString("platformToken", session.token).apply()
        platformUser = session.user
        platformUserReactions.clear()
        platformUserReactions.putAll(session.reactionsMulti)
        if (changed) help.accountChanged()
    }

    private fun clearPlatformSession() {
        val changed = platformToken.isNotBlank() || platformUser != null
        platformToken = ""
        platformUser = null
        prefs.edit().remove("platformToken").apply()
        loadGuestReactionsMultiIntoState()
        if (changed) help.accountChanged()
    }

    /** Drops a login the server no longer accepts. False when another one took its place meanwhile. */
    fun expirePlatformSession(token: String): Boolean {
        if (disposed || token.isBlank() || platformToken.trim() != token) return false
        help.feedback.loginExpired()
        clearPlatformSession()
        return true
    }

    fun refreshPlatformAccountAsync(onFailed: (() -> Unit)? = null) {
        val tok = platformToken.trim()
        if (tok.isEmpty()) return
        authWorker.execute {
            try {
                val res = PlatformAccountClient.fetchMe(tok)
                activity.runOnUiThread {
                    if (!disposed && platformToken.trim() == tok) applyPlatformSession(res)
                }
            } catch (_: PlatformAccountClient.UnauthorizedException) {
                activity.runOnUiThread { expirePlatformSession(tok) }
            } catch (_: Exception) {
                if (onFailed != null) activity.runOnUiThread { if (!disposed) onFailed() }
            }
        }
    }

    fun platformLogin(username: String, password: String) {
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            platformAuthError = "请输入用户名和密码"
            return
        }
        if (platformAuthBusy) return
        platformAuthBusy = true
        platformAuthError = ""
        val devLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Android" }
        authWorker.execute {
            try {
                val session = PlatformAccountClient.login(cleanUser, password, devLabel)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    platformAuthBusy = false
                    applyPlatformSession(session)
                    showPlatformLoginDialog = false
                    val name = session.user.displayName.ifEmpty { session.user.username }
                    toast("已登录星枢平台账号：$name (UID ${session.user.uid})")
                    val pending = pendingReactionAfterLogin
                    pendingReactionAfterLogin = null
                    if (pending != null) {
                        toggleModReaction(pending.first, pending.second)
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    platformAuthBusy = false
                    platformAuthError = e.message ?: "登录失败"
                }
            }
        }
    }

    fun platformRegister(username: String, password: String, displayName: String) {
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            platformAuthError = "请输入用户名和密码"
            return
        }
        if (platformAuthBusy) return
        platformAuthBusy = true
        platformAuthError = ""
        val devLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Android" }
        authWorker.execute {
            try {
                val session = PlatformAccountClient.register(cleanUser, password, displayName, devLabel)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    platformAuthBusy = false
                    applyPlatformSession(session)
                    showPlatformLoginDialog = false
                    val name = session.user.displayName.ifEmpty { session.user.username }
                    toast("已注册并登录星枢平台账号：$name (UID ${session.user.uid})")
                    val pending = pendingReactionAfterLogin
                    pendingReactionAfterLogin = null
                    if (pending != null) {
                        toggleModReaction(pending.first, pending.second)
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    platformAuthBusy = false
                    platformAuthError = e.message ?: "注册失败"
                }
            }
        }
    }

    fun platformLogout() {
        val tok = platformToken.trim()
        clearPlatformSession()
        toast("已退出星枢平台账号。")
        if (tok.isNotEmpty()) {
            authWorker.execute { PlatformAccountClient.logout(tok) }
        }
    }

    fun toggleModReaction(mod: AndroidWorkshopClient.WorkshopMod, emoteId: String, action: String = "toggle") {
        val cleanEmote = emoteId.trim()
        if (mod.id.isBlank()) return
        if (reactionBusyModId != null) return
        val tok = if (platformToken.isNotBlank() && platformUser != null) platformToken.trim() else ""
        val guestId = if (tok.isEmpty()) getOrCreateGuestReactionId() else ""
        reactionBusyModId = mod.id
        workshopWorker.execute {
            try {
                var usedGuest = tok.isEmpty()
                val res = try {
                    PlatformAccountClient.setModReaction(tok, guestId, mod.id, cleanEmote, action)
                } catch (_: PlatformAccountClient.UnauthorizedException) {
                    // Expired platform token: seamlessly clear session and retry as guest so the click never gets blocked
                    usedGuest = true
                    val fallbackGuest = getOrCreateGuestReactionId()
                    activity.runOnUiThread { expirePlatformSession(tok) }
                    PlatformAccountClient.setModReaction("", fallbackGuest, mod.id, cleanEmote, action)
                }
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    reactionBusyModId = null
                    val idx = workshopMods.indexOfFirst { it.id == mod.id }
                    if (idx >= 0) {
                        val updated = workshopMods[idx].withReactions(res.reactions, res.reactionTotal)
                        workshopMods[idx] = updated
                        if (workshopDetailMod?.id == mod.id) {
                            workshopDetailMod = updated
                        }
                        if (emotePickerMod?.id == mod.id) {
                            emotePickerMod = updated
                        }
                    } else if (workshopDetailMod?.id == mod.id) {
                        workshopDetailMod = workshopDetailMod?.withReactions(res.reactions, res.reactionTotal)
                    }
                    if (res.userReactionsMulti.isNotEmpty() || action.equals("clear", ignoreCase = true)) {
                        platformUserReactions.clear()
                        platformUserReactions.putAll(res.userReactionsMulti)
                    } else if (res.viewerEmoteIds.isEmpty()) {
                        platformUserReactions.remove(mod.id)
                    } else {
                        platformUserReactions[mod.id] = res.viewerEmoteIds
                    }
                    if (usedGuest) {
                        saveGuestReactionsMultiFromState()
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    reactionBusyModId = null
                    toast("表情回应失败：${e.message}")
                }
            }
        }
    }

    fun requestEmoteBitmap(emoteId: String) {
        val clean = emoteId.trim()
        if (clean.isEmpty() || !clean.matches(Regex("[A-Za-z0-9_.-]{1,80}"))) return
        val diskDir = File(appContext.cacheDir, "emotes")
        val diskFile = File(diskDir, "$clean.webp")
        if (!emoteFiles.containsKey(clean) && diskFile.isFile && diskFile.length() >= 16L) {
            emoteFiles[clean] = diskFile
        }
        val cached = emoteMemCache.get(clean)
        if (cached != null && diskFile.isFile) {
            if (!emoteBitmaps.containsKey(clean)) emoteBitmaps[clean] = cached
            return
        }
        synchronized(emotePending) {
            if (!emotePending.add(clean)) return
        }
        thumbWorker.execute {
            try {
                diskDir.mkdirs()
                val raw: ByteArray = if (diskFile.isFile && diskFile.length() in 16L..(2 * 1024 * 1024L)) {
                    diskFile.readBytes()
                } else {
                    val url = GameEmoteCatalog.imageUrl(clean)
                    val safeUrl = PayloadDownloadManager.validateOfficialUrl(url)
                    val conn = (safeUrl.openConnection() as HttpsURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 8000
                        readTimeout = 10000
                        requestMethod = "GET"
                    }
                    try {
                        if (conn.responseCode != 200) return@execute
                        val downloaded = conn.inputStream.use { input ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val n = input.read(buf)
                                if (n == -1) break
                                total += n
                                if (total > 2 * 1024 * 1024) return@execute
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        }
                        try {
                            val tmp = File(diskDir, "$clean.webp.tmp")
                            FileOutputStream(tmp).use { it.write(downloaded) }
                            tmp.renameTo(diskFile)
                        } catch (_: Exception) { }
                        downloaded
                    } finally {
                        conn.disconnect()
                    }
                }
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
                val maxDim = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                val sample = if (maxDim > 160) Integer.highestOneBit(maxDim / 80).coerceAtLeast(2) else 1
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts) ?: return@execute
                val img = bmp.asImageBitmap()
                emoteMemCache.put(clean, img)
                activity.runOnUiThread {
                    if (!disposed) {
                        emoteBitmaps[clean] = img
                        if (diskFile.isFile) {
                            emoteFiles[clean] = diskFile
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                synchronized(emotePending) { emotePending.remove(clean) }
            }
        }
    }

    fun requestWorkshopThumbnail(url: String) {
        if (url.isBlank()) return
        val cached = thumbCache.get(url)
        if (cached != null) {
            if (!thumbnails.containsKey(url)) thumbnails[url] = cached
            return
        }
        synchronized(thumbPending) {
            if (!thumbPending.add(url)) return
        }
        thumbWorker.execute {
            try {
                val safeUrl = PayloadDownloadManager.validateOfficialUrl(url)
                val conn = (safeUrl.openConnection() as HttpsURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 8000
                    readTimeout = 10000
                    requestMethod = "GET"
                }
                try {
                    if (conn.responseCode != 200) return@execute
                    val raw = conn.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            total += n
                            if (total > 2 * 1024 * 1024) return@execute
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
                    val maxDim = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                    val sample = if (maxDim > 384) Integer.highestOneBit(maxDim / 192).coerceAtLeast(2) else 1
                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts) ?: return@execute
                    val img = bmp.asImageBitmap()
                    thumbCache.put(url, img)
                    activity.runOnUiThread {
                        if (!disposed) thumbnails[url] = img
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Exception) {
            } finally {
                synchronized(thumbPending) { thumbPending.remove(url) }
            }
        }
    }

    fun findInstalledWorkshopMod(mod: AndroidWorkshopClient.WorkshopMod): InstalledModEntry? {
        return installedMods.firstOrNull {
            it.id == mod.id ||
                (mod.fileName.isNotBlank() && it.name.equals(mod.fileName, ignoreCase = true))
        }
    }

    fun hasWorkshopModUpdate(mod: AndroidWorkshopClient.WorkshopMod): Boolean {
        if (!mod.androidInstallable || mod.isXspkgModule()) return false
        val installed = findInstalledWorkshopMod(mod)
        if (installed != null) {
            return AndroidWorkshopClient.hasModUpdateForMod(
                installed.version,
                installed.sha256,
                mod,
                installed.isXspkgModule(),
            )
        }
        val cached = downloadedModLibrary.firstOrNull { it.id.equals(mod.id, ignoreCase = true) } ?: return false
        return AndroidWorkshopClient.hasModUpdateForMod(
            cached.version,
            cached.sha256,
            mod,
            cached.isXspkgModule(),
        )
    }

    fun downloadAndInstallWorkshopMod(mod: AndroidWorkshopClient.WorkshopMod) {
        if (!mod.androidInstallable) {
            toast("该模组当前仅提供 PC 端资源包，可在网页版查看详情或等待作者发布手机版。")
            return
        }
        if (modTaskBusy) {
            toast("已有 Mod 下载安装任务正在进行中。")
            return
        }
        val isUpdating = hasWorkshopModUpdate(mod)
        modTaskBusy = true
        val cacheDir = PayloadDownloadManager.cacheDir(appContext)
        val pkg = selectedPackageName
        modProgress = ModProgressState(
            mod.id,
            0L,
            mod.sizeBytes,
            0L,
            if (isUpdating) "正在准备更新 ${mod.name}…" else "正在准备下载 ${mod.name}…",
        )

        workshopWorker.execute {
            try {
                val zipFile = PayloadDownloadManager.ensureDownloaded(
                    cacheDir,
                    mod.downloadUrl,
                    mod.sha256,
                    mod.sizeBytes,
                    mod.name,
                ) { received, total, speed, stage ->
                    activity.runOnUiThread {
                        modProgress = ModProgressState(mod.id, received, total, speed, stage)
                    }
                }

                // Immediately register in shared local library so even before enabling or switching channels,
                // the downloaded archive is reusable without ever downloading again.
                if (!mod.isXspkgModule()) {
                    val baseCached = CachedModEntry(
                        id = mod.id,
                        name = mod.name,
                        version = mod.version,
                        versionId = mod.versionId,
                        sha256 = mod.sha256,
                        sizeBytes = if (mod.sizeBytes > 0L) mod.sizeBytes else zipFile.length(),
                        installKind = mod.installKind,
                        fileName = mod.fileName,
                        downloadUrl = mod.downloadUrl,
                        source = "workshop",
                        savedAt = System.currentTimeMillis(),
                    )
                    activity.runOnUiThread {
                        if (!disposed) upsertDownloadedModEntry(baseCached)
                    }
                }

                if (!isPrivilegeReady()) {
                    activity.runOnUiThread {
                        modTaskBusy = false
                        modProgress = ModProgressState()
                        refreshCacheBytes()
                        pendingCachedModHintAfterConnect = true
                        showConnectSheet = true
                        toast("「${mod.name}」仅下载到本地缓存，尚未装入游戏！请先连接权限，再到「我的模组」打开开关即可秒装。")
                    }
                    return@execute
                }

                activity.runOnUiThread {
                    modProgress = ModProgressState(
                        mod.id, mod.sizeBytes, mod.sizeBytes, 0L,
                        when {
                            mod.isXspkgModule() -> "正在写入并启用官方模块…"
                            mod.isPluginMod() -> "正在校验并写入星枢外部插件 (xingshu/plugins/)…"
                            mod.isBundleMod() -> "正在校验并原位写入资源包（自动备份原版）…"
                            else -> "正在解压写入游戏资源目录…"
                        },
                    )
                }

                val metaJson = MiniJson.stringify(
                    mapOf(
                        "id" to mod.id,
                        "name" to mod.name,
                        "version" to mod.version,
                        "sha256" to mod.sha256,
                        "installKind" to mod.installKind,
                    )
                )

                val respJson = withPrivilegeBlocking(
                    shizukuCall = { binder ->
                        ParcelFileDescriptor.open(zipFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            binder.installModPack(pkg, metaJson, pfd)
                        }
                    },
                    rootCall = { it.installModPack(pkg, metaJson, zipFile) },
                    adbCall = { it.installModPack(pkg, metaJson, zipFile) },
                )

                val parsed = MiniJson.parseObject(respJson)
                val listJson = withPrivilegeBlocking({ it.listInstalledMods(pkg) }, { it.listInstalledMods(pkg) }, { it.listInstalledMods(pkg) })
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    refreshCacheBytes()
                    if (disposed) return@runOnUiThread
                    applyListedMods(listJson)
                    if (parsed["ok"] == true) {
                        val fileCount = MiniJson.longField(parsed, "fileCount", 0L)
                        val installedKind = MiniJson.stringField(parsed, "installKind").ifEmpty { mod.installKind }
                        val modImgCount = MiniJson.longField(parsed, "modImgCount", 0L).toInt()
                        val bundleCount = MiniJson.longField(parsed, "bundleCount", 0L).toInt()
                        val pluginCount = MiniJson.longField(parsed, "pluginCount", 0L).toInt()
                        val autoStatic = parsed["autoEnabledStaticPortraits"] == true
                        val runningNow = parsed["gameRunning"] == true || selectedChannel()?.running == true
                        val isModImgOrSkin = installedKind.equals("skin_pack", ignoreCase = true) || modImgCount > 0
                        if (!mod.isXspkgModule() && !installedKind.equals("xspkg", ignoreCase = true)) {
                            upsertDownloadedModEntry(
                                CachedModEntry(
                                    id = mod.id,
                                    name = mod.name,
                                    version = mod.version,
                                    versionId = mod.versionId,
                                    sha256 = mod.sha256,
                                    sizeBytes = if (mod.sizeBytes > 0L) mod.sizeBytes else zipFile.length(),
                                    installKind = installedKind,
                                    fileName = mod.fileName,
                                    downloadUrl = mod.downloadUrl,
                                    source = "workshop",
                                    declaredCount = fileCount.toInt(),
                                    modImgCount = modImgCount,
                                    bundleCount = bundleCount,
                                    pluginCount = pluginCount,
                                    savedAt = System.currentTimeMillis(),
                                )
                            )
                        }
                        val pluginHint = if (installedKind.equals("plugin_mod", ignoreCase = true)) {
                            "，需安装星枢核心框架并重启游戏生效"
                        } else {
                            ""
                        }
                        val staticHint = if (autoStatic) "，已自动开启「立绘替换」" else ""
                        val restartHint = if (isModImgOrSkin && (runningNow || autoStatic || isUpdating || modImgCount > 0)) {
                            "，如游戏正在运行，请重启游戏生效"
                        } else {
                            ""
                        }
                        reportSingleWorkshopDownloadAsync(mod.id, mod.versionId, mod.sizeBytes)
                        if (isUpdating) {
                            val verSuffix = if (mod.version.isNotBlank()) " v${mod.version}" else ""
                            toast("更新成功：${mod.name}$verSuffix（共写入 $fileCount 项$staticHint$restartHint$pluginHint）")
                        } else {
                            toast("安装成功：${mod.name}（共写入 $fileCount 项$staticHint$restartHint$pluginHint）")
                        }
                    } else {
                        toast("${if (isUpdating) "更新" else "安装"}未完成：${MiniJson.stringField(parsed, "error")}")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    modTaskBusy = false
                    modProgress = ModProgressState()
                    toast("${if (isUpdating) "更新" else "安装"}「${mod.name}」失败：${e.message}")
                }
            }
        }
    }

    private fun reportOfficialModulesCountAsync(moduleIds: List<String>) {
        if (disposed || moduleIds.isEmpty()) return
        val token = platformToken
        workshopWorker.execute {
            try {
                val counts = AndroidWorkshopClient.reportOfficialModulesInstalled(moduleIds, token)
                if (counts.isEmpty() || disposed) return@execute
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    for (i in workshopMods.indices) {
                        val cur = workshopMods[i]
                        val updated = counts[cur.id]
                        if (updated != null && updated > cur.downloads) {
                            workshopMods[i] = cur.withDownloads(updated)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun reportSingleWorkshopDownloadAsync(modId: String, versionId: String, bytesReceived: Long) {
        if (disposed || modId.isBlank() || bytesReceived <= 0L) return
        val token = platformToken
        workshopWorker.execute {
            try {
                val updated = AndroidWorkshopClient.reportDownloadComplete(modId, versionId, bytesReceived, token)
                    ?: return@execute
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    for (i in workshopMods.indices) {
                        val cur = workshopMods[i]
                        if (cur.id == modId && updated > cur.downloads) {
                            workshopMods[i] = cur.withDownloads(updated)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    // ---- Appearance / Wallpaper Customization ----

    fun selectThemePreset(id: String) {
        themeId = id
        prefs.edit().putString("themeId", id).apply()
    }

    fun applyCustomHexColor(rawHex: String) {
        val norm = ThemePalette.normalizeHex(rawHex)
        customThemeHex = norm
        themeId = "custom"
        prefs.edit().putString("themeId", "custom").putString("customThemeHex", norm).apply()
        toast("已切换自定义主题色：$norm")
    }

    fun selectBrightnessMode(mode: ThemeBrightnessMode) {
        brightnessMode = mode
        prefs.edit()
            .putString("brightnessMode", mode.prefValue)
            .putBoolean("customThemeDark", mode == ThemeBrightnessMode.DARK)
            .apply()
    }

    fun updateWallpaperAlpha(alpha: Float) {
        val clamped = alpha.coerceIn(0.08f, 0.72f)
        wallpaperAlpha = clamped
        prefs.edit().putFloat("wallpaperAlpha", clamped).apply()
    }

    fun updateWallpaperBlur(blur: Float) {
        val clamped = blur.coerceIn(0f, 100f)
        wallpaperBlur = clamped
        prefs.edit().putFloat("wallpaperBlur", clamped).apply()
    }

    fun requestPickWallpaper() {
        onPickWallpaperRequest?.invoke()
    }

    fun importWallpaperUri(uri: Uri) {
        worker.execute {
            try {
                val dir = File(appContext.filesDir, "wallpaper").apply { mkdirs() }
                val dest = File(dir, "custom_wallpaper.bin")
                val tmp = File(dir, "custom_wallpaper.tmp")
                appContext.contentResolver.openInputStream(uri).use { input ->
                    if (input == null) throw IOException("无法读取所选图片")
                    FileOutputStream(tmp).use { output ->
                        val buf = ByteArray(32768)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            total += n
                            if (total > 24 * 1024 * 1024) throw IOException("壁纸图片大小超出 24 MB 上限")
                            output.write(buf, 0, n)
                        }
                        output.flush()
                    }
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    FileInputStream(tmp).use { i -> FileOutputStream(dest).use { o -> i.copyTo(o) } }
                    tmp.delete()
                }
                val img = decodeBoundedBitmap(dest, 1920)
                    ?: throw IOException("无法解码该图片格式")
                activity.runOnUiThread {
                    if (!disposed) {
                        wallpaperBitmap = img
                        prefs.edit().putBoolean("wallpaperEnabled", true).apply()
                        toast("已设置自定义启动器壁纸。")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread { toast("设置壁纸失败：${e.message}") }
            }
        }
    }

    fun clearWallpaper() {
        wallpaperBitmap = null
        prefs.edit().putBoolean("wallpaperEnabled", false).apply()
        File(appContext.filesDir, "wallpaper/custom_wallpaper.bin").delete()
        toast("已恢复默认纯净背景。")
    }

    // ---- Game Customize (Lobby Background, Fonts & Home UI Debug) ----

    fun requestPickLobbyBgImage() {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，即可向游戏目录导入大厅背景。")
            return
        }
        onPickLobbyBgImageRequest?.invoke()
    }

    fun requestPickLobbyBgVideo() {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，即可向游戏目录导入视频背景。")
            return
        }
        onPickLobbyBgVideoRequest?.invoke()
    }

    fun requestPickCustomFont() {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，即可导入游戏自定义字体。")
            return
        }
        onPickCustomFontRequest?.invoke()
    }

    fun refreshCustomizeStateAsync(userInitiated: Boolean = false) {
        if (!isPrivilegeReady()) {
            if (userInitiated) {
                showConnectSheet = true
                toast("请先连接无线调试或 Shizuku，再同步游戏自定义配置。")
            }
            return
        }
        if (customizeLoading) return
        val pkg = selectedPackageName
        customizeLoading = true
        worker.execute {
            try {
                val bgJson = executeCustomizeOpBlocking(pkg, "lobbybg_state", "{}")
                val tuningJson = executeCustomizeOpBlocking(pkg, "tuning_get", "{}")
                val cardArtJson = executeCustomizeOpBlocking(pkg, "cardart_state", "{}")
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeLoading = false
                    applyLobbyBgStateJson(bgJson)
                    applyCustomizeTuningJson(tuningJson)
                    applyCardArtStateJson(cardArtJson)
                    if (userInitiated) toast("已刷新游戏外观与自定义配置。")
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeLoading = false
                    if (userInitiated) toast("读取游戏自定义配置失败：${e.message}")
                }
            }
        }
    }

    fun saveLobbyBgConfig(next: LobbyBgConfigState, successToast: String? = null) {
        lobbyBgConfig = next
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，才能写入游戏大厅背景配置。")
            return
        }
        if (customizeBusy) return
        val pkg = selectedPackageName
        val payload = lobbyBgConfigToJson(next)
        customizeBusy = true
        worker.execute {
            try {
                val resp = executeCustomizeOpBlocking(pkg, "lobbybg_save", payload)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    val err = applyLobbyBgStateJson(resp)
                    if (err != null) toast(err) else if (successToast != null) toast(successToast)
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    toast("保存大厅背景配置失败：${e.message}")
                }
            }
        }
    }

    fun selectLobbyBgFile(fileName: String) {
        val next = lobbyBgConfig.copy(enabled = true, selectedFile = fileName)
        saveLobbyBgConfig(next, "已切换大厅背景：$fileName")
    }

    fun deleteLobbyBgFile(fileName: String) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，再删除背景素材。")
            return
        }
        if (customizeBusy) return
        val pkg = selectedPackageName
        val payload = JSONObject().put("fileName", fileName).toString()
        customizeBusy = true
        worker.execute {
            try {
                val resp = executeCustomizeOpBlocking(pkg, "lobbybg_delete", payload)
                deleteCachedLobbyBgPreview(fileName)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    val err = applyLobbyBgStateJson(resp)
                    if (err != null) toast(err) else toast("已删除背景素材：$fileName")
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    toast("删除背景素材失败：${e.message}")
                }
            }
        }
    }

    fun resetLobbyBgToDefault() {
        val reset = LobbyBgConfigState(
            enabled = false,
            selectedFile = "",
            syncSubPanels = false,
            randomOnLobby = false,
            fillMode = "cover",
            brightness = 1.0f,
            speed = 1.0f,
            muted = true,
            volume = 0.70f,
            muteVanillaBgm = false,
        )
        saveLobbyBgConfig(reset, "已恢复游戏原版大厅背景设置。")
    }

    fun importLobbyBgMediaUri(uri: Uri, isVideo: Boolean) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，即可导入大厅背景。")
            return
        }
        if (customizeBusy) {
            toast("正在处理其他自定义任务，请稍候。")
            return
        }
        val pkg = selectedPackageName
        customizeBusy = true
        customizeProgressText = if (isVideo) "正在读取视频文件…" else "正在读取图片文件…"
        worker.execute {
            var tempFile: File? = null
            var xsvidTempFile: File? = null
            try {
                val rawName = resolveDisplayName(uri) ?: if (isVideo) "custom_lobby_bg.mp4" else "custom_lobby_bg.png"
                val safeName = sanitizeLocalImportFileName(rawName, if (isVideo) "custom_lobby_bg.mp4" else "custom_lobby_bg.png")
                val cacheRoot = File(appContext.cacheDir, "customize_stage").apply { mkdirs() }
                tempFile = File(cacheRoot, "import_lobby_${System.currentTimeMillis()}.bin")
                copyUriToFile(uri, tempFile, 300L * 1024L * 1024L)

                val needXsvidTranscode = AndroidLobbyVideoTranscoder.isTranscodableVideoFile(safeName)
                val targetFileName = if (needXsvidTranscode) {
                    replaceFileExtension(safeName, ".xsvid")
                } else {
                    safeName
                }

                val previewBmp = generateAndSaveMediaPreview(tempFile, safeName, targetFileName)

                var transcodeResult: AndroidLobbyVideoTranscoder.TranscodeResult? = null
                val uploadFile: File = if (needXsvidTranscode) {
                    xsvidTempFile = File(cacheRoot, "transcode_lobby_${System.currentTimeMillis()}.xsvid")
                    transcodeResult = AndroidLobbyVideoTranscoder.transcodeVideoToXsvid(tempFile, xsvidTempFile) { pct, msg ->
                        activity.runOnUiThread {
                            if (!disposed) customizeProgressText = "$msg ($pct%)"
                        }
                    }
                    xsvidTempFile
                } else {
                    tempFile
                }

                activity.runOnUiThread {
                    if (!disposed) customizeProgressText = "正在写入游戏目录 lobbybg/…"
                }
                val importJson = executeCustomizeImportBlocking(pkg, "lobbybg", targetFileName, uploadFile)
                val parsedImport = MiniJson.parseObject(importJson)
                val err = MiniJson.stringField(parsedImport, "error")
                if (err.isNotEmpty()) throw IOException(err)

                val importedName = MiniJson.stringField(parsedImport, "fileName").ifEmpty { targetFileName }
                val nextCfg = lobbyBgConfig.copy(enabled = true, selectedFile = importedName)
                val saveResp = executeCustomizeOpBlocking(pkg, "lobbybg_save", lobbyBgConfigToJson(nextCfg))

                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    customizeProgressText = ""
                    if (previewBmp != null) lobbyBgPreviews[importedName] = previewBmp
                    val saveErr = applyLobbyBgStateJson(saveResp)
                    if (saveErr != null) {
                        toast(saveErr)
                    } else {
                        val suffix = if (transcodeResult != null) {
                            String.format(Locale.US, "（已转码完整 %.1f 秒 · %d 帧）", transcodeResult.durationSeconds, transcodeResult.frameCount)
                        } else if (needXsvidTranscode) {
                            "（已硬件转码为手机动态包）"
                        } else {
                            ""
                        }
                        toast("已导入并启用大厅背景：$importedName$suffix")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    customizeProgressText = ""
                    toast("导入大厅背景失败：${e.message}")
                }
            } finally {
                tempFile?.delete()
                xsvidTempFile?.delete()
            }
        }
    }

    private fun replaceFileExtension(name: String, newExt: String): String {
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        return (stem.take(150).ifEmpty { "custom_lobby_bg" }) + newExt
    }

    fun saveCustomizeTuning(next: CustomizeTuningState, successToast: String? = null) {
        customizeTuning = next
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，再写入游戏自定义调试配置。")
            return
        }
        if (customizeBusy) return
        val pkg = selectedPackageName
        val payload = customizeTuningToJson(next)
        customizeBusy = true
        worker.execute {
            try {
                val resp = executeCustomizeOpBlocking(pkg, "tuning_save", payload)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    val err = applyCustomizeTuningJson(resp)
                    if (err != null) toast(err) else if (successToast != null) toast(successToast)
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    toast("保存调试配置失败：${e.message}")
                }
            }
        }
    }

    fun resetHomeUiDebug() {
        val next = customizeTuning.copy(homeUiDebug = HomeUiDebugState())
        saveCustomizeTuning(next, "已恢复主界面默认调试参数。")
    }

    fun importCustomFontUri(uri: Uri) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接无线调试或 Shizuku，即可导入游戏字体。")
            return
        }
        if (customizeBusy) {
            toast("正在处理其他自定义任务，请稍候。")
            return
        }
        val pkg = selectedPackageName
        customizeBusy = true
        worker.execute {
            var tempFile: File? = null
            try {
                val rawName = resolveDisplayName(uri) ?: "custom_font.ttf"
                val safeName = sanitizeLocalImportFileName(rawName, "custom_font.ttf")
                val cacheRoot = File(appContext.cacheDir, "customize_stage").apply { mkdirs() }
                tempFile = File(cacheRoot, "import_font_${System.currentTimeMillis()}.bin")
                copyUriToFile(uri, tempFile, 32L * 1024L * 1024L)

                val importJson = executeCustomizeImportBlocking(pkg, "fonts", safeName, tempFile)
                val parsed = MiniJson.parseObject(importJson)
                val err = MiniJson.stringField(parsed, "error")
                if (err.isNotEmpty()) throw IOException(err)

                val importedName = MiniJson.stringField(parsed, "fileName").ifEmpty { safeName }
                val next = customizeTuning.copy(selectedFontFile = importedName)
                val saveResp = executeCustomizeOpBlocking(pkg, "tuning_save", customizeTuningToJson(next))

                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    val saveErr = applyCustomizeTuningJson(saveResp)
                    if (saveErr != null) toast(saveErr) else toast("已导入并选中字体：$importedName")
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    toast("导入字体失败：${e.message}")
                }
            } finally {
                tempFile?.delete()
            }
        }
    }

    private fun executeCustomizeOpBlocking(pkg: String, op: String, payloadJson: String): String {
        return withPrivilegeBlocking(
            { it.manageCustomize(pkg, op, payloadJson) },
            { it.manageCustomize(pkg, op, payloadJson) },
            { it.manageCustomize(pkg, op, payloadJson) },
        )
    }

    /** One log file of the plugin or the game, by a name from [DiagnosticLogs]. Reply of the engine as is. */
    internal fun readDiagnosticLogBlocking(pkg: String, name: String): String =
        executeCustomizeOpBlocking(pkg, "diag_log", MiniJson.stringify(mapOf("name" to name)))

    private fun executeCustomizeImportBlocking(pkg: String, targetKind: String, fileName: String, staged: File): String {
        return withPrivilegeBlocking(
            shizukuCall = { binder ->
                val pfd = ParcelFileDescriptor.open(staged, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    binder.importCustomizeFile(pkg, targetKind, fileName, pfd)
                } finally {
                    try { pfd.close() } catch (_: Exception) {}
                }
            },
            rootCall = { it.importCustomizeFile(pkg, targetKind, fileName, staged) },
            adbCall = { it.importCustomizeFile(pkg, targetKind, fileName, staged) },
        )
    }

    // ---- Standalone Cross-Version Pure Speed Micro-Engine ----

    fun refreshSpeedEngineStatusAsync() {
        if (!isPrivilegeReady() || disposed) return
        val pkg = selectedPackageName
        worker.execute {
            if (disposed) return@execute
            try {
                val resp = executeSpeedEngineBlocking(pkg, "status", "{}", null)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    applySpeedEngineResponseJson(resp, preservePreferredWhenInactive = true)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun updateSpeedEnginePreferences(scale: Float, protectThinking: Boolean) {
        val cleanScale = (Math.round(scale.coerceIn(1.0f, 10.0f) * 2f) / 2f).coerceIn(1.0f, 10.0f)
        prefs.edit()
            .putFloat("speedEngineScale", cleanScale)
            .putBoolean("speedEngineProtectThinking", protectThinking)
            .apply()
        speedEngine = speedEngine.copy(scale = cleanScale, protectThinking = protectThinking, notice = "")
        if (isPrivilegeReady() && speedEngine.bundleState == "speed_micro") {
            applySpeedEngine(enabled = speedEngine.enabled, scale = cleanScale, protectThinking = protectThinking)
        }
    }

    fun applySpeedEngine(enabled: Boolean, scale: Float = speedEngine.scale, protectThinking: Boolean = speedEngine.protectThinking) {
        val cleanScale = (Math.round(scale.coerceIn(1.0f, 10.0f) * 10.0f) / 10.0f).coerceIn(1.0f, 10.0f)
        prefs.edit()
            .putFloat("speedEngineScale", cleanScale)
            .putBoolean("speedEngineProtectThinking", protectThinking)
            .apply()
        if (!isPrivilegeReady()) {
            speedEngine = speedEngine.copy(
                scale = cleanScale,
                protectThinking = protectThinking,
                notice = "请先连接 Root / 无线调试 / Shizuku 授权后开启极速引擎。",
            )
            showConnectSheet = true
            toast("请先连接授权后开启极速引擎")
            return
        }
        if (speedEngineBusy || busy) return
        val pkg = selectedPackageName
        val needDll = enabled && (speedEngine.bundleState != "speed_micro" || !speedEngine.microDllInstalled)
        speedEngineBusy = true
        speedEngine = speedEngine.copy(scale = cleanScale, protectThinking = protectThinking, notice = "")

        val payloadJson = JSONObject().apply {
            put("enabled", enabled)
            put("scale", cleanScale.toDouble())
            put("protectThinking", protectThinking)
            put("updatedAt", System.currentTimeMillis())
        }.toString()

        worker.execute {
            try {
                val stagedDll = if (needDll) ensureExtractedSpeedMicroAssetBlocking() else null
                val resp = executeSpeedEngineBlocking(pkg, "apply", payloadJson, stagedDll)
                val parsed = MiniJson.parseObject(resp)
                val err = MiniJson.stringField(parsed, "error")
                val justPatched = MiniJson.boolField(parsed, "justPatched", false)
                val liveUpdated = MiniJson.boolField(parsed, "liveUpdated", false)
                val scanJson = if (justPatched && err.isEmpty()) {
                    try {
                        withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    speedEngineBusy = false
                    if (scanJson != null) {
                        applyScannedPackages(scanJson)
                    }
                    val parseErr = applySpeedEngineResponseJson(resp, preservePreferredWhenInactive = false)
                    if (parseErr != null) {
                        speedEngine = speedEngine.copy(notice = parseErr)
                        appendLog("极速引擎操作未完成：$parseErr")
                        toast(parseErr)
                    } else if (justPatched) {
                        val verTag = speedEngine.catalogVersion.ifEmpty { speedEngine.gameVersion }.ifEmpty { "当前版本" }
                        val msg = String.format(
                            Locale.US,
                            "极速引擎已自动适配（%s）并开启 %.1fx，启动游戏即生效；局内随时可切回实时调速。",
                            verTag,
                            speedEngine.scale,
                        )
                        speedEngine = speedEngine.copy(notice = msg)
                        appendLog(msg)
                        toast(msg)
                    } else if (liveUpdated) {
                        val msg = if (speedEngine.enabled) {
                            String.format(Locale.US, "极速引擎已实时调整为 %.1fx。", speedEngine.scale)
                        } else {
                            "极速引擎已实时暂停（恢复 1.0x 原速）。"
                        }
                        speedEngine = speedEngine.copy(notice = "")
                        appendLog(msg)
                        toast(msg)
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    speedEngineBusy = false
                    val msg = e.message ?: "极速引擎操作失败"
                    speedEngine = speedEngine.copy(notice = msg)
                    appendLog("极速引擎异常：$msg")
                    toast(msg)
                }
            }
        }
    }

    fun restoreSpeedEngineVanilla() {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接授权后再还原纯净原版")
            return
        }
        if (speedEngineBusy || busy) return
        val pkg = selectedPackageName
        speedEngineBusy = true
        speedEngine = speedEngine.copy(notice = "")

        worker.execute {
            try {
                val resp = executeSpeedEngineBlocking(pkg, "restore", "{}", null)
                val parsed = MiniJson.parseObject(resp)
                val err = MiniJson.stringField(parsed, "error")
                val scanJson = if (err.isEmpty()) {
                    try {
                        withPrivilegeBlocking({ it.scanPackages() }, { it.scanPackages() }, { it.scanPackages() })
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    speedEngineBusy = false
                    if (scanJson != null) {
                        applyScannedPackages(scanJson)
                    }
                    val parseErr = applySpeedEngineResponseJson(resp, preservePreferredWhenInactive = true)
                    if (parseErr != null) {
                        speedEngine = speedEngine.copy(notice = parseErr)
                        appendLog("极速引擎还原失败：$parseErr")
                        toast(parseErr)
                    } else {
                        val msg = "已卸载独立极速引擎并 100% 无损还原官方原版。"
                        speedEngine = speedEngine.copy(notice = msg)
                        appendLog(msg)
                        toast(msg)
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    speedEngineBusy = false
                    val msg = e.message ?: "还原原版失败"
                    speedEngine = speedEngine.copy(notice = msg)
                    toast(msg)
                }
            }
        }
    }

    private fun ensureExtractedSpeedMicroAssetBlocking(): File {
        val target = File(appContext.cacheDir, "xingshu-speed-micro-${PayloadSpec.SPEED_MICRO_SHA256.take(12)}.bin")
        if (target.isFile && target.length() == PayloadSpec.SPEED_MICRO_SIZE && sha256File(target) == PayloadSpec.SPEED_MICRO_SHA256) {
            return target
        }
        val tmp = File(appContext.cacheDir, "${target.name}.tmp")
        try {
            appContext.assets.open("speed-micro.bin").use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                    }
                    output.fd.sync()
                }
            }
            if (sha256File(tmp) != PayloadSpec.SPEED_MICRO_SHA256) {
                throw IOException("内置极速微内核校验失败，请重新安装启动器")
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                FileInputStream(tmp).use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                }
                tmp.delete()
            }
            return target
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16384)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { String.format(Locale.US, "%02x", it.toInt() and 0xFF) }
    }

    private fun executeSpeedEngineBlocking(pkg: String, op: String, payloadJson: String, stagedMicroDll: File?): String {
        return withPrivilegeBlocking(
            shizukuCall = { binder ->
                val pfd = if (stagedMicroDll != null && stagedMicroDll.isFile) {
                    ParcelFileDescriptor.open(stagedMicroDll, ParcelFileDescriptor.MODE_READ_ONLY)
                } else {
                    null
                }
                try {
                    binder.manageSpeedEngine(pkg, op, payloadJson, pfd)
                } finally {
                    try { pfd?.close() } catch (_: Exception) {}
                }
            },
            rootCall = { it.manageSpeedEngine(pkg, op, payloadJson, stagedMicroDll) },
            adbCall = { it.manageSpeedEngine(pkg, op, payloadJson, stagedMicroDll) },
        )
    }

    private fun applySpeedEngineResponseJson(json: String, preservePreferredWhenInactive: Boolean): String? {
        return try {
            val root = MiniJson.parseObject(json)
            val err = MiniJson.stringField(root, "error")
            if (err.isNotEmpty()) return err

            val bundleState = MiniJson.stringField(root, "bundleState").ifEmpty { "unverified" }
            val enabled = MiniJson.boolField(root, "enabled", false)
            val updatedAt = MiniJson.longField(root, "updatedAt", 0L)
            val remoteScale = ((root["scale"] as? Number)?.toFloat() ?: speedEngine.scale).coerceIn(1.0f, 10.0f)
            val remoteProtect = MiniJson.boolField(root, "protectThinking", speedEngine.protectThinking)
            val keepLocalPref = preservePreferredWhenInactive && bundleState != "speed_micro" && updatedAt == 0L
            val nextScale = if (keepLocalPref) speedEngine.scale else remoteScale
            val nextProtect = if (keepLocalPref) speedEngine.protectThinking else remoteProtect

            speedEngine = speedEngine.copy(
                bundleState = bundleState,
                enabled = enabled,
                scale = nextScale,
                protectThinking = nextProtect,
                gameRunning = MiniJson.boolField(root, "gameRunning", false),
                runtimeAlive = MiniJson.boolField(root, "runtimeAlive", false),
                runtimeEnabled = MiniJson.boolField(root, "runtimeEnabled", false),
                runtimeScale = ((root["runtimeScale"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.5f, 10.0f),
                protectedTimers = MiniJson.longField(root, "protectedTimers", 0L),
                catalogVersion = MiniJson.stringField(root, "catalogVersion"),
                gameVersion = MiniJson.stringField(root, "gameVersion"),
                hasBackup = MiniJson.boolField(root, "hasBackup", false),
                microDllInstalled = MiniJson.boolField(root, "microDllInstalled", false),
                notice = if (bundleState == "speed_micro") speedEngine.notice else "",
            )
            null
        } catch (e: Exception) {
            e.message ?: "解析极速引擎状态失败"
        }
    }

    private fun applyLobbyBgStateJson(json: String): String? {
        return try {
            val root = MiniJson.parseObject(json)
            val err = MiniJson.stringField(root, "error")
            if (err.isNotEmpty()) return err

            lobbyBgDir = MiniJson.stringField(root, "lobbyBgDir")
            val cfg = MiniJson.objectField(root, "config")
            if (cfg != null) {
                lobbyBgConfig = LobbyBgConfigState(
                    enabled = MiniJson.boolField(cfg, "enabled", false),
                    selectedFile = MiniJson.stringField(cfg, "selectedFile"),
                    syncSubPanels = MiniJson.boolField(cfg, "syncSubPanels", false),
                    randomOnLobby = MiniJson.boolField(cfg, "randomOnLobby", false),
                    fillMode = MiniJson.stringField(cfg, "fillMode").ifEmpty { "cover" },
                    brightness = ((cfg["brightness"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.30f, 1.0f),
                    speed = ((cfg["speed"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.50f, 2.0f),
                    muted = MiniJson.boolField(cfg, "muted", true),
                    volume = ((cfg["volume"] as? Number)?.toFloat() ?: 0.70f).coerceIn(0.0f, 1.0f),
                    muteVanillaBgm = MiniJson.boolField(cfg, "muteVanillaBgm", false),
                )
            }
            val parsedFiles = mutableListOf<LobbyBgMediaEntry>()
            val rawFiles = root["files"] as? List<*>
            rawFiles?.forEach { item ->
                @Suppress("UNCHECKED_CAST")
                val m = item as? Map<String, Any?> ?: return@forEach
                val name = MiniJson.stringField(m, "name")
                if (name.isNotEmpty()) {
                    parsedFiles.add(
                        LobbyBgMediaEntry(
                            name = name,
                            kind = MiniJson.stringField(m, "kind").ifEmpty { "image" },
                            sizeBytes = MiniJson.longField(m, "sizeBytes", 0L),
                            modifiedAt = MiniJson.longField(m, "modifiedAt", 0L),
                        )
                    )
                }
            }
            lobbyBgFiles.clear()
            lobbyBgFiles.addAll(parsedFiles)
            loadCachedLobbyBgPreviewsAsync(parsedFiles.map { it.name })
            null
        } catch (e: Exception) {
            e.message ?: "解析大厅背景配置失败"
        }
    }

    private fun applyCustomizeTuningJson(json: String): String? {
        return try {
            val root = MiniJson.parseObject(json)
            val err = MiniJson.stringField(root, "error")
            if (err.isNotEmpty()) return err

            fontsDir = MiniJson.stringField(root, "fontsDir")
            val t = MiniJson.objectField(root, "tuning")
            if (t != null) {
                val hd = MiniJson.objectField(t, "homeUiDebug")
                val homeDebug = HomeUiDebugState(
                    hideVanillaBgAnim = MiniJson.boolField(hd, "hideVanillaBgAnim", false),
                    compactLobbyBadges = MiniJson.boolField(hd, "compactLobbyBadges", false),
                    showDebugOutline = MiniJson.boolField(hd, "showDebugOutline", false),
                    customHudOpacity = MiniJson.longField(hd, "customHudOpacity", 100L).toInt().coerceIn(40, 100),
                    hideLobbyAds = MiniJson.boolField(hd, "hideLobbyAds", false),
                )
                customizeTuning = CustomizeTuningState(
                    activeCardProfile = MiniJson.stringField(t, "activeCardProfile").ifEmpty { null },
                    cardProfiles = MiniJson.listField(t, "cardProfiles").mapNotNull { it?.toString()?.takeIf(String::isNotBlank) },
                    activeAudioProfile = MiniJson.stringField(t, "activeAudioProfile").ifEmpty { null },
                    audioProfiles = MiniJson.listField(t, "audioProfiles").mapNotNull { it?.toString()?.takeIf(String::isNotBlank) },
                    activeCharacterProfile = MiniJson.stringField(t, "activeCharacterProfile").ifEmpty { null },
                    characterProfiles = MiniJson.listField(t, "characterProfiles").mapNotNull { it?.toString()?.takeIf(String::isNotBlank) },
                    selectedFontFamily = MiniJson.stringField(t, "selectedFontFamily").ifEmpty { null },
                    selectedFontFile = MiniJson.stringField(t, "selectedFontFile").ifEmpty { null },
                    fontCjkOnly = MiniJson.boolField(t, "fontCjkOnly", false),
                    fontReplaceHeadings = MiniJson.boolField(t, "fontReplaceHeadings", true),
                    homeUiDebug = homeDebug,
                )
            }
            val parsedFonts = mutableListOf<CustomFontFileEntry>()
            val rawFonts = root["fontFiles"] as? List<*>
            rawFonts?.forEach { item ->
                @Suppress("UNCHECKED_CAST")
                val m = item as? Map<String, Any?> ?: return@forEach
                val name = MiniJson.stringField(m, "name")
                if (name.isNotEmpty()) {
                    parsedFonts.add(CustomFontFileEntry(name, MiniJson.longField(m, "sizeBytes", 0L)))
                }
            }
            customFontFiles.clear()
            customFontFiles.addAll(parsedFonts)
            null
        } catch (e: Exception) {
            e.message ?: "解析游戏自定义调试配置失败"
        }
    }

    private fun lobbyBgConfigToJson(c: LobbyBgConfigState): String {
        return JSONObject().apply {
            put("enabled", c.enabled)
            put("selectedFile", c.selectedFile)
            put("syncSubPanels", c.syncSubPanels)
            put("randomOnLobby", c.randomOnLobby)
            put("fillMode", c.fillMode)
            put("brightness", c.brightness.toDouble())
            put("speed", c.speed.toDouble())
            put("muted", c.muted)
            put("volume", c.volume.toDouble())
            put("muteVanillaBgm", c.muteVanillaBgm)
        }.toString()
    }

    private fun customizeTuningToJson(t: CustomizeTuningState): String {
        val debugObj = JSONObject().apply {
            put("hideVanillaBgAnim", t.homeUiDebug.hideVanillaBgAnim)
            put("compactLobbyBadges", t.homeUiDebug.compactLobbyBadges)
            put("showDebugOutline", t.homeUiDebug.showDebugOutline)
            put("customHudOpacity", t.homeUiDebug.customHudOpacity)
            put("hideLobbyAds", t.homeUiDebug.hideLobbyAds)
        }
        return JSONObject().apply {
            put("activeCardProfile", t.activeCardProfile ?: JSONObject.NULL)
            put("cardProfiles", org.json.JSONArray(t.cardProfiles))
            put("activeAudioProfile", t.activeAudioProfile ?: JSONObject.NULL)
            put("audioProfiles", org.json.JSONArray(t.audioProfiles))
            put("activeCharacterProfile", t.activeCharacterProfile ?: JSONObject.NULL)
            put("characterProfiles", org.json.JSONArray(t.characterProfiles))
            put("selectedFontFamily", t.selectedFontFamily ?: JSONObject.NULL)
            put("selectedFontFile", t.selectedFontFile ?: JSONObject.NULL)
            put("fontCjkOnly", t.fontCjkOnly)
            put("fontReplaceHeadings", t.fontReplaceHeadings)
            put("homeUiDebug", debugObj)
        }.toString()
    }

    private fun copyUriToFile(uri: Uri, dest: File, maxBytes: Long) {
        appContext.contentResolver.openInputStream(uri).use { input ->
            if (input == null) throw IOException("无法打开所选文件")
            FileOutputStream(dest).use { output ->
                val buf = ByteArray(65536)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    total += n
                    if (total > maxBytes) {
                        throw IOException("文件大小超出 ${maxBytes / (1024L * 1024L)} MB 上限")
                    }
                    output.write(buf, 0, n)
                }
                output.flush()
            }
        }
    }

    private fun sanitizeLocalImportFileName(raw: String, fallback: String): String {
        val cleaned = raw.replace('/', '_').replace('\\', '_').replace(':', '_').replace("..", "_").trim()
        return if (cleaned.isEmpty()) fallback else cleaned.take(160)
    }

    private fun lobbyBgPreviewFile(fileName: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(fileName.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        val dir = File(appContext.filesDir, "lobbybg_previews").apply { mkdirs() }
        return File(dir, "$hex.jpg")
    }

    private fun deleteCachedLobbyBgPreview(fileName: String) {
        try {
            lobbyBgPreviewFile(fileName).delete()
            lobbyBgPreviews.remove(fileName)
        } catch (_: Exception) { }
    }

    private fun generateAndSaveMediaPreview(
        mediaFile: File,
        sourceNameForDetect: String,
        previewKeyName: String = sourceNameForDetect,
    ): ImageBitmap? {
        return try {
            val lower = sourceNameForDetect.lowercase(Locale.ROOT)
            val rawBmp: Bitmap? = if (lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".webm") || lower.endsWith(".mkv") || lower.endsWith(".avi") || lower.endsWith(".m4v")) {
                val mmr = android.media.MediaMetadataRetriever()
                try {
                    mmr.setDataSource(mediaFile.absolutePath)
                    mmr.getFrameAtTime(1_000_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: mmr.getFrameAtTime(0L)
                } finally {
                    try { mmr.release() } catch (_: Exception) { }
                }
            } else if (lower.endsWith(".usm")) {
                null
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(mediaFile.absolutePath, bounds)
                val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (largest / sample > 960) sample *= 2
                BitmapFactory.decodeFile(
                    mediaFile.absolutePath,
                    BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                )
            }
            if (rawBmp == null) return null
            val scale = if (rawBmp.width > 960) 960f / rawBmp.width.toFloat() else 1f
            val finalBmp = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(rawBmp, (rawBmp.width * scale).toInt().coerceAtLeast(1), (rawBmp.height * scale).toInt().coerceAtLeast(1), true)
            } else {
                rawBmp
            }
            val dest = lobbyBgPreviewFile(previewKeyName)
            FileOutputStream(dest).use { out ->
                finalBmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.flush()
            }
            finalBmp.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    private fun loadCachedLobbyBgPreviewsAsync(names: List<String>) {
        if (names.isEmpty()) return
        thumbWorker.execute {
            for (name in names) {
                if (lobbyBgPreviews.containsKey(name)) continue
                val file = lobbyBgPreviewFile(name)
                if (!file.isFile) continue
                val bmp = decodeBoundedBitmap(file, 960) ?: continue
                activity.runOnUiThread {
                    if (!disposed) lobbyBgPreviews[name] = bmp
                }
            }
        }
    }

    private fun loadSavedWallpaperAsync() {
        if (!prefs.getBoolean("wallpaperEnabled", false)) return
        val file = File(appContext.filesDir, "wallpaper/custom_wallpaper.bin")
        if (!file.isFile) return
        worker.execute {
            val img = decodeBoundedBitmap(file, 1920) ?: return@execute
            activity.runOnUiThread {
                if (!disposed) wallpaperBitmap = img
            }
        }
    }

    private fun decodeBoundedBitmap(file: File, maxSidePx: Int): ImageBitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sample = 1
            while (largest / sample > maxSidePx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    // ---- Account & Token Auth ----

    fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (Intent.ACTION_VIEW != intent.action || intent.data == null) return
        val uri = intent.data!!
        if (HelpText.isFeedbackLink(uri.toString())) {
            help.openFeedbackFromGame()
            return
        }
        if ("xingshu".equals(uri.scheme, ignoreCase = true)) {
            val modRef = AndroidWorkshopClient.parseModDeepLinkRef(uri.toString())
            if (modRef != null) {
                openWorkshopModByDeepLink(modRef)
            } else {
                clearSubPages()
                activeTab = NavTab.MODS
                modsSubTab = "workshop"
                refreshWorkshopIfStale(5_000L)
            }
            return
        }
        if ("xingshu-installer" == uri.scheme && "sync-game" == uri.host) {
            val pkgParam = uri.getQueryParameter("pkg")
            if (pkgParam != null && GamePackageCatalog.isValidPackageName(pkgParam)) {
                selectChannel(pkgParam)
            }
            val uidParam = uri.getQueryParameter("uid")
            if (!uidParam.isNullOrBlank()) {
                toast("已从游戏内跳转（UID $uidParam），可完成账号云端同步。")
            }
            activeTab = NavTab.TOOLS
            openSubPage(SubPage.GameAccounts)
            return
        }
        try {
            val handoff = AssistantLoginLink.parse(uri.toString(), intent.getStringExtra("handoff"))
            pendingQqHandoff = handoff
            pendingQqRequester = "正在读取 QQ 请求信息…"
            activeTab = NavTab.TOOLS
            openSubPage(SubPage.GameAccounts)
            authWorker.execute {
                val requester = try {
                    MobileAuthHub.qqHandoffRequester(handoff)
                } catch (_: Exception) {
                    "QQ 快速登录请求"
                }
                activity.runOnUiThread {
                    if (!disposed) pendingQqRequester = requester
                }
            }
            if (boundSession == null && isPrivilegeReady() && detectedTokens.isEmpty()) {
                scanChannelTokens()
            }
        } catch (_: Exception) {
        }
    }

    fun startWebLogin() {
        if (authBusy) return
        authBusy = true
        webPollCancelled = false
        authStatusText = "正在向星枢服务器申请官网登录页…"
        val devId = MobileAuthHub.getOrCreateDeviceId(prefs)
        authWorker.execute {
            try {
                val start = MobileAuthHub.startWebDeviceLogin(devId)
                MobileAuthHub.savePendingWebLogin(prefs, start, System.currentTimeMillis() + 5 * 60_000L)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    webLoginUrl = start.loginUrl
                    authStatusText = "已打开官方授权页面，请在浏览器中完成登录并回到本应用。"
                    openExternalBrowser(start.loginUrl)
                }
                launchWebLoginPollThread(start.requestId, start.verifier)
            } catch (e: Exception) {
                activity.runOnUiThread {
                    authBusy = false
                    authStatusText = "发起登录失败：${e.message}"
                }
            }
        }
    }

    private fun resumePendingWebAuthIfNeeded(forceImmediateForegroundPoll: Boolean = false) {
        val pending = MobileAuthHub.loadPendingWebLogin(prefs, System.currentTimeMillis()) ?: return
        if (authBusy && !forceImmediateForegroundPoll) return
        authBusy = true
        webPollCancelled = false
        if (authStatusText.isBlank() || !authStatusText.contains("授权")) {
            authStatusText = "正在同步浏览器授权结果…"
        }
        // Always spin up a fresh foreground poll generation onResume so any stalled background socket
        // is immediately bypassed and returning from the browser completes in < 0.4s.
        launchWebLoginPollThread(pending.requestId, pending.verifier)
    }

    private fun launchWebLoginPollThread(requestId: String, verifier: String) {
        val gen = webPollGeneration.incrementAndGet()
        synchronized(webPollWakeLock) {
            webPollWakeLock.notifyAll()
        }
        Thread({
            pollWebLoginLoop(requestId, verifier, gen)
        }, "xingshu-web-auth-poll-$gen").apply {
            isDaemon = true
            start()
        }
    }

    private fun pollWebLoginLoop(requestId: String, verifier: String, gen: Int) {
        try {
            val deadline = SystemClock.elapsedRealtime() + 240_000L
            while (SystemClock.elapsedRealtime() < deadline && !disposed && !webPollCancelled && webPollGeneration.get() == gen) {
                if (!appInForeground) {
                    // Wait quietly while user is in external browser; onResume() wakes immediately.
                    synchronized(webPollWakeLock) {
                        if (!appInForeground && !disposed && !webPollCancelled && webPollGeneration.get() == gen) {
                            try { webPollWakeLock.wait(2500L) } catch (_: InterruptedException) { }
                        }
                    }
                    if (!appInForeground || disposed || webPollCancelled || webPollGeneration.get() != gen) {
                        continue
                    }
                }
                val poll = try {
                    MobileAuthHub.pollDeviceLogin(requestId, verifier)
                } catch (_: IOException) {
                    synchronized(webPollWakeLock) {
                        if (!disposed && !webPollCancelled && webPollGeneration.get() == gen) {
                            try { webPollWakeLock.wait(900L) } catch (_: InterruptedException) { }
                        }
                    }
                    continue
                }
                if (webPollGeneration.get() != gen || disposed || webPollCancelled) return
                if ("succeeded" == poll.status && poll.account != null) {
                    MobileAuthHub.clearPendingWebLogin(prefs)
                    MobileAuthHub.saveSession(prefs, poll.account)
                    activity.runOnUiThread {
                        if (disposed) return@runOnUiThread
                        authBusy = false
                        webLoginUrl = ""
                        boundSession = poll.account
                        authStatusText = "已登录星枢账号：${poll.account.nick}（UID ${poll.account.uid}）"
                        toast("已同步登录：${poll.account.nick} (UID ${poll.account.uid})")
                        // Fetch cloud profile & career stats asynchronously without delaying login UI!
                        refreshCloudAccountAsync()
                    }
                    return
                }
                if ("failed" == poll.status || "expired" == poll.status || "superseded" == poll.status) {
                    MobileAuthHub.clearPendingWebLogin(prefs)
                    throw IOException(poll.error.ifEmpty { "登录未完成或已过期" })
                }
                synchronized(webPollWakeLock) {
                    if (!disposed && !webPollCancelled && webPollGeneration.get() == gen) {
                        try { webPollWakeLock.wait(650L) } catch (_: InterruptedException) { }
                    }
                }
            }
            if (webPollGeneration.get() == gen) {
                activity.runOnUiThread {
                    if (disposed || webPollGeneration.get() != gen) return@runOnUiThread
                    authBusy = false
                    if (webPollCancelled) authStatusText = "已取消网页登录。"
                }
            }
        } catch (e: Exception) {
            if (webPollGeneration.get() == gen) {
                activity.runOnUiThread {
                    if (disposed || webPollGeneration.get() != gen) return@runOnUiThread
                    authBusy = false
                    authStatusText = "网页登录未完成：${e.message}"
                }
            }
        }
    }

    fun cancelWebLogin() {
        webPollCancelled = true
        webPollGeneration.incrementAndGet()
        synchronized(webPollWakeLock) {
            webPollWakeLock.notifyAll()
        }
        authBusy = false
        webLoginUrl = ""
        MobileAuthHub.clearPendingWebLogin(prefs)
        authStatusText = "已取消网页登录。"
    }

    fun refreshCloudAccountAsync() {
        val current = boundSession ?: return
        authWorker.execute {
            try {
                val snap = MobileAuthHub.fetchAccountSnapshot(current.token)
                activity.runOnUiThread {
                    if (!disposed) {
                        cloudSummary = snap.summary
                        careerStats = CareerStatsSummary(
                            nick = snap.nick.ifBlank { current.nick },
                            level = snap.level,
                            totalMatches = snap.totalMatches,
                            wins = snap.wins,
                            observedAt = snap.observedAtLocal,
                        )
                    }
                }
            } catch (e: Exception) {
                if ("UNAUTHORIZED" == e.message) {
                    MobileAuthHub.clearSession(prefs)
                    activity.runOnUiThread {
                        if (!disposed) {
                            boundSession = null
                            cloudSummary = ""
                            careerStats = CareerStatsSummary()
                            authStatusText = "星枢登录状态已过期，请重新登录。"
                        }
                    }
                }
            }
        }
    }

    private fun mergeDetectedTokens(incoming: List<BnSdkTokenExtractor.ChannelToken>, preferIncoming: Boolean) {
        val merged = linkedMapOf<String, BnSdkTokenExtractor.ChannelToken>()
        if (preferIncoming) {
            for (t in incoming) merged["${t.platform}:${t.appId}"] = t
            for (t in detectedTokens) merged.putIfAbsent("${t.platform}:${t.appId}", t)
        } else {
            for (t in detectedTokens) merged["${t.platform}:${t.appId}"] = t
            for (t in incoming) merged["${t.platform}:${t.appId}"] = t
        }
        detectedTokens.clear()
        detectedTokens.addAll(merged.values)
        val firstSupported = detectedTokens.indexOfFirst { it.nativeSupported }
        if (detectedTokens.isEmpty()) {
            selectedTokenIndex = 0
        } else if (selectedTokenIndex !in detectedTokens.indices || (preferIncoming && firstSupported >= 0)) {
            selectedTokenIndex = if (firstSupported >= 0) firstSupported else 0
        }
    }

    private fun syncPacketCaptureStateFromStore() {
        val prevCount = detectedTokens.size
        packetCaptureRunning = ChannelCaptureStore.isRunning()
        packetCaptureStatusText = ChannelCaptureStore.statusText()
        packetCaptureInspectedCount = ChannelCaptureStore.inspectedRequests()
        val captured = ChannelCaptureStore.snapshotTokens()
        if (captured.isNotEmpty()) {
            val hadNew = captured.any { c -> detectedTokens.none { it.sdkToken == c.sdkToken } }
            mergeDetectedTokens(captured, preferIncoming = true)
            if (hadNew && detectedTokens.size >= prevCount) {
                val top = captured.first()
                authStatusText = "通用抓包已捕获「${top.label}」票据，可直接登录星枢或绑定 QQ。"
                toast("已通过通用抓包捕获「${top.label}」票据！")
            }
        }
    }

    fun togglePacketCapture() {
        if (packetCaptureRunning) {
            stopPacketCapture()
            return
        }
        try {
            val consent = VpnService.prepare(activity)
            if (consent != null) {
                packetCaptureStatusText = "请在系统弹窗中点击「确定」，以开启本机免 Root 通用抓包通道。"
                val launcher = onRequestVpnConsent
                if (launcher != null) {
                    launcher.invoke(consent)
                } else {
                    toast("无法拉起系统 VPN 授权弹窗，请重启应用后重试。")
                }
            } else {
                startPacketCaptureService()
            }
        } catch (e: Exception) {
            packetCaptureStatusText = "开启通用抓包失败：${e.message}"
            toast("开启通用抓包失败：${e.message}")
        }
    }

    fun onVpnCapturePermissionResult(granted: Boolean) {
        if (granted) {
            startPacketCaptureService()
        } else {
            packetCaptureRunning = false
            packetCaptureStatusText = "您取消了系统 VPN 授权，未能开启通用抓包。"
            toast("未授权本地 VPN，通用抓包未启动。")
        }
    }

    private fun startPacketCaptureService() {
        val intent = Intent(activity, ChannelPacketCaptureVpnService::class.java).apply {
            action = ChannelPacketCaptureVpnService.ACTION_START
            putExtra(ChannelPacketCaptureVpnService.EXTRA_PREFERRED_PACKAGE, selectedPackageName)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activity.startForegroundService(intent)
            } else {
                activity.startService(intent)
            }
            packetCaptureRunning = true
            packetCaptureStatusText = "正在开启通用抓包通道…"
        } catch (e: Exception) {
            packetCaptureRunning = false
            packetCaptureStatusText = "启动通用抓包服务失败：${e.message}"
            toast("启动通用抓包服务失败：${e.message}")
        }
    }

    fun stopPacketCapture() {
        val intent = Intent(activity, ChannelPacketCaptureVpnService::class.java).apply {
            action = ChannelPacketCaptureVpnService.ACTION_STOP
        }
        try {
            activity.startService(intent)
        } catch (_: Exception) {
            try {
                activity.stopService(Intent(activity, ChannelPacketCaptureVpnService::class.java))
            } catch (_: Exception) { }
        }
        packetCaptureRunning = false
        if (packetCaptureStatusText.contains("运行中") || packetCaptureStatusText.contains("正在开启")) {
            packetCaptureStatusText = "通用抓包已停止。"
        }
    }

    fun openInstalledGameWithoutPrivilege() {
        val pm = activity.packageManager
        val candidates = linkedSetOf<String>()
        if (GamePackageCatalog.isValidPackageName(selectedPackageName)) {
            candidates.add(selectedPackageName)
        }
        candidates.addAll(GamePackageCatalog.KNOWN_GAME_PACKAGES)
        for (pkg in candidates) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: continue
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                activity.startActivity(launchIntent)
                val meta = GamePackageCatalog.classifyPackage(pkg)
                toast("已拉起 ${meta.label}，登录进入大厅后返回星枢即可。")
                return
            } catch (_: Exception) { }
        }
        toast("未在本机检测到已安装的《吉星派对》渠道客户端。")
    }

    fun scanChannelTokens() {
        if (authBusy) return
        val vpnTokens = ChannelCaptureStore.snapshotTokens()
        if (!isPrivilegeReady()) {
            if (vpnTokens.isNotEmpty()) {
                mergeDetectedTokens(vpnTokens, preferIncoming = true)
                authStatusText = "已载入通用抓包捕获的 ${vpnTokens.size} 条渠道票据，可选中后登录星枢或绑定 QQ。"
                return
            }
            showConnectSheet = true
            toast("日志扫描需连接无线调试/Shizuku；或直接点击「通用抓包取票（免Root/全机型）」。")
            return
        }
        authBusy = true
        authStatusText = "正在自动校验日志标签并扫描渠道登录票据…"
        authWorker.execute {
            try {
                val raw = withPrivilegeBlocking(
                    { it.readChannelLogcat() },
                    { it.readChannelLogcat() },
                    { it.readChannelLogcat() },
                )
                var logTagAutoEnabled = false
                var logTagGateActive = false
                var globalLogTag = ""
                try {
                    val trimmed = raw.trim()
                    if (trimmed.startsWith("{")) {
                        val root = MiniJson.parseObject(trimmed)
                        logTagAutoEnabled = MiniJson.boolField(root, "logTagAutoEnabled", false)
                        logTagGateActive = MiniJson.boolField(root, "logTagGateActive", false)
                        globalLogTag = MiniJson.stringField(root, "globalLogTag")
                    }
                } catch (_: Exception) { }
                val scannedTokens = BnSdkTokenExtractor.parseTokensOutput(
                    raw,
                    BnSdkTokenExtractor.appIdForPackage(selectedPackageName),
                )
                val combined = ArrayList<BnSdkTokenExtractor.ChannelToken>(scannedTokens.size + vpnTokens.size)
                combined.addAll(scannedTokens)
                for (vt in vpnTokens) {
                    if (combined.none { it.sdkToken == vt.sdkToken }) {
                        combined.add(vt)
                    }
                }
                activity.runOnUiThread {
                    authBusy = false
                    detectedTokens.clear()
                    detectedTokens.addAll(combined)
                    val firstSupported = combined.indexOfFirst { it.nativeSupported }
                    selectedTokenIndex = if (firstSupported >= 0) firstSupported else 0
                    authStatusText = when {
                        combined.isEmpty() && logTagAutoEnabled ->
                            "检测到本机默认屏蔽调试日志（log.tag=${globalLogTag.ifEmpty { "E" }}），星枢已自动放行冰鸟 SDK 日志标签；请重启游戏登录进大厅后再点「扫描渠道票据」（或直接用「通用抓包取票」）。"
                        combined.isEmpty() && logTagGateActive ->
                            "未发现票据（本机系统默认 log.tag=${globalLogTag.ifEmpty { "E" }}，星枢已放行冰鸟日志标签）；请通过星枢启动或重启游戏登录进大厅后再扫描，或使用「通用抓包取票」。"
                        combined.isEmpty() ->
                            "暂未发现有效的 BN_DEBUG 登录票据；请先启动渠道游戏登录进大厅一次后再扫描，或点击下方「通用抓包取票（免Root/全机型）」。"
                        firstSupported < 0 ->
                            "检测到 ${combined.size} 条渠道票据（${combined.first().label}），该联运渠道暂未收录云端密钥，请进游戏内使用「趴绑定 8位码」。"
                        else ->
                            "已发现 ${combined.size} 条渠道票据，可选中后登录星枢或绑定 QQ。"
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    authBusy = false
                    authStatusText = "扫描票据失败：${e.message}"
                }
            }
        }
    }

    fun startChannelHubAuth() {
        val tok = detectedTokens.getOrNull(selectedTokenIndex) ?: return
        if (authBusy) return
        authBusy = true
        webPollCancelled = false
        authStatusText = "正在通过「${tok.label}」票据登录星枢…"
        val devId = MobileAuthHub.getOrCreateDeviceId(prefs)
        authWorker.execute {
            try {
                val start = MobileAuthHub.startChannelHubLogin(devId, tok)
                launchWebLoginPollThread(start.requestId, start.verifier)
            } catch (e: Exception) {
                activity.runOnUiThread {
                    authBusy = false
                    authStatusText = "渠道授权失败：${e.message}"
                }
            }
        }
    }

    fun bindQqWithCurrentSession() {
        val acct = boundSession ?: return
        val handoff = pendingQqHandoff
        if (authBusy || handoff.isBlank()) return
        authBusy = true
        authWorker.execute {
            try {
                val updated = MobileAuthHub.bindCurrentSessionToQq(handoff, acct)
                MobileAuthHub.saveSession(prefs, updated)
                activity.runOnUiThread {
                    authBusy = false
                    boundSession = updated
                    pendingQqHandoff = ""
                    pendingQqRequester = ""
                    authStatusText = "已将账号 ${updated.nick}（UID ${updated.uid}）绑定至 QQ。"
                    toast("QQ 绑定成功！")
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    authBusy = false
                    toast("绑定未完成：${e.message}")
                }
            }
        }
    }

    fun bindQqHandoffWithSelectedToken() {
        val handoff = pendingQqHandoff
        val tok = detectedTokens.getOrNull(selectedTokenIndex) ?: detectedTokens.firstOrNull { it.nativeSupported } ?: return
        if (authBusy || handoff.isBlank()) return
        if (!tok.nativeSupported) {
            toast("该渠道（${tok.label}）暂不支持票据直绑，请进游戏使用「趴绑定 8位码」。")
            return
        }
        authBusy = true
        authStatusText = "正在通过「${tok.label}」票据完成 QQ 绑定…"
        val devId = MobileAuthHub.getOrCreateDeviceId(prefs)
        authWorker.execute {
            try {
                val acct = MobileAuthHub.completeQqHandoff(handoff, tok, devId)
                if (acct.token.isNotEmpty()) {
                    MobileAuthHub.saveSession(prefs, acct)
                }
                val sum = if (acct.token.isNotEmpty()) {
                    try { MobileAuthHub.fetchAccountSummary(acct.token) } catch (_: Exception) { "" }
                } else ""
                activity.runOnUiThread {
                    authBusy = false
                    if (acct.token.isNotEmpty()) {
                        boundSession = acct
                        if (sum.isNotEmpty()) cloudSummary = sum
                    }
                    pendingQqHandoff = ""
                    pendingQqRequester = ""
                    authStatusText = "已通过「${tok.label}」将 ${acct.nick}（UID ${acct.uid}）绑定至 QQ。"
                    toast("已通过「${tok.label}」完成 QQ 绑定与星枢登录！")
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    authBusy = false
                    authStatusText = "渠道 QQ 绑定失败：${e.message}"
                    toast("绑定未完成：${e.message}")
                }
            }
        }
    }

    fun dismissQqHandoff() {
        pendingQqHandoff = ""
        pendingQqRequester = ""
    }

    fun bindQqLinkWithSelectedToken() {
        val tok = detectedTokens.getOrNull(selectedTokenIndex) ?: return
        val link = qqLinkInput.trim()
        if (authBusy || link.isBlank()) return
        try {
            BnSdkTokenExtractor.parseLoginLink(link)
        } catch (e: Exception) {
            authStatusText = e.message ?: "QQ 登录链接格式无效"
            return
        }
        authBusy = true
        authStatusText = "正在验证 ${tok.label} 票据并绑定 QQ…"
        authWorker.execute {
            try {
                val res = MobileAuthHub.completeQqLinkWithChannelToken(link, tok)
                activity.runOnUiThread {
                    authBusy = false
                    authStatusText = "QQ 绑定成功：${res.nick}（UID ${res.uid}）"
                    toast("QQ Bot 绑定成功！")
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    authBusy = false
                    authStatusText = "QQ 绑定失败：${e.message}"
                }
            }
        }
    }

    fun logoutAccount() {
        MobileAuthHub.clearSession(prefs)
        boundSession = null
        cloudSummary = ""
        authStatusText = "已退出星枢账号。"
    }

    // ---- Self-Update & Cache / Diagnostics ----

    fun setPreviewUpdatesEnabled(enabled: Boolean) {
        previewUpdates = enabled
        prefs.edit().putBoolean("previewUpdates", enabled).apply()
    }

    fun checkAssistantUpdate(silent: Boolean) {
        if (!updateTaskActive.compareAndSet(false, true)) return
        if (!silent) {
            updateStatusText = "正在检查官方最新发行版与核心框架…"
            refreshCoreSpecIfStaleAsync()
        }
        updateWorker.execute {
            try {
                val found = ReleaseUpdates.check(
                    previewUpdates,
                    { appContext.assets.open("update-public-cert.txt") },
                    { stage -> if (!silent) activity.runOnUiThread { updateStatusText = stage } },
                )
                activity.runOnUiThread {
                    updateTaskActive.set(false)
                    if (disposed) return@runOnUiThread
                    if (found != null && found.code() > BuildConfig.VERSION_CODE) {
                        availableUpdate = found
                        updateStatusText = "发现新版 v${found.version()}（当前 ${BuildConfig.VERSION_NAME}）"
                        showUpdateModal = true
                    } else if (!silent) {
                        updateStatusText = "当前已是最新版本 v${BuildConfig.VERSION_NAME}"
                        toast("当前已是最新版本")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    updateTaskActive.set(false)
                    if (!silent && !disposed) {
                        updateStatusText = ReleaseUpdates.failureMessage(e)
                    }
                }
            }
        }
    }

    fun downloadAvailableUpdate() {
        val upd = availableUpdate ?: return
        if (!updateTaskActive.compareAndSet(false, true)) return
        updateDownloading = true
        updateVerifying = false
        updateProgressPct = 0
        updateWorker.execute {
            try {
                val apk = ReleaseUpdates.download(
                    upd,
                    appContext.cacheDir,
                    object : ReleaseUpdates.DownloadListener {
                        override fun progress(read: Long, total: Long) {
                            val pct = if (total > 0L) ((read * 100L) / total).toInt().coerceIn(0, 100) else 0
                            activity.runOnUiThread {
                                updateProgressPct = pct
                                updateStatusText = "正在下载新版 APK… $pct%"
                            }
                        }

                        override fun verifying() {
                            activity.runOnUiThread {
                                updateVerifying = true
                                updateStatusText = "正在校验 APK SHA-256 与签名…"
                            }
                        }
                    },
                )
                verifyDownloadedApk(apk, upd)
                activity.runOnUiThread {
                    updateTaskActive.set(false)
                    updateDownloading = false
                    updateVerifying = false
                    updateProgressPct = 100
                    showUpdateModal = false
                    requestInstallPendingUpdateApk()
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    updateTaskActive.set(false)
                    updateDownloading = false
                    updateVerifying = false
                    updateStatusText = "更新失败：${ReleaseUpdates.failureMessage(e)}"
                }
            }
        }
    }

    private fun verifyDownloadedApk(apk: File, update: ReleaseUpdates.Update) {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(apk).use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n == -1) break
                digest.update(buf, 0, n)
            }
        }
        val expected = update.manifest.getJSONObject("android").getString("sha256")
        if (ReleaseUpdates.hex(digest.digest()) != expected) {
            throw IOException("APK 文件哈希已变化")
        }
    }

    fun openUpdateInBrowser() {
        val upd = availableUpdate ?: return
        val url = runCatching {
            val tag = upd.manifest.getString("tag")
            val asset = upd.manifest.getJSONObject("android").getString("asset")
            ReleaseUpdates.cdnAssetUrl(tag, asset)
        }.getOrElse { ReleaseUpdates.RELEASES }
        openExternalBrowser(url)
    }

    private fun requestInstallPendingUpdateApk() {
        val apk = File(appContext.cacheDir, "update.apk")
        val upd = availableUpdate ?: return
        if (!apk.isFile) return
        try {
            verifyDownloadedApk(apk, upd)
            if (Build.VERSION.SDK_INT >= 26 && !appContext.packageManager.canRequestPackageInstalls()) {
                prefs.edit().putBoolean("waitingInstallPermission", true).apply()
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${appContext.packageName}"),
                    )
                )
                toast("请先在系统设置中授予安装应用权限。")
                return
            }
            installUpdateApkViaPackageInstaller(apk)
        } catch (e: Exception) {
            toast("未能拉起系统安装界面：${e.message}")
        }
    }

    private fun installUpdateApkViaPackageInstaller(apk: File) {
        UpdateInstallReceiver.bindHost(
            activity,
            object : UpdateInstallReceiver.Listener {
                override fun onInstallSucceeded() {
                    toast("星枢启动器已更新完成。")
                }

                override fun onInstallCancelled() {
                    LauncherLogStore.record("[update] User cancelled system PackageInstaller session")
                }

                override fun onInstallFailed(status: Int, message: String) {
                    LauncherLogStore.record("[update] PackageInstaller session failed status=$status msg=$message; falling back to ACTION_VIEW")
                    if (!launchUpdateApkViaIntent(showFailureToast = false)) {
                        val hint = if (message.isNotBlank()) "（$message）" else ""
                        toast("系统安装未能完成$hint，可在更新弹窗点「浏览器下载」手动覆盖安装。")
                    }
                }
            },
        )
        updateWorker.execute {
            var session: PackageInstaller.Session? = null
            var sessionId = -1
            try {
                val installer = appContext.packageManager.packageInstaller
                runCatching {
                    for (info in installer.mySessions) {
                        if (info.installerPackageName == appContext.packageName) {
                            runCatching { installer.abandonSession(info.sessionId) }
                        }
                    }
                }
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setSize(apk.length())
                    setAppPackageName(BuildConfig.APPLICATION_ID)
                    if (Build.VERSION.SDK_INT >= 26) {
                        setInstallReason(PackageManager.INSTALL_REASON_USER)
                    }
                }
                sessionId = installer.createSession(params)
                session = installer.openSession(sessionId)
                FileInputStream(apk).use { input ->
                    session.openWrite("base.apk", 0L, apk.length()).use { out ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            out.write(buf, 0, n)
                        }
                        session.fsync(out)
                    }
                }
                val callbackIntent = Intent(appContext, UpdateInstallReceiver::class.java).apply {
                    action = "${BuildConfig.APPLICATION_ID}.UPDATE_INSTALL_RESULT"
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(appContext, sessionId, callbackIntent, flags)
                session.commit(pending.intentSender)
                session.close()
                session = null
            } catch (e: Exception) {
                runCatching { session?.abandon() }
                runCatching { session?.close() }
                if (sessionId >= 0) {
                    runCatching { appContext.packageManager.packageInstaller.abandonSession(sessionId) }
                }
                LauncherLogStore.record("[update] PackageInstaller staging failed: ${e.message}; falling back to ACTION_VIEW")
                activity.runOnUiThread {
                    if (!disposed) launchUpdateApkViaIntent(showFailureToast = true)
                }
            }
        }
    }

    private fun launchUpdateApkViaIntent(showFailureToast: Boolean): Boolean {
        val uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.update/XingShu-Installer.apk")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("XingShu-Installer.apk", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val grantTargets = linkedSetOf(
            "com.oplus.appdetail",
            "com.coloros.appmanager",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
        )
        runCatching {
            val resolved = appContext.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName
                if (!pkg.isNullOrBlank()) grantTargets.add(pkg)
            }
        }
        for (pkg in grantTargets) {
            runCatching {
                appContext.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return try {
            activity.startActivity(intent)
            true
        } catch (e: Exception) {
            if (showFailureToast) {
                toast("未能拉起系统安装界面：${e.message}，请点「浏览器下载」手动安装。")
            }
            false
        }
    }

    fun refreshCacheBytes() {
        cacheBytes = PayloadDownloadManager.getCacheTotalBytes(PayloadDownloadManager.cacheDir(appContext))
    }

    fun clearDownloadCache() {
        val protectedHashes = DownloadedModLibraryStore.protectedSha256s(downloadedModLibrary.toList())
        val keptCount = downloadedModLibrary.size
        worker.execute {
            val freed = PayloadDownloadManager.clearCachePreserving(
                PayloadDownloadManager.cacheDir(appContext),
                protectedHashes,
            )
            activity.runOnUiThread {
                refreshCacheBytes()
                val keptNote = if (keptCount > 0) "（已保留 $keptCount 个已下载模组的本地复用缓存）" else ""
                toast("已清理冗余缓存 ${PayloadDownloadManager.formatBytes(freed)}$keptNote。")
            }
        }
    }

    /** Facts for the summary of a diagnostic bundle; the log lines travel as files of their own. */
    fun buildDiagnosticReport(): String = buildString {
        appendLine("=== 星枢安卓启动器 · 诊断报告 ===")
        appendLine("版本：${BuildConfig.VERSION_NAME} (code=${BuildConfig.VERSION_CODE})")
        appendLine("官方插件目标组件：${coreSpec.runtimeVersion}（适配游戏 ${coreSpec.gameVersion} · 来源 ${coreSpec.source}）")
        appendLine("手机：${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("选中渠道包名：$selectedPackageName")
        appendLine("已发现渠道数：${channels.size}")
        appendLine("授权通道：${when {
            useRoot -> "Root(su=${rootBinaryDetected}, connected=$rootConnected)"
            useShizuku -> "Shizuku(${remoteBinder != null}, mode=${shizukuModeLabel.ifBlank { "none" }}, ping=${safeShizukuPing()})"
            else -> "LocalADB($adbConnected)"
        }}")
        val enabledIds = officialModules.filter { officialModuleStates[it.id] == "enabled" }.map { it.id }
        appendLine("已开启官方模组数：${enabledIds.size} / ${officialModules.size}" +
            (if (enabledIds.isNotEmpty()) "（${enabledIds.joinToString(",")}）" else "") +
            if (legacyModuleIds.isNotEmpty()) "（另有旧版残留：${legacyModuleIds.joinToString(",")}）" else "")
        if (lastResultText.isNotBlank()) {
            appendLine()
            appendLine("--- 最近检查/执行结果 ---")
            appendLine(lastResultText)
        }
        appendLine()
    }

    fun openExternalBrowser(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast("未能打开系统浏览器")
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    // ---- JSON parsers ----

    /** [spec] is the manifest the scan went by; without one it is not known to be the current one. */
    private fun applyScannedPackages(scanJson: String, spec: CoreRuntimeSpec? = null) {
        try {
            val root = MiniJson.parseObject(scanJson)
            val err = MiniJson.stringField(root, "error")
            if (err.isNotEmpty()) {
                appendLog("渠道扫描异常：$err")
                return
            }
            val rawList = root["packages"] as? List<*> ?: return
            if (spec != null) scannedSpec = spec
            val parsed = mutableListOf<ChannelEntry>()
            for (obj in rawList) {
                val map = obj as? Map<*, *> ?: continue
                @Suppress("UNCHECKED_CAST")
                val m = map as Map<String, Any?>
                val pkg = MiniJson.stringField(m, "packageName")
                if (!GamePackageCatalog.isValidPackageName(pkg)) continue
                parsed.add(
                    ChannelEntry(
                        packageName = pkg,
                        label = MiniJson.stringField(m, "label").ifEmpty { GamePackageCatalog.classifyPackage(pkg).label },
                        platform = MiniJson.stringField(m, "platform"),
                        versionName = MiniJson.stringField(m, "versionName"),
                        hasCatalog = MiniJson.boolField(m, "hasCatalog", false),
                        running = MiniJson.boolField(m, "running", false),
                        installState = MiniJson.stringField(m, "installState"),
                        resolvedRel = MiniJson.stringField(m, "resolvedRel"),
                        installedRuntimeVersion = MiniJson.stringField(m, "installedRuntimeVersion"),
                        installedSha256 = MiniJson.stringField(m, "installedSha256"),
                    )
                )
            }
            if (parsed.isNotEmpty()) {
                channels.clear()
                channels.addAll(parsed)
                if (parsed.none { it.packageName == selectedPackageName }) {
                    selectedPackageName = parsed.first().packageName
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun applyListedMods(listJson: String) {
        try {
            val root = MiniJson.parseObject(listJson)
            if (root["ok"] != true) return
            applyOfficialModulesMap(root["officialModules"])
            if (root.containsKey("nativeAntiCensor")) {
                nativeAntiCensorEnabled = root["nativeAntiCensor"] == true
            }
            activeModuleCount = MiniJson.longField(root, "activeModuleCount", 0L).toInt()
            totalModPngCount = MiniJson.longField(root, "totalPngCount", 0L).toInt()
            totalModBundleCount = MiniJson.longField(root, "totalBundleCount", 0L).toInt()

            val rawMods = root["mods"] as? List<*>
            val parsed = mutableListOf<InstalledModEntry>()
            if (rawMods != null) {
                for (obj in rawMods) {
                    val map = obj as? Map<*, *> ?: continue
                    @Suppress("UNCHECKED_CAST")
                    val m = map as Map<String, Any?>
                    val id = MiniJson.stringField(m, "id")
                    if (id.isEmpty()) continue
                    parsed.add(
                        InstalledModEntry(
                            id = id,
                            name = MiniJson.stringField(m, "name"),
                            version = MiniJson.stringField(m, "version"),
                            sha256 = MiniJson.stringField(m, "sha256"),
                            installKind = MiniJson.stringField(m, "installKind"),
                            declaredCount = MiniJson.longField(m, "declaredCount", 0L).toInt(),
                            presentCount = MiniJson.longField(m, "presentCount", 0L).toInt(),
                            modImgCount = MiniJson.longField(m, "modImgCount", 0L).toInt(),
                            bundleCount = MiniJson.longField(m, "bundleCount", 0L).toInt(),
                            pluginCount = MiniJson.longField(m, "pluginCount", 0L).toInt(),
                        )
                    )
                }
            }
            installedMods.clear()
            installedMods.addAll(parsed)

            // Auto-backfill already-cached installed external mods into the shared local library
            // so existing users upgrading immediately get ON/OFF switches & cross-channel reuse.
            val cacheDir = PayloadDownloadManager.cacheDir(appContext)
            var libraryChanged = false
            var currentLib = downloadedModLibrary.toList()
            for (inst in parsed) {
                if (inst.isXspkgModule()) continue
                val sha = inst.sha256.trim().lowercase(Locale.ROOT)
                if (!PayloadDownloadManager.isValidSha256(sha)) continue
                val cachedFile = PayloadDownloadManager.cacheFileForHash(cacheDir, sha)
                if (!cachedFile.isFile) continue
                val existing = currentLib.firstOrNull { it.id.equals(inst.id, ignoreCase = true) }
                if (existing == null || !existing.sha256.equals(sha, ignoreCase = true)) {
                    val wsMatch = workshopMods.firstOrNull { it.id.equals(inst.id, ignoreCase = true) }
                    currentLib = DownloadedModLibraryStore.upsert(
                        currentLib,
                        CachedModEntry(
                            id = inst.id,
                            name = inst.name.ifBlank { existing?.name.orEmpty().ifBlank { inst.id } },
                            version = inst.version.ifBlank { existing?.version.orEmpty() },
                            versionId = existing?.versionId.orEmpty().ifBlank { wsMatch?.versionId.orEmpty() },
                            sha256 = sha,
                            sizeBytes = cachedFile.length(),
                            installKind = inst.installKind.ifBlank { existing?.installKind.orEmpty() },
                            fileName = existing?.fileName.orEmpty().ifBlank { wsMatch?.fileName.orEmpty() },
                            downloadUrl = existing?.downloadUrl.orEmpty().ifBlank { wsMatch?.downloadUrl.orEmpty() },
                            source = existing?.source ?: if (inst.id.startsWith("local.")) "local" else "workshop",
                            declaredCount = inst.declaredCount,
                            modImgCount = inst.modImgCount,
                            bundleCount = inst.bundleCount,
                            pluginCount = inst.pluginCount,
                            savedAt = existing?.savedAt?.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        )
                    )
                    libraryChanged = true
                }
            }
            if (libraryChanged) {
                downloadedModLibrary.clear()
                downloadedModLibrary.addAll(currentLib)
                persistDownloadedModLibrary()
            }
            if (pendingCachedModHintAfterConnect && isPrivilegeReady()) {
                notifyPendingCachedModsIfAny()
            }
        } catch (_: Exception) {
        }
    }

    private fun applyOfficialModulesMap(
        raw: Any?,
        preserveNativeAntiCensor: Boolean = false,
        keepPendingOverrides: Boolean = false,
    ) {
        val prevNative = nativeAntiCensorEnabled
        officialModuleStates.clear()
        legacyModuleIds.clear()
        val map = raw as? Map<*, *> ?: run {
            if (preserveNativeAntiCensor && prevNative) {
                officialModuleStates[OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID] = "enabled"
                nativeAntiCensorEnabled = true
                activeModuleCount = 1
            } else {
                nativeAntiCensorEnabled = false
                activeModuleCount = 0
            }
            return
        }
        val legacySeen = linkedSetOf<String>()
        for ((k, v) in map) {
            val id = k?.toString()?.trim()?.lowercase(Locale.ROOT) ?: continue
            val state = v?.toString()?.trim()?.lowercase(Locale.ROOT) ?: continue
            if (!OfficialModulesCatalog.isSafeId(id)) continue
            if (OfficialModulesCatalog.RETIRED_IDS.contains(id)) {
                legacySeen.add(id)
            } else {
                officialModuleStates[id] = state
            }
        }
        legacyModuleIds.addAll(legacySeen.sorted())
        if (preserveNativeAntiCensor) {
            if (prevNative) {
                officialModuleStates[OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID] = "enabled"
            } else {
                officialModuleStates.remove(OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID)
            }
            nativeAntiCensorEnabled = prevNative
        } else {
            nativeAntiCensorEnabled = officialModuleStates[OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID] == "enabled"
        }
        if (keepPendingOverrides && pendingModuleToggles.isNotEmpty()) {
            for ((pendingId, wantOn) in pendingModuleToggles) {
                officialModuleStates[pendingId] = if (wantOn) "enabled" else "disabled"
            }
        }
        activeModuleCount = officialModules.count { officialModuleStates[it.id] == "enabled" }
    }

    // ---- Mod Presets (Desktop Hub 1:1 port) ----

    fun currentEnabledOfficialIds(): Set<String> {
        val out = LinkedHashSet<String>()
        for (mod in officialModules) {
            val enabled = if (mod.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID) {
                nativeAntiCensorEnabled
            } else {
                officialModuleStates[mod.id] == "enabled"
            }
            if (enabled) out.add(ModCatalogMeta.slug(mod.id))
        }
        return out
    }

    fun activeModPreset(): ModPreset? = activePresetId?.let { id -> modPresets.firstOrNull { it.id == id } }

    fun activePresetDriftCount(): Int {
        val preset = activeModPreset() ?: return 0
        val known = officialModules.map { ModCatalogMeta.slug(it.id) }.toSet()
        return ModPresetStore.driftCount(preset, currentEnabledOfficialIds(), known)
    }

    private fun persistModPresets() {
        prefs.edit()
            .putString(ModPresetStore.PREF_KEY_PRESETS, ModPresetStore.toJson(modPresets.toList()))
            .putString(ModPresetStore.PREF_KEY_ACTIVE_ID, activePresetId)
            .apply()
    }

    fun saveNewModPreset(name: String) {
        val preset = ModPresetStore.create(name, currentEnabledOfficialIds())
        modPresets.add(0, preset)
        activePresetId = preset.id
        persistModPresets()
        toast("已保存模组方案「${preset.name}」（${preset.enabledIds.size} 项启用）")
    }

    fun overwriteActiveModPreset() {
        val current = activeModPreset() ?: return
        val idx = modPresets.indexOfFirst { it.id == current.id }
        if (idx < 0) return
        val updated = current.copy(
            enabledIds = currentEnabledOfficialIds().toSortedSet(),
            updatedAt = System.currentTimeMillis(),
        )
        modPresets[idx] = updated
        persistModPresets()
        toast("已更新方案「${updated.name}」")
    }

    fun renameModPreset(id: String, newName: String) {
        val clean = newName.trim().take(24)
        if (clean.isEmpty()) return
        val idx = modPresets.indexOfFirst { it.id == id }
        if (idx < 0) return
        modPresets[idx] = modPresets[idx].copy(name = clean, updatedAt = System.currentTimeMillis())
        persistModPresets()
        toast("已重命名为「$clean」")
    }

    fun deleteModPreset(id: String) {
        val removed = modPresets.firstOrNull { it.id == id } ?: return
        modPresets.removeAll { it.id == id }
        if (activePresetId == id) activePresetId = null
        persistModPresets()
        toast("已删除方案「${removed.name}」")
    }

    fun applyModPreset(preset: ModPreset) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接授权通道，再切换模组方案。")
            return
        }
        if (batchModsBusy || modTaskBusy) return
        val pkg = selectedPackageName
        val allModular = officialModules
            .map { ModCatalogMeta.slug(it.id) }
            .filter { it != OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID }
        val toEnable = allModular.filter { preset.enabledIds.contains(it) && officialModuleStates[it] != "enabled" }
        val toDisable = allModular.filter { !preset.enabledIds.contains(it) && officialModuleStates[it] == "enabled" }
        val wantAntiCensor = preset.enabledIds.contains(OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID)
        val antiCensorDiffers = wantAntiCensor != nativeAntiCensorEnabled

        batchModsBusy = true
        activePresetId = preset.id
        persistModPresets()
        worker.execute {
            try {
                var lastParsed: Map<String, Any?>? = null
                var preserveNative = true
                if (toEnable.isNotEmpty()) {
                    val csv = OfficialModulesCatalog.toSafeCsv(toEnable)
                    val resp = withPrivilegeBlocking(
                        { it.setOfficialModules(pkg, csv, true, false) },
                        { it.setOfficialModules(pkg, csv, true, false) },
                        { it.setOfficialModules(pkg, csv, true, false) },
                    )
                    lastParsed = MiniJson.parseObject(resp)
                    preserveNative = lastParsed["nativeAntiCensorUnchanged"] == true
                }
                if (toDisable.isNotEmpty()) {
                    val csv = OfficialModulesCatalog.toSafeCsv(toDisable)
                    val resp = withPrivilegeBlocking(
                        { it.setOfficialModules(pkg, csv, false, false) },
                        { it.setOfficialModules(pkg, csv, false, false) },
                        { it.setOfficialModules(pkg, csv, false, false) },
                    )
                    lastParsed = MiniJson.parseObject(resp)
                    preserveNative = lastParsed["nativeAntiCensorUnchanged"] == true
                }
                if (antiCensorDiffers) {
                    val resp = withPrivilegeBlocking(
                        { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, wantAntiCensor, false) },
                        { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, wantAntiCensor, false) },
                        { it.setOfficialModules(pkg, InstallerEngine.NATIVE_ANTI_CENSOR_ID, wantAntiCensor, false) },
                    )
                    lastParsed = MiniJson.parseObject(resp)
                    preserveNative = false
                }
                val finalParsed = lastParsed
                val finalPreserve = preserveNative
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    batchModsBusy = false
                    if (finalParsed != null && finalParsed["ok"] == true) {
                        applyOfficialModulesMap(
                            raw = finalParsed["officialModules"],
                            preserveNativeAntiCensor = finalPreserve,
                        )
                    }
                    val disabledStatic = toDisable.contains("static-portraits")
                    val deps = if (disabledStatic) activeStaticPortraitDependentMods() else emptyList()
                    if (deps.isNotEmpty()) {
                        toast("已应用方案「${preset.name}」（注意：此方案关闭了「立绘替换」，${deps.size} 个卡面/皮肤模组将暂时不显示）")
                    } else {
                        toast("已应用方案「${preset.name}」")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    batchModsBusy = false
                    toast("应用模组方案失败：${e.message}")
                }
            }
        }
    }

    // ---- Custom Card Art (xingshu/custom_cards/xingshu_card_art.json) ----

    fun requestPickCardArtImage(bindToCardKey: String? = null) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接授权通道，再导入自定义手牌图片。")
            return
        }
        pendingCardArtBindKey = bindToCardKey
        onPickCardArtImageRequest?.invoke()
    }

    fun importCardArtImageUri(uri: Uri) {
        val bindKey = pendingCardArtBindKey
        pendingCardArtBindKey = null
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接授权通道，再导入自定义手牌图片。")
            return
        }
        if (customizeBusy) {
            toast("正在处理其他外观任务，请稍候。")
            return
        }
        val pkg = selectedPackageName
        customizeBusy = true
        customizeProgressText = "正在导入自定义手牌图片…"
        worker.execute {
            var tempFile: File? = null
            try {
                val rawName = resolveDisplayName(uri) ?: "card_${System.currentTimeMillis()}.png"
                val fallback = if (rawName.lowercase(Locale.ROOT).endsWith(".jpg") || rawName.lowercase(Locale.ROOT).endsWith(".jpeg")) {
                    "card_${System.currentTimeMillis()}.jpg"
                } else {
                    "card_${System.currentTimeMillis()}.png"
                }
                val safeName = sanitizeLocalImportFileName(rawName, fallback)
                val cacheRoot = File(appContext.cacheDir, "customize_stage").apply { mkdirs() }
                tempFile = File(cacheRoot, "import_cardart_${System.currentTimeMillis()}.bin")
                copyUriToFile(uri, tempFile, 24L * 1024L * 1024L)
                val previewBmp = decodeBoundedBitmap(tempFile, 320)
                val importJson = executeCustomizeImportBlocking(pkg, "cardart", safeName, tempFile)
                val parsed = MiniJson.parseObject(importJson)
                val err = MiniJson.stringField(parsed, "error")
                if (err.isNotEmpty()) throw IOException(err)

                val importedName = MiniJson.stringField(parsed, "fileName").ifEmpty { safeName }
                if (previewBmp != null) {
                    saveCachedCardArtPreview(importedName, tempFile)
                }
                val stateJson = if (!bindKey.isNullOrBlank()) {
                    val nextChoices = CardArtPolicy.setCustom(cardArtConfig.choices, bindKey, importedName)
                    val nextCfg = cardArtConfig.copy(enabled = true, choices = nextChoices)
                    executeCustomizeOpBlocking(pkg, "cardart_save", cardArtConfigToJson(nextCfg))
                } else {
                    executeCustomizeOpBlocking(pkg, "cardart_state", "{}")
                }
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    customizeProgressText = ""
                    if (previewBmp != null) cardArtPreviews[importedName] = previewBmp
                    val stateErr = applyCardArtStateJson(stateJson)
                    if (stateErr != null) {
                        toast(stateErr)
                    } else if (!bindKey.isNullOrBlank()) {
                        toast("已导入并替换手牌：$importedName")
                    } else {
                        toast("已添加手牌素材：$importedName")
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    customizeProgressText = ""
                    toast("导入手牌图片失败：${e.message}")
                }
            } finally {
                tempFile?.delete()
            }
        }
    }

    fun saveCardArtConfig(next: CardArtPolicy.ConfigState, successToast: String? = null) {
        cardArtConfig = next
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接授权通道，才能保存自定义手牌配置。")
            return
        }
        if (customizeBusy) return
        val pkg = selectedPackageName
        val payload = cardArtConfigToJson(next)
        customizeBusy = true
        worker.execute {
            try {
                val resp = executeCustomizeOpBlocking(pkg, "cardart_save", payload)
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    val err = applyCardArtStateJson(resp)
                    if (err != null) toast(err) else if (successToast != null) toast(successToast)
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    toast("保存自定义手牌配置失败：${e.message}")
                }
            }
        }
    }

    fun deleteCardArtFile(fileName: String) {
        if (!isPrivilegeReady()) {
            showConnectSheet = true
            toast("请先连接授权通道，再删除手牌素材。")
            return
        }
        if (customizeBusy) return
        val pkg = selectedPackageName
        customizeBusy = true
        worker.execute {
            try {
                val delResp = executeCustomizeOpBlocking(pkg, "cardart_delete", JSONObject().put("fileName", fileName).toString())
                val cleanedChoices = CardArtPolicy.removeFileReferences(cardArtConfig.choices, fileName)
                val finalResp = if (cleanedChoices != cardArtConfig.choices) {
                    executeCustomizeOpBlocking(pkg, "cardart_save", cardArtConfigToJson(cardArtConfig.copy(choices = cleanedChoices)))
                } else {
                    delResp
                }
                File(File(appContext.cacheDir, "cardart_thumbs"), fileName).delete()
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    cardArtPreviews.remove(fileName)
                    val err = applyCardArtStateJson(finalResp)
                    if (err != null) toast(err) else toast("已删除手牌素材：$fileName")
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    customizeBusy = false
                    toast("删除手牌素材失败：${e.message}")
                }
            }
        }
    }

    fun autoBindCardArtFiles() {
        val names = cardArtFiles.map { it.name }
        if (names.isEmpty()) {
            toast("请先添加手牌图片素材，再执行自动匹配。")
            return
        }
        val (nextChoices, matched) = CardArtPolicy.autoBind(cardArtConfig.choices, names, codexBundle.cards)
        if (matched <= 0) {
            toast("未找到与牌名或编号一致的素材文件名。")
            return
        }
        saveCardArtConfig(cardArtConfig.copy(enabled = true, choices = nextChoices), "已自动匹配 $matched 张手牌。")
    }

    private fun cardArtConfigToJson(cfg: CardArtPolicy.ConfigState): String =
        JSONObject()
            .put("enabled", cfg.enabled)
            .put("cropMode", cfg.cropMode)
            .put("choices", cfg.choices)
            .toString()

    private fun applyCardArtStateJson(json: String): String? {
        return try {
            val root = MiniJson.parseObject(json)
            val err = MiniJson.stringField(root, "error")
            if (err.isNotEmpty()) return err
            cardArtDir = MiniJson.stringField(root, "cardArtDir")
            val cfg = MiniJson.objectField(root, "config")
            if (cfg != null) {
                cardArtConfig = CardArtPolicy.ConfigState(
                    enabled = MiniJson.boolField(cfg, "enabled", true),
                    cropMode = MiniJson.longField(cfg, "cropMode", 0L).toInt().coerceIn(0, 1),
                    choices = MiniJson.stringField(cfg, "choices"),
                )
            }
            val parsedFiles = mutableListOf<CardArtPolicy.MediaFile>()
            val rawFiles = root["files"] as? List<*>
            rawFiles?.forEach { item ->
                @Suppress("UNCHECKED_CAST")
                val m = item as? Map<String, Any?> ?: return@forEach
                val name = MiniJson.stringField(m, "name")
                if (name.isNotEmpty()) {
                    parsedFiles.add(
                        CardArtPolicy.MediaFile(
                            name = name,
                            sizeBytes = MiniJson.longField(m, "sizeBytes", 0L),
                            modifiedAt = MiniJson.longField(m, "modifiedAt", 0L),
                        )
                    )
                }
            }
            cardArtFiles.clear()
            cardArtFiles.addAll(parsedFiles)
            loadCachedCardArtPreviewsAsync(parsedFiles.map { it.name })
            null
        } catch (e: Exception) {
            e.message ?: "解析自定义手牌配置失败"
        }
    }

    private fun saveCachedCardArtPreview(fileName: String, srcFile: File) {
        runCatching {
            val dir = File(appContext.cacheDir, "cardart_thumbs").apply { mkdirs() }
            val dst = File(dir, fileName)
            FileInputStream(srcFile).use { i -> FileOutputStream(dst).use { o -> i.copyTo(o) } }
        }
    }

    private fun loadCachedCardArtPreviewsAsync(names: List<String>) {
        if (names.isEmpty()) return
        thumbWorker.execute {
            val dir = File(appContext.cacheDir, "cardart_thumbs")
            if (!dir.isDirectory) return@execute
            for (name in names) {
                if (disposed || cardArtPreviews.containsKey(name)) continue
                val f = File(dir, name)
                if (!f.isFile) continue
                val bmp = decodeBoundedBitmap(f, 280) ?: continue
                activity.runOnUiThread {
                    if (!disposed) cardArtPreviews[name] = bmp
                }
            }
        }
    }

    // ---- Data Tab: Hot Heroes 7-Day Feed ----

    fun refreshHotHeroesIfStale(maxAgeMs: Long = 120_000L) {
        if (hotHeroesLoading) return
        if (hotHeroes.isNotEmpty() && SystemClock.elapsedRealtime() - lastHotHeroesFetchMs < maxAgeMs) return
        hotHeroesLoading = true
        workshopWorker.execute {
            try {
                val url = java.net.URL("https://astralparty-xingshu.lanxichaxu.cn/api/stats/matches?slot=all&mode=all&days=7")
                val conn = (url.openConnection() as HttpsURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "XingShu-Android/${BuildConfig.VERSION_NAME}")
                }
                val text = try {
                    if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    conn.disconnect()
                }
                val parsed = parseHotHeroesTop5(text)
                lastHotHeroesFetchMs = SystemClock.elapsedRealtime()
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    hotHeroesLoading = false
                    if (parsed.isNotEmpty()) {
                        hotHeroes.clear()
                        hotHeroes.addAll(parsed)
                    }
                }
            } catch (_: Exception) {
                activity.runOnUiThread {
                    if (!disposed) hotHeroesLoading = false
                }
            }
        }
    }

    private fun parseHotHeroesTop5(rawJson: String): List<HotHeroItem> {
        val root = JSONObject(rawJson)
        val heroesArr = root.optJSONArray("heroes")
            ?: root.optJSONObject("data")?.optJSONArray("heroes")
            ?: return emptyList()
        val charById = codexBundle.characters.associateBy { it.id }
        val totalPicks = (0 until heroesArr.length()).sumOf { i ->
            val o = heroesArr.optJSONObject(i) ?: return@sumOf 0
            o.optInt("picks", o.optInt("matches", o.optInt("count", 0)))
        }.coerceAtLeast(1)
        val list = ArrayList<HotHeroItem>()
        for (i in 0 until heroesArr.length()) {
            val o = heroesArr.optJSONObject(i) ?: continue
            val hid = o.optInt("heroId", o.optInt("roleId", o.optInt("id", 0)))
            val picks = o.optInt("picks", o.optInt("matches", o.optInt("count", 0)))
            if (picks <= 0) continue
            val name = o.optString("name", "").ifBlank { charById[hid]?.name ?: "角色 #$hid" }
            val pickRateRaw = o.optDouble("pickRate", -1.0)
            val pickPct = when {
                pickRateRaw in 0.0..1.0 -> (pickRateRaw * 100.0).toFloat()
                pickRateRaw > 1.0 -> pickRateRaw.toFloat()
                else -> (picks * 100f / totalPicks)
            }
            val winRateRaw = o.optDouble("winRate", -1.0)
            val winPct = when {
                winRateRaw in 0.0..1.0 -> (winRateRaw * 100.0).toFloat()
                winRateRaw > 1.0 -> winRateRaw.toFloat()
                else -> {
                    val wins = o.optInt("wins", 0)
                    if (picks > 0) wins * 100f / picks else 0f
                }
            }
            list.add(HotHeroItem(hid, name, picks, pickPct, winPct))
        }
        return list.sortedByDescending { it.picks }.take(5)
    }
}
