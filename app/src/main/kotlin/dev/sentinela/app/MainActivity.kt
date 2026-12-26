package dev.sentinela.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import dev.sentinela.core.apps.ScanPlan
import android.Manifest
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.graphics.Color
import android.os.Bundle
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.sentinela.core.QrAnalyzer
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.Verdict
import dev.sentinela.core.assistant.DeviceFacts
import dev.sentinela.core.assistant.Draft
import dev.sentinela.core.assistant.Turn
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Screen {
    data object Home : Screen
    data object Scan : Screen
    data object Audit : Screen
    data object Assistant : Screen
    data class Check(val text: String) : Screen
    data class Qr(val raw: String) : Screen
}

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf<Screen>(Screen.Home)
    private var resumes by mutableIntStateOf(0)
    private val chat = mutableStateListOf<ChatItem>()
    private val link by lazy { ChatLink(this) }
    private var chatOn by mutableStateOf(false)
    private val talk by lazy { PhoneTools(applicationContext, guard, ::protection).let { t -> CloudChat(link::send, t::run) } }
    private var online by mutableStateOf(OnlineState())
    /** Fica guardado ao trocar de tela: voltar para Apps atualiza sem apagar o que já se sabe. */
    private var findings by mutableStateOf<List<AppAudit.Finding>?>(null)
    private val guard by lazy { Guard.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SystemBarStyle.dark(Color.TRANSPARENT).let { enableEdgeToEdge(it, it) } // o app é sempre escuro
        OnlineLink.loadOnce(this); AppWatch.schedule(this); chatOn = link.enabled
        Thread { cleanOldModel() }.start()
        if (savedInstanceState == null) handle(intent)
        setContent { SentinelaTheme { Box(Modifier.fillMaxSize().aurora()) { CompositionLocalProvider(LocalContentColor provides Snow) { Frame() } } } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    override fun onResume() { super.onResume(); resumes++; online(OnlineLink.Command.STATUS) }

    private fun online(c: OnlineLink.Command) { lifecycleScope.launch { online = withContext(Dispatchers.IO) { OnlineLink(this@MainActivity).send(c) } } }

    private fun handle(i: Intent?) {
        when (i?.action) {
            ACTION_AUDIT -> screen = Screen.Audit
            Intent.ACTION_PROCESS_TEXT -> i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.let { screen = Screen.Check(it.toString()) }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION") val image = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val text = i.getStringExtra(Intent.EXTRA_TEXT)
                if (image != null) decodeShared(image) else if (text != null) screen = Screen.Check(text)
            }
        }
    }

    private fun decodeShared(uri: Uri) = Thread {
        val raw = runCatching {
            if (uri.scheme != "content") return@runCatching null
            val bmp = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 2000).coerceAtLeast(1))
            } else @Suppress("DEPRECATION") MediaStore.Images.Media.getBitmap(contentResolver, uri)
            QrDecoder.decode(bmp)
        }.getOrNull()
        runOnUiThread { if (raw != null) screen = Screen.Qr(raw) else toast("Não encontrei um QR code nessa imagem.") }
    }.start()

    /** Conteúdo com troca suave e barra de navegação nas três telas principais. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Frame() = Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        AnimatedContent(screen, Modifier.weight(1f), { (fadeIn(tween(260)) + scaleIn(tween(260), 0.98f)) togetherWith fadeOut(tween(140)) }, contentKey = { it::class }, label = "tela") { Content(it) }
        if (TABS.any { it.first == screen } && !WindowInsets.isImeVisible) NavigationBar(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(28.dp)), containerColor = PanelHigh, windowInsets = WindowInsets(0)) {
            TABS.forEach { (to, icon, label) -> NavigationBarItem(screen == to, { screen = to }, { Icon(painterResource(icon), null) }, label = { Text(label) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Mint, selectedTextColor = Mint, indicatorColor = Mint.copy(alpha = 0.16f), unselectedIconColor = Mist, unselectedTextColor = Mist)) }
        }
    }

    @Composable
    private fun Content(s: Screen) {
        BackHandler(screen != Screen.Home) { screen = Screen.Home }
        val camera = rememberLauncherForActivityResult(RequestPermission()) { if (it) screen = Screen.Scan else toast("Sem a câmera não dá para ler o QR. Você ainda pode compartilhar uma foto dele com o Sentinela.") }
        val notify = rememberLauncherForActivityResult(RequestPermission()) { openListenerSettings() }
        val log = remember { AlertLog(this) }
        when (s) {
            Screen.Home -> {
                // Um alerta ou uma verificação em segundo plano muda o início na hora, mesmo com ele aberto.
                var news by remember { mutableIntStateOf(0) }
                DisposableEffect(Unit) {
                    val watched = listOf("scan", "alerts").map { getSharedPreferences(it, MODE_PRIVATE) }
                    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> news++ }
                    watched.forEach { it.registerOnSharedPreferenceChangeListener(listener) }
                    onDispose { watched.forEach { it.unregisterOnSharedPreferenceChangeListener(listener) } }
                }
                var entries by remember(resumes, news) { mutableStateOf(log.all()) }
                // Recém-ligada: atualiza o cartão sozinho até a lista chegar ou o download falhar.
                LaunchedEffect(online.enabled, online.listTime, online.error) {
                    while (online.enabled && online.listTime == 0L && online.error == null) { delay(3_000); online(OnlineLink.Command.STATUS) }
                }
                // Primeira abertura ou versão nova: sem uma análise atual, o escudo não pode dizer que está tudo bem.
                val audit = remember { AppAudit(this) }
                var scanning by remember { mutableStateOf(AppWatch.plan(this).mode != ScanPlan.Mode.MANUAL && audit.last() == null) }
                LaunchedEffect(Unit) { if (scanning) { withContext(Dispatchers.Default) { runCatching { AppWatch.check(this@MainActivity) } }; scanning = false; entries = log.all() } }
                HomeScreen(
                    remember(resumes) { protection() }, entries,
                    onScan = { if (granted(Manifest.permission.CAMERA)) screen = Screen.Scan else camera.launch(Manifest.permission.CAMERA) },
                    onAssistant = { screen = Screen.Assistant }, onCheck = { screen = Screen.Check("") }, onAudit = { screen = Screen.Audit }, onLinks = ::requestBrowserRole,
                    onMessages = { if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else openListenerSettings() },
                    onClear = { log.clear(); entries = emptyList() },
                    online = online, onOnline = { online(if (it) OnlineLink.Command.ENABLE else OnlineLink.Command.DISABLE) },
                    checks = remember(resumes) { log.checks().filterKeys { it > java.time.LocalDate.now().minusDays(7) }.values.sum() }, apps = remember(resumes, scanning, news) { audit.last()?.second ?: 0 }, dangers = remember(resumes, scanning, news) { audit.dangers() }, scanning = scanning,
                )
            }
            Screen.Scan -> Box { CameraScreen { raw -> screen = Screen.Qr(raw) }; ScanFrame { screen = Screen.Home } }
            Screen.Audit -> {
                val audit = remember { AppAudit(this) }
                var selfTest by remember { mutableStateOf<String?>(null) }
                val progress by AppAudit.progress.collectAsState(); var again by remember { mutableIntStateOf(0) }; var plan by remember { mutableStateOf(AppWatch.plan(this)) }
                LaunchedEffect(resumes, again) { findings = withContext(Dispatchers.Default) { audit.scan() } }
                val uploads by produceState<List<String>?>(null, resumes) { value = withContext(Dispatchers.Default) { audit.topUploads() } }
                AuditScreen(findings, remember(resumes) { audit.storage() }, progress = progress, last = remember(findings) { audit.last() }, plan = plan, onPlan = { plan = it; AppWatch.setPlan(this, it) }, onScan = { findings = null; again++ },
                    onUninstall = { launch(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", it, null))) },
                    onAccessibility = { launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onClean = { launch(Intent(StorageManager.ACTION_MANAGE_STORAGE)) }, uploads = uploads, onUsageAccess = { launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, selfTest = selfTest, onSelfTest = { selfTest = "Testando…"; lifecycleScope.launch { selfTest = withContext(Dispatchers.Default) { guard.encoder.selfTest() } } })
            }
            Screen.Assistant -> {
                AssistantScreen(chat, ::ask, ::share, ChatState(link.available, chatOn), { link.enable(it); chatOn = link.enabled }) { screen = Screen.Audit }
            }
            is Screen.Check -> CheckScreen(s.text, { screen = Screen.Home }, ::analyze)
            is Screen.Qr -> {
                val result by produceState<QrAnalyzer.Result?>(null, s.raw) {
                    value = withContext(Dispatchers.Default) { guard.qr.analyze(s.raw).also { log.countCheck(); if (it.verdict.level != RiskLevel.SAFE) log.add("QR code", it.verdict) } }
                }
                val r = result
                if (r == null) Box(Modifier.fillMaxSize(), Alignment.Center) { Dots() } else QrResult(r, s.raw, onAgain = { screen = Screen.Home }, onOpen = { raw ->
                    val url = if ("://" in raw) raw else "https://$raw"
                    if (!BrowserForwarder(this).open(Uri.parse(url).normalizeScheme())) toast("Nenhum navegador encontrado.")
                }, onCopy = { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Pix", it)); toast("Código Pix copiado.") })
            }
        }
    }

    private fun analyze(text: String): Verdict = guard.messages.analyze(text).let { m -> if (' ' in text.trim() || m.links.isEmpty()) m.verdict else Guard.urls.analyze(text).verdict }

    private fun ask(question: String) {
        val history = chat.mapNotNull { c -> c.answer?.let { Turn(c.question, it.text) } }; val online = chatOn
        chat += ChatItem(question, writing = true)
        val at = chat.lastIndex
        fun show(change: (ChatItem) -> ChatItem) = runOnUiThread { chat[at] = change(chat[at]) }
        lifecycleScope.launch(Dispatchers.IO) {
            val report = guard.assistant.report(question, ::facts)
            fun offline(note: String? = null) {
                val a = report ?: runCatching { guard.assistant.draft(question, history, ::facts) }.getOrElse { Draft("Algo deu errado ao responder. Tente de novo.", emptyList()) }
                show { ChatItem(question, a, note = note) }
            }
            if (report != null || !online) return@launch offline()
            try {
                val pasted = guard.assistant.pasted(question); val guide = guard.assistant.find(question).firstOrNull()
                if (pasted != null) show { it.copy(level = pasted.level) }
                val context = listOfNotNull(guide?.let { "GUIA: ${it.title}\n${it.body}" }, pasted?.let { "ANÁLISE: ${PhoneTools.describe(it)}" }).joinToString("\n\n")
                val r = talk.ask(question, context, { step -> show { it.copy(steps = it.steps + step, talk = null) } }, { t -> show { it.copy(talk = t.ifEmpty { null }) } })
                show { it.copy(talk = r.text, writing = false) }
            } catch (e: Exception) { offline("${(e as? ChatLink.Refused)?.message ?: "A conversa falhou."} Enquanto isso, um guia:") }
        }
    }

    /** Até a versão 0.7 o app guardava um modelo de 2,5 GB no celular, que não é mais usado. */
    private fun cleanOldModel() { listOf("conversa.litertlm", "conversa.part").forEach { java.io.File(noBackupFilesDir, it).delete() }; java.io.File(cacheDir, "conversa").deleteRecursively() }

    private fun protection() = Protection(isDefaultBrowser(), listensToNotifications(), AppWatch.plan(this).mode != ScanPlan.Mode.MANUAL)

    private fun facts(): DeviceFacts {
        val log = AlertLog(this); val audit = AppAudit(this); val storage = audit.storage()
        return DeviceFacts(log.all(), log.checks(), isDefaultBrowser(), listensToNotifications(), audit.scan().map { if (it.verdict.level == RiskLevel.DANGEROUS) "${it.label} (perigoso)" else it.label }, storage.freeBytes, storage.totalBytes, audit.topUploads())
    }

    private fun share(text: String) = launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Compartilhar relatório"))

    companion object {
        const val ACTION_AUDIT = "dev.sentinela.app.AUDIT"
        private val TABS = listOf(Triple(Screen.Home, R.drawable.ic_home, "Início"), Triple(Screen.Audit, R.drawable.ic_apps, "Apps"), Triple(Screen.Assistant, R.drawable.ic_spark, "Assistente"))
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun launch(i: Intent) { runCatching { startActivity(i) }.onFailure { toast("Seu aparelho não oferece esta tela.") } }
    private fun openListenerSettings() = launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    private fun listensToNotifications() = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        .split(':').any { ComponentName.unflattenFromString(it)?.packageName == packageName }

    private fun isDefaultBrowser() = packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName

    private fun requestBrowserRole() {
        val roles = if (Build.VERSION.SDK_INT >= 29) getSystemService(RoleManager::class.java) else null
        if (Build.VERSION.SDK_INT >= 29 && roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER) && !roles.isRoleHeld(RoleManager.ROLE_BROWSER))
            @Suppress("DEPRECATION") startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 1)
        else launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }
}

@Composable
private fun CameraScreen(onFound: (String) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val provider = remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val callback by rememberUpdatedState(onFound)
    DisposableEffect(Unit) { onDispose { provider.value?.unbindAll(); executor.shutdown() } }
    Column(Modifier.fillMaxSize()) {
        AndroidView({ ctx ->
            PreviewView(ctx).also { view ->
                val main = ContextCompat.getMainExecutor(ctx)
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    val cam = future.get().also { provider.value = it }
                    val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                    var done = false
                    val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                    analysis.setAnalyzer(executor, QrFrameAnalyzer { raw -> main.execute { if (!done) { done = true; callback(raw) } } })
                    runCatching { cam.unbindAll(); cam.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }
                }, main)
            }
        }, Modifier.fillMaxSize())
    }
}
