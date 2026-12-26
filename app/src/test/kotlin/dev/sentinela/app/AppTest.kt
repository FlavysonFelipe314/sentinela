package dev.sentinela.app

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import dev.sentinela.core.MessageAnalyzer
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.assistant.AlertRecord
import dev.sentinela.core.assistant.Assistant
import dev.sentinela.core.assistant.DeviceFacts
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun installBrowser() {
        val c = ComponentName("com.android.chrome", "com.android.chrome.Main")
        shadowOf(app.packageManager).apply {
            addActivityIfNotPresent(c).exported = true
            addIntentFilterForActivity(c, IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addCategory(Intent.CATEGORY_BROWSABLE); addDataScheme("https"); addDataScheme("http") })
        }
    }

    private fun open(url: String) = Robolectric.buildActivity(LinkGuardActivity::class.java, Intent(Intent.ACTION_VIEW, Uri.parse(url)).putExtra("x", "y")).create()

    @Test fun `so dois arquivos do codigo usam a internet`() {
        // IDN e URLDecoder só convertem texto; não abrem conexão.
        val net = Regex("java\\.net\\.(?!URI\\b|IDN\\b|URLDecoder\\b)|HttpURLConnection|URLConnection|DownloadManager|Socket|WebView|android\\.net\\.http|okhttp")
        val src = listOf(File("src/main/kotlin"), File("../core/src/main/kotlin")).onEach { assertTrue(it.isDirectory) }.flatMap { it.walk().filter { f -> f.extension == "kt" } }
        assertEquals(listOf("ChatLink.kt", "OnlineLink.kt"), src.filter { net.containsMatchIn(it.readText()) }.map { it.name }.sorted())
    }

    @Test fun `sem ligar o seletor nada e baixado e desligar apaga tudo`() {
        val o = OnlineLink(app); val jobs = app.getSystemService(android.app.job.JobScheduler::class.java)
        o.send(OnlineLink.Command.UPDATE); o.fetch()
        assertTrue(jobs.allPendingJobs.isEmpty()); assertEquals(OnlineState(), o.send(OnlineLink.Command.STATUS))
        assertTrue(o.send(OnlineLink.Command.ENABLE).enabled); assertEquals(2, jobs.allPendingJobs.size)
        assertEquals(OnlineState(), o.send(OnlineLink.Command.DISABLE)); assertTrue(jobs.allPendingJobs.isEmpty())
        assertThrows(java.io.IOException::class.java) { OnlineLink.limited(ByteArray(200_000).inputStream(), 100_000).readBytes() }
    }

    @Test fun `link comum vai direto ao navegador sem extras`() {
        installBrowser()
        val a = open("https://pt.wikipedia.org/wiki/Brasil").get()
        val next = shadowOf(app).nextStartedActivity
        assertEquals("com.android.chrome", next.component?.packageName)
        assertEquals("https://pt.wikipedia.org/wiki/Brasil", next.dataString)
        assertNull(next.extras)
        assertTrue(a.isFinishing)
    }

    @Test fun `link de golpe e segurado e vai para o historico`() {
        installBrowser()
        val a = open("https://itau-seguranca.com/login").get()
        assertNull(shadowOf(app).nextStartedActivity)
        assertFalse(a.isFinishing)
        assertEquals(RiskLevel.DANGEROUS, AlertLog(app).all().single().level)
    }

    @Test fun `mensagem de golpe notifica uma vez e nao guarda o texto`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val s = Robolectric.buildService(MessageGuardService::class.java).create().get()
        val text = "Oi mãe, esse é meu número novo. Faz um pix de R$ 900 pra mim? Não conta pra ninguém"
        repeat(2) { s.inspect(text, "WhatsApp") }
        s.inspect("Vamos almoçar amanhã?", "WhatsApp")
        assertEquals(1, shadowOf(app.getSystemService(NotificationManager::class.java)).size())
        assertFalse(app.getSharedPreferences("alerts", 0).all.toString().contains("900"))
    }

    @Test fun `le qr code de imagem`() {
        val m = QRCodeWriter().encode("https://nubank-premio.top", BarcodeFormat.QR_CODE, 300, 300)
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        for (x in 0 until 300) for (y in 0 until 300) b.setPixel(x, y, if (m[x, y]) -0x1000000 else -1)
        assertEquals("https://nubank-premio.top", QrDecoder.decode(b))
    }

    @Test fun `perfil de trojan bancario e perigoso`() {
        assertEquals(RiskLevel.DANGEROUS, AppAudit.assess(AppAudit.Signals(false, true, hidden = true, code = listOf(dev.sentinela.core.Reason("SMS", 0.3, "")))).level)
        assertEquals(RiskLevel.SAFE, AppAudit.assess(AppAudit.Signals(true, false)).level)
    }

    @Test fun `app escondido fora da loja que envia dados e perigoso`() {
        val spy = AppAudit.assess(AppAudit.Signals(false, hidden = true, sent = 120_000_000))
        assertEquals(RiskLevel.DANGEROUS, spy.level)
        assertTrue(spy.reasons.any { "120 MB" in it.message })
        assertEquals(RiskLevel.SAFE, AppAudit.assess(AppAudit.Signals(true, hidden = true, sent = 900_000_000)).level) // teclado ou backup da loja
    }

    @Test fun `promocao da propria loja nao e lida mas conversa e app de fora sao`() {
        assertFalse(MessageGuardService.reads("com.luizalabs.mlapp", conversation = false, trusted = true))
        assertFalse(MessageGuardService.reads("com.shopee.br", conversation = false, trusted = true))
        for (p in listOf("com.whatsapp", "com.google.android.apps.messaging", "com.google.android.gm", "com.android.chrome")) assertTrue(p, MessageGuardService.reads(p, conversation = false, trusted = true))
        assertTrue(MessageGuardService.reads("com.luizalabs.mlapp", conversation = true, trusted = true)) // chat com vendedor
        assertTrue(MessageGuardService.reads("com.lanterna.gratis", conversation = false, trusted = false))
    }

    @Test fun `espiao conhecido e perigoso mesmo vindo da loja`() {
        assertEquals(RiskLevel.DANGEROUS, AppAudit.assess(AppAudit.Signals(true, spy = dev.sentinela.core.KnownSpy("X", true))).level)
        assertEquals(RiskLevel.SUSPICIOUS, AppAudit.assess(AppAudit.Signals(true, spy = dev.sentinela.core.KnownSpy("X", false))).level)
    }

    @Test fun `app novo suspeito avisa uma vez so`() {
        app.packageManager.let { shadowOf(it).installPackage(android.content.pm.PackageInfo().apply { packageName = "com.hellospy"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "com.hellospy"; name = "Sistema" } }) }
        repeat(2) { AppWatch.check(app, "com.hellospy") }
        val log = AlertLog(app).all().filter { "KNOWN_SPY" in it.codes }
        assertEquals(1, log.size)
        AppWatch.check(app, "com.hellospy", installed = true); assertEquals(2, AlertLog(app).all().count { "KNOWN_SPY" in it.codes }) // reinstalado: avisa de novo
        assertEquals(1, AppAudit(app).dangers()) // o início fica vermelho até o app sair
        shadowOf(app.packageManager).removePackage("com.hellospy"); assertEquals(0, AppAudit(app).dangers())
    }

    @Test fun `inicio nao diz que esta tudo bem com app perigoso`() {
        compose.setContent { SentinelaTheme { HomeScreen(Protection(true, true), emptyList(), {}, {}, {}, {}, {}, {}, {}, dangers = 2) } }
        compose.onNodeWithText("2 apps perigosos").assertExists(); compose.onNodeWithText("Guardas ativas").assertDoesNotExist()
    }

    @Test fun `auxiliar com a mesma assinatura nao e suspeito mas impostor e`() {
        val pm = shadowOf(app.packageManager)
        fun install(sig: String) = pm.installPackage(android.content.pm.PackageInfo().apply {
            packageName = "dev.sentinela.online"; signatures = arrayOf(android.content.pm.Signature(sig))
            applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "dev.sentinela.online"; name = "Sentinela Online" }
        })
        pm.getInternalMutablePackageInfo(app.packageName).signatures = arrayOf(android.content.pm.Signature("aa"))
        install("bb"); assertEquals(1, AppAudit(app).scan("dev.sentinela.online").size)
        install("aa"); assertEquals(0, AppAudit(app).scan("dev.sentinela.online").size)
    }

    @Test fun `permissao sem prova e suspeita mas nao perigo`() {
        fun r(c: String, w: Double) = dev.sentinela.core.Reason(c, w, "")
        val many = listOf(r("SPY_PROFILE", .5), r("SMS", .3), r("OVERLAY", .2), r("SEND_SMS", .25))
        assertEquals(RiskLevel.SUSPICIOUS, AppAudit.assess(AppAudit.Signals(false, code = many)).level)
        assertEquals(RiskLevel.DANGEROUS, AppAudit.assess(AppAudit.Signals(false, hidden = true, code = many)).level)
        assertEquals(RiskLevel.SAFE, AppAudit.assess(AppAudit.Signals(false)).level)
    }

    @Test fun `agenda escolhida e guardada e o modo manual cancela tudo`() {
        val jobs = app.getSystemService(android.app.job.JobScheduler::class.java); val m = dev.sentinela.core.apps.ScanPlan.Mode.MANUAL
        AppWatch.schedule(app); assertEquals(1, jobs.allPendingJobs.size)
        AppWatch.setPlan(app, AppWatch.plan(app).copy(mode = m)); assertEquals(m, AppWatch.plan(app).mode); assertEquals(0, jobs.allPendingJobs.size)
    }

    @Test fun `sem autorizacao nao inventa uso de dados`() {
        val ops = shadowOf(app.getSystemService(android.app.AppOpsManager::class.java)) // o simulador comeca autorizado
        fun set(mode: Int) = ops.setMode(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), app.packageName, mode)
        set(android.app.AppOpsManager.MODE_DEFAULT); assertNull(DataUsage(app).sentInBackground()); assertNull(AppAudit(app).topUploads())
        set(android.app.AppOpsManager.MODE_ALLOWED); assertNotNull(DataUsage(app).sentInBackground())
    }

    @Test fun `conversa usa ferramenta mascara dados e filtra a resposta`() {
        val sent = mutableListOf<String>(); val steps = mutableListOf<String>(); val said = mutableListOf<String>()
        val replies = ArrayDeque(listOf(
            listOf("""{"ferramenta":"detalhes_do_app","argumentos":{"nome":"Lanterna"}}""", """{"fim":true}"""),
            listOf("""{"texto":"}\nTire a Lanterna. "}""", """{"texto":"Ligue 0800 777 1234."}""", """{"fim":true}"""), listOf("""{"erro":"Fora do ar."}"""), listOf("""{"texto":"De nada!"}""", """{"fim":true}""")))
        val c = CloudChat({ m, on -> sent += m.toString(); replies.removeFirst().forEach { on(org.json.JSONObject(it)) } }, { n, a, q -> said += q; "$n ${a["nome"]}: perigosa, liga para (83) 99999-1234" })
        val r = c.ask("a lanterna é ruim? meu cpf é 123.456.789-09", "GUIA: x", { steps += it })
        assertEquals("Tire a Lanterna.", r.text); assertEquals(listOf("detalhes_do_app"), steps); assertTrue("123.456" in said[0])
        assertEquals(2, sent.size); assertTrue(sent.none { "123.456" in it || "99999" in it }); assertTrue("[CPF]" in sent[0] && "[telefone]" in sent[1])
        assertThrows(ChatLink.Refused::class.java) { c.ask("e agora?", "") }
        assertEquals("De nada!", c.ask("valeu", "").text); assertFalse("e agora?" in sent.last()) // a fala que falhou não fica no histórico
    }

    @Test fun `conversa so sai do celular depois do aceite`() {
        var hits = 0; val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/v1/conversa") { e -> hits++; val ok = e.requestHeaders.getFirst("X-Aparelho").length == 36; val b = (if (ok) "{\"fim\":true}\n" else "").toByteArray(); e.sendResponseHeaders(200, b.size.toLong()); e.responseBody.use { it.write(b) } }
        s.start()
        try {
            val l = ChatLink(app, "http://127.0.0.1:${s.address.port}"); val m = org.json.JSONArray(); var end = false
            assertThrows(ChatLink.Refused::class.java) { l.send(m) {} }; assertEquals(0, hits)
            l.enable(true); l.send(m) { end = it.has("fim") }; assertTrue(end); assertEquals(1, hits)
            l.enable(false); assertThrows(ChatLink.Refused::class.java) { l.send(m) {} }; assertEquals(1, hits)
            assertFalse(ChatLink(app, "").apply { enable(true) }.enabled)
        } finally { s.stop(0) }
    }

    @Test fun `ferramentas do celular combinam com a lista da IA`() {
        val specs = org.json.JSONArray(File("../core/src/main/resources/sentinela/chat-tools.json").readText())
        val t = PhoneTools(app, Guard.get(app)) { Protection(true, false) }; val names = List(specs.length()) { specs.getJSONObject(it).getString("name") }
        assertEquals(names.toSet(), CloudChat.STEPS.keys)
        for (n in names) { val r = t.run(n, mapOf("nome" to "Sentinela", "dias" to "7", "texto" to "oi", "link" to "itau-seguranca.com", "assunto" to "fiz um pix para golpista"), "oi"); assertTrue("$n: $r", r.length > 20 && "desconhecida" !in r) }
        assertEquals("Ferramenta desconhecida.", t.run("apagar_tudo", emptyMap(), ""))
        assertTrue("PERIGOSO" in t.run("analisar_link", mapOf("link" to "itau-seguranca.com/login"), ""))
        assertEquals("a b", with(PhoneTools) { "a\n\t b".safe() })
    }

    @Test fun `conversa online pede aceite e mostra o que verificou`() {
        var on = false
        compose.setContent { SentinelaTheme { androidx.compose.material3.Surface(color = Ink) { AssistantScreen(listOf(ChatItem("meu celular tá estranho", talk = "Achei a Lanterna Max.", steps = listOf("checar_apps", "estado_do_aparelho"))), {}, {}, ChatState(true, on), { on = it }) } } }
        compose.onNodeWithText("Verifiquei os apps instalados, bateria, memória e sistema. Escrito por IA, pode errar.").assertExists()
        compose.onNodeWithText("Abrir aba Apps").assertExists()
        compose.onNode(androidx.compose.ui.test.isToggleable()).performClick(); assertFalse(on)
        compose.onNodeWithText("Estados Unidos", substring = true).assertExists()
        compose.onNodeWithText("Aceitar e ligar").performClick(); assertTrue(on)
    }

    @Test fun `abrir golpe exige confirmar duas vezes`() {
        var opened = 0
        compose.setContent { SentinelaTheme { LinkWarning(Guard.urls.analyze("https://itau-seguranca.com/login"), {}, { opened++ }) } }
        shot("alerta-link")
        compose.onNodeWithText("Abrir mesmo assim").performClick()
        assertEquals(0, opened)
        compose.onNodeWithText("Tenho certeza, abrir mesmo assim").performClick()
        assertEquals(1, opened)
    }

    @Test fun `tela inicial`() {
        compose.setContent { SentinelaTheme { androidx.compose.material3.Surface(color = Ink) { HomeScreen(Protection(true, true), listOf(AlertRecord(1798200000000, "Mensagem (WhatsApp)", RiskLevel.DANGEROUS, listOf("NEW_NUMBER"), "Alguém diz ter trocado de número: é o início clássico do golpe do falso parente.")), {}, {}, {}, {}, {}, {}, {}) } } }
        shot("inicio")
    }

    @Test fun `tela de mensagem`() {
        compose.setContent { SentinelaTheme { androidx.compose.material3.Surface(color = Ink) { CheckScreen("Oi mãe, esse é meu número novo. Faz um pix de R$ 900 pra mim? Não conta pra ninguém") { MessageAnalyzer().analyze(it).verdict } } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Provável golpe").fetchSemanticsNodes().isNotEmpty() }
        shot("mensagem")
    }

    @Test fun `conversa mostra resposta fonte e relatorio`() {
        val a = Assistant(MessageAnalyzer()); val chat = mutableStateListOf<ChatItem>(); var shared = ""
        val facts = DeviceFacts(emptyList(), emptyMap(), true, true, emptyList(), 1, 2)
        compose.setContent { SentinelaTheme { androidx.compose.material3.Surface(color = Ink) { AssistantScreen(chat, { chat += ChatItem(it, a.draft(it, emptyList(), { facts })) }, { shared = it }) } } }
        compose.onNodeWithText("Fiz um Pix para um golpista").performClick()
        compose.onNodeWithText("Aja rápido", substring = true).assertExists()
        shot("assistente")
        compose.onNodeWithText("Escreva sua dúvida").performTextInput("relatório do mês")
        compose.onNodeWithContentDescription("Enviar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Compartilhar relatório").performClick()
        assertTrue(shared.startsWith("RELATÓRIO DE SEGURANÇA"))
    }

    @Test fun `sem a rede neural o app continua protegendo`() {
        assertNull(Guard.get(app).encoder.embed("teste")) // a biblioteca nativa de ARM não carrega no computador
        assertEquals(RiskLevel.DANGEROUS, Guard.get(app).messages.analyze("Oi mãe, esse é meu número novo. Faz um pix de R$ 900 pra mim? Não conta pra ninguém").verdict.level)
    }

    @Test fun `contador e historico para o relatorio`() {
        val log = AlertLog(app); repeat(3) { log.countCheck() }
        assertEquals(3, log.checks()[java.time.LocalDate.now()])
    }

    private fun shot(name: String) {
        val dir = File(System.getProperty("screenshots.dir") ?: return).apply { mkdirs() }
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
