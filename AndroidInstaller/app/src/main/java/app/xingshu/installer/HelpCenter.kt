package app.xingshu.installer

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Everything behind asking for help: the feedback page, the diagnostic bundle, the version line and
 * the QQ groups. Kept apart from [AppController], which only hands in what it already knows.
 */
@Stable
internal class HelpCenter(
    private val activity: Activity,
    private val prefs: SharedPreferences,
    private val controller: AppController,
) {
    private val main = Handler(Looper.getMainLooper())
    private val requests = Executors.newFixedThreadPool(3) { Thread(it, "feedback").apply { isDaemon = true } }
    // Its own line: sending must not wait behind reads nobody needs any more.
    private val submits = Executors.newSingleThreadExecutor { Thread(it, "feedback-submit").apply { isDaemon = true } }
    private val packer = Executors.newSingleThreadExecutor { Thread(it, "diagnostic-bundle").apply { isDaemon = true } }
    private val log = LauncherLogStore.open(activity.applicationContext.filesDir)
    @Volatile private var closed = false

    val feedback = FeedbackDesk(
        api = FeedbackClient(),
        shelf = object : FeedbackShelf {
            override fun read(key: String): String? = prefs.getString(key, null)
            override fun write(key: String, value: String) = prefs.edit().putString(key, value).apply()
        },
        background = { task -> runCatching { requests.execute(task) } },
        submitting = { task -> runCatching { submits.execute(task) } },
        expire = { token, said -> if (controller.expirePlatformSession(token) && said.isNotEmpty()) controller.toast(said) },
        ui = ::onUi,
        caller = {
            val token = controller.platformToken.trim()
            FeedbackCaller(token, controller.getOrCreateGuestReactionId(), FeedbackFacts.whoOf(token, controller.platformUser?.id))
        },
        versionText = ::versionShort,
        phoneText = { HelpText.phoneText(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty(), Build.VERSION.RELEASE.orEmpty()) },
    )

    var catVisible by mutableStateOf(prefs.getBoolean(KEY_CAT, true))
        private set

    val bundle = BundleDesk()
    var withPlugin by mutableStateOf(true)
    var withLauncher by mutableStateOf(true)

    private val newsCheck = Runnable {
        if (!closed) {
            readMissingAccount()
            feedback.checkNews(SystemClock.elapsedRealtime())
        }
    }

    init {
        LauncherLogStore.record("星枢启动器 ${BuildConfig.VERSION_NAME} 启动，安卓 ${Build.VERSION.RELEASE}")
    }

    private fun onUi(task: () -> Unit) {
        activity.runOnUiThread { if (!closed) task() }
    }

    fun onResume() = planNewsCheck()

    /** Whoever is signed in now has answers of their own, and the dot of the one before goes out. */
    fun accountChanged() {
        feedback.syncOwner()
        planNewsCheck()
    }

    /** It may have failed at startup without a network. Once read it comes back through [accountChanged]. */
    private fun readMissingAccount() {
        if (controller.platformToken.isNotBlank() && controller.platformUser == null) controller.refreshPlatformAccountAsync()
    }

    private fun planNewsCheck() {
        // Not in the first seconds: starting up already reads enough.
        main.removeCallbacks(newsCheck)
        main.postDelayed(newsCheck, NEWS_DELAY_MS)
    }

    fun dispose() {
        closed = true
        main.removeCallbacks(newsCheck)
        requests.shutdownNow()
        submits.shutdownNow()
        packer.shutdownNow()
    }

    fun showCat(visible: Boolean) {
        catVisible = visible
        prefs.edit().putBoolean(KEY_CAT, visible).apply()
    }

    /** The system-wide "remove animations" switch, which Compose timers know nothing about. */
    fun animationsOff(): Boolean =
        Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    // ---- Versions and groups ----

    private fun plugin(): String? = controller.selectedChannel()?.let {
        HelpText.pluginVersion(it.installState, it.installedRuntimeVersion)
    }

    fun versionShort(): String {
        val channel = controller.selectedChannel()
        return HelpText.versionShort(BuildConfig.VERSION_NAME, plugin(), channel?.versionName.orEmpty(), channel?.label.orEmpty())
    }

    fun versionLine(): String {
        val channel = controller.selectedChannel()
        return HelpText.versionLine(BuildConfig.VERSION_NAME, plugin(), channel?.versionName.orEmpty(), channel?.label.orEmpty())
    }

    /** What the home page goes by; its headline, the line below and the to-dos all come from this. */
    fun homeFacts(): HomeText.Facts {
        val channel = controller.selectedChannel()
        return HomeText.Facts(
            hasGame = controller.channels.isNotEmpty(),
            gameVersion = channel?.versionName.orEmpty(),
            installState = channel?.installState.orEmpty(),
            running = channel?.running == true,
            authorized = controller.isPrivilegeReady(),
            speedOnly = controller.speedEngine.bundleState == "speed_micro",
            coreGameVersion = controller.coreSpec.gameVersion,
            coreSource = controller.coreSpec.source,
        )
    }

    fun gameAhead(): Boolean = HomeText.caseOf(homeFacts()) == HomeText.Case.GAME_AHEAD

    fun copyVersion() = copy(versionLine(), "已复制版本信息。")

    fun copyGroup(group: HelpText.QqGroup) = copy(group.number, "已复制${group.label}群号，请到 QQ 里搜索加入。")

    private fun copy(text: String, said: String) {
        val board = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val done = board != null && runCatching { board.setPrimaryClip(ClipData.newPlainText("星枢", text)) }.isSuccess
        controller.toast(if (done) said else "没有复制上，请重试。")
    }

    // ---- Feedback ----

    /** The kitten passes no seed, so it opens on the player's own ones when there is something new. */
    fun openFeedback(seed: FeedbackSeed? = null) {
        controller.subPages.removeAll { it is SubPage.Feedback }
        controller.openSubPage(SubPage.Feedback(seed))
    }

    /** `xingshu://feedback` from inside the game, whatever page or sheet is in front. */
    fun openFeedbackFromGame() {
        controller.showAccountMenu = false
        controller.showChannelSheet = false
        controller.showConnectSheet = false
        controller.showUpdateModal = false
        // These only ask or offer something. A conflict backup, a manual install or a QQ sign-in that is
        // under way stays in front.
        controller.showPlatformLoginDialog = false
        controller.pendingWorkshopPromptMod = null
        controller.emotePickerMod = null
        bundle.close()
        if (controller.showOnboardingWizard) controller.deferOnboardingWizard()
        openFeedback(FeedbackSeed(modId = FeedbackFacts.RUNTIME))
    }

    fun onFeedbackOpened(seed: FeedbackSeed?) {
        val name = seed?.modId?.let { id -> (FeedbackFacts.SYSTEM_TARGETS + mods()).firstOrNull { it.id == id }?.name }.orEmpty()
        readMissingAccount()
        feedback.open(seed, name)
    }

    fun readAccount() {
        controller.refreshPlatformAccountAsync { controller.toast("账号还是没有读到，请检查网络后重试。") }
    }

    /** Ids as the website knows them, so its mod filter finds these as well. */
    fun mods(): List<FeedbackTarget> {
        val official = controller.officialModules.map {
            FeedbackTarget("xingshu.launcher.${ModCatalogMeta.slug(it.id)}", it.name, controller.officialModuleStates[it.id] == "enabled")
        }
        val taken = official.map { it.id }.toSet()
        val others = controller.workshopMods.filter { it.id !in taken }
            .map { FeedbackTarget(it.id, it.name, controller.findInstalledWorkshopMod(it) != null) }
        return official + others
    }

    // ---- Diagnostic bundle ----

    fun openBundle() {
        if (!bundle.open()) return
        withPlugin = controller.isPrivilegeReady()
        withLauncher = true
    }

    fun packBundle() {
        if (!bundle.start()) return
        val summary = summary()
        val target = controller.selectedPackageName
        val plugin = withPlugin && controller.isPrivilegeReady()
        val launcher = withLauncher
        val redactor = redactor()
        runCatching {
            packer.execute {
                val result = runCatching {
                    val files = ArrayList<DiagnosticBundle.TextFile>()
                    val notes = ArrayList<String>()
                    if (plugin) readGameLogs(target, files, notes)
                    else if (!controller.isPrivilegeReady()) notes.add("没有授权，星枢插件的运行记录没有带上。")
                    if (launcher) {
                        LauncherLogStore.flush()
                        log.files().forEach { file ->
                            runCatching { DiagnosticBundle.read(file) }
                                .onSuccess {
                                    files.add(DiagnosticBundle.TextFile("launcher/${file.name}", it.text))
                                    if (it.cut) notes.add(DiagnosticBundle.cutNote(file.name))
                                }
                                .onFailure { notes.add("${file.name} 没有读到。") }
                        }
                    }
                    val made = DiagnosticBundle.pack(summary, files, notes, redactor)
                    val dir = DiagnosticBundleProvider.folder(activity.applicationContext)
                    dir.mkdirs()
                    dir.listFiles().orEmpty().forEach { it.delete() }
                    File(dir, made.fileName).writeBytes(made.bytes)
                    made
                }
                onUi {
                    if (bundle.finish(result.getOrNull())) {
                        controller.toast(
                            if (result.isSuccess) "诊断包已导出。" else "诊断包没有导出成功。",
                            SnackbarAction("查看") { openBundle() },
                        )
                    }
                }
            }
        }
    }

    /** One file per call through the channel that is connected already. A hanging one never blocks the rest. */
    private fun readGameLogs(target: String, files: MutableList<DiagnosticBundle.TextFile>, notes: MutableList<String>) {
        val reader = Executors.newSingleThreadExecutor { Thread(it, "diagnostic-logs").apply { isDaemon = true } }
        try {
            DiagnosticBundle.collectGameLogs(files, notes) { name ->
                reader.submit<DiagnosticBundle.Log?> { DiagnosticBundle.parseLog(controller.readDiagnosticLogBlocking(target, name)) }
                    .get(LOG_WAIT_SECONDS, TimeUnit.SECONDS)
            }
        } finally {
            reader.shutdownNow()
        }
    }

    private fun redactor() = DiagnosticRedactor().apply {
        controller.boundSession?.let {
            knowPlayer(it.uid, it.nick)
            knowSecret(it.token)
        }
        controller.platformUser?.let {
            knowPlayer(it.uid.toString(), it.displayName, it.username)
            knowSecret(it.id)
        }
        knowSecret(controller.platformToken)
        knowSecret(controller.getOrCreateGuestReactionId())
        knowSecret(MobileAuthHub.getOrCreateDeviceId(prefs))
        knowSecret(Settings.Secure.getString(activity.contentResolver, Settings.Secure.ANDROID_ID).orEmpty())
        @Suppress("DEPRECATION")
        knowSecret(Build.SERIAL.orEmpty())
    }

    private fun summary(): String = buildString {
        val channel = controller.selectedChannel()
        append(controller.buildDiagnosticReport())
        appendLine("--- 现在的情况 ---")
        appendLine("版本信息：${versionLine()}")
        appendLine("手机厂商：${Build.MANUFACTURER} / ${Build.BRAND}，${DiagnosticRedactor.SYSTEM_VERSION}${Build.DISPLAY}")
        appendLine("游戏版本：${channel?.versionName?.ifBlank { null } ?: "未读到"}")
        appendLine("已装插件：${plugin()?.ifBlank { "没有安装" } ?: "未读到"}")
        appendLine("安装状态：${channel?.let { "${HelpText.coreStateText(it.installState)}（${it.installState}）" } ?: "没有找到游戏"}")
        if (gameAhead()) appendLine("游戏比星枢支持的版本新，星枢还没有跟上。")
        if (controller.speedEngine.notice.isNotBlank()) appendLine("纯速微引擎：${controller.speedEngine.notice}")
        appendLine("自己装的模组：${controller.installedMods.size} 个")
        controller.installedMods.forEach { appendLine("  ${it.name}（${it.id}）${it.version}") }
    }

    private fun bundleFile(): File? =
        bundle.packed?.let { File(DiagnosticBundleProvider.folder(activity.applicationContext), it.fileName) }?.takeIf { it.isFile }

    /** Hands the one zip to the app picked in the system sheet; nothing is sent before that. */
    fun shareBundle() {
        val made = bundle.packed
        if (made == null || bundleFile() == null) {
            bundle.failed("诊断包已经被系统清理，请重新导出。")
            return
        }
        val uri = DiagnosticBundleProvider.uri()
        val send = Intent(Intent.ACTION_SEND)
            .setType(DiagnosticBundle.MIME)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(made.fileName, uri)
        val opened = runCatching {
            activity.startActivity(Intent.createChooser(send, "发送诊断包").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.isSuccess
        if (!opened) controller.toast("没有找到可以发送文件的应用，请点击“存到手机”。")
    }

    fun saveBundle() {
        val made = bundle.packed ?: return
        // Throws where the system's own file picker was switched off.
        val opened = runCatching { controller.onExportLogRequest?.invoke(made.fileName) }.isSuccess
        if (!opened) controller.toast("这台手机不能选择保存位置，请点击“选择应用发送”。")
    }

    fun writeBundleTo(uri: Uri) {
        runCatching {
            packer.execute {
                val done = runCatching {
                    // The system may have restarted the app while its file picker was open; the zip is still there.
                    val bytes = bundle.packed?.bytes
                        ?: DiagnosticBundleProvider.folder(activity.applicationContext).listFiles().orEmpty().single().readBytes()
                    checkNotNull(activity.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }.isSuccess
                onUi {
                    controller.toast(if (done) "诊断包已存好，请把它发到 QQ 群。" else "没有存成，请换一个位置重试。")
                    if (done) bundle.close()
                }
            }
        }
    }

    private companion object {
        const val KEY_CAT = "helpCatVisible"
        const val NEWS_DELAY_MS = 6_000L
        const val LOG_WAIT_SECONDS = 20L
    }
}
