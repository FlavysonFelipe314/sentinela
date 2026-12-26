package dev.sentinela.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.sentinela.core.apps.ScanPlan
import dev.sentinela.core.QrAnalyzer
import dev.sentinela.core.QrContent
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.UrlAnalyzer
import dev.sentinela.core.Verdict
import dev.sentinela.core.assistant.AlertRecord
import dev.sentinela.core.assistant.Draft
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun VerdictCard(v: Verdict, subject: String? = null, modifier: Modifier = Modifier, title: String = v.level.title) = Panel(modifier, v.level.color.copy(alpha = 0.35f)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(if (v.level == RiskLevel.SAFE) R.drawable.ic_shield else R.drawable.ic_shield_alert, v.level.color); Spacer(Modifier.width(14.dp))
        Column { Text(title, color = v.level.color, style = MaterialTheme.typography.titleLarge); if (subject != null) Text(subject, style = MaterialTheme.typography.bodyMedium, color = Mist) }
    }
    Spacer(Modifier.height(14.dp))
    if (v.reasons.isEmpty()) Text("Nenhum padrão de golpe conhecido foi encontrado. Mesmo assim, confira antes de pagar ou informar dados.", color = Mist)
    Reasons(v)
}

@Composable
private fun Reasons(v: Verdict) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    v.reasons.forEach { r -> Row { Box(Modifier.padding(top = 9.dp).size(6.dp).background(v.level.color, CircleShape)); Spacer(Modifier.width(12.dp)); Text(r.message) } }
}

@Composable
fun LinkWarning(result: UrlAnalyzer.Result, onLeave: () -> Unit, onProceed: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().aurora(result.verdict.level.color).safeDrawingPadding().padding(24.dp)) {
        CompositionLocalProvider(LocalContentColor provides Snow) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                ShieldRing(listOf(true), result.verdict.level.color, Modifier.size(180.dp), alert = true)
                Text("O Sentinela segurou este link", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                VerdictCard(result.verdict, result.host.ifEmpty { result.url.take(120) }, Modifier.appear(1))
            }
            Spacer(Modifier.height(16.dp))
            Button(onLeave, Modifier.fillMaxWidth().height(56.dp)) { Text("Não abrir") }
            TextButton({ if (confirming || result.verdict.level == RiskLevel.SUSPICIOUS) onProceed() else confirming = true }, Modifier.fillMaxWidth()) {
                Text(if (confirming) "Tenho certeza, abrir mesmo assim" else "Abrir mesmo assim", color = Mist)
            }
        }
    }
}

/** [apps]: verificação automática de apps ligada. */
data class Protection(val links: Boolean, val messages: Boolean, val apps: Boolean = true)

@Composable
fun HomeScreen(p: Protection, log: List<AlertRecord>, onScan: () -> Unit, onAssistant: () -> Unit, onCheck: () -> Unit, onAudit: () -> Unit, onLinks: () -> Unit, onMessages: () -> Unit, onClear: () -> Unit, online: OnlineState = OnlineState(), onOnline: (Boolean) -> Unit = {}, checks: Int = 0, apps: Int = 0, dangers: Int = 0, scanning: Boolean = false) {
    val guards = listOf(p.links, p.messages, p.apps); val missing = guards.count { !it }; val color = when { dangers > 0 -> RiskLevel.DANGEROUS.color; missing > 0 -> RiskLevel.SUSPICIOUS.color; else -> Mint }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ShieldRing(guards, color, Modifier.size(220.dp), if (scanning) 0f else null, alert = missing > 0 || dangers > 0)
                Text(when { scanning -> "Analisando seus apps"; dangers > 0 -> dangerTitle(dangers); missing == 0 -> "Guardas ativas"; else -> "Proteção incompleta" }, style = MaterialTheme.typography.headlineMedium)
                if (scanning) Text("Leva alguns segundos", color = Mist) else if (dangers > 0) { Spacer(Modifier.height(10.dp)); Button(onAudit, Modifier.height(48.dp), colors = ButtonDefaults.buttonColors(color, Ink)) { Text("Ver e remover") } }
                else Text(when (missing) { 0 -> "Links, mensagens e apps sob vigilância"; 1 -> "Falta ativar 1 guarda"; else -> "Faltam ativar $missing guardas" }, color = Mist)
                Spacer(Modifier.height(12.dp)); Pill("Tudo é verificado aqui no celular", Sky)
            }
        }
        item {
            Row(Modifier.appear(1).padding(top = 8.dp), Arrangement.spacedBy(12.dp)) { Action(R.drawable.ic_qr, "Ler QR code", "Links e Pix", Mint, onScan); Action(R.drawable.ic_chat, "Colar mensagem", "É golpe ou não?", Sky, onCheck) }
        }
        item {
            Row(Modifier.appear(2), Arrangement.spacedBy(12.dp)) { Action(R.drawable.ic_apps, "Verificar apps", "Vírus e espiões", Color(0xFFFBBF24), onAudit); Action(R.drawable.ic_spark, "Falar com a IA", "Tire dúvidas", Color(0xFFC4A1FF), onAssistant) }
        }
        item { Row(Modifier.appear(3), Arrangement.spacedBy(12.dp)) { Stat(checks, "verificações", "em 7 dias"); Stat(log.count { it.time > System.currentTimeMillis() - 7 * 86_400_000L }, "alertas", "em 7 dias"); Stat(apps, "apps", "analisados") } }
        item { SectionTitle("Suas guardas") }
        item {
            Panel(Modifier.appear(4), padding = 8.dp) {
                Guard(R.drawable.ic_link, "Links", if (p.links) "Checa todo link que você toca" else "Toque para checar links antes de abrir", p.links, onLinks)
                Guard(R.drawable.ic_chat, "Mensagens", if (p.messages) "Procura golpes nas notificações" else "Toque para detectar golpes nas notificações", p.messages, onMessages)
                Guard(R.drawable.ic_apps, "Apps", if (p.apps) "Analisa apps novos e instalados" else "Verificação automática desligada", p.apps, onAudit)
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(R.drawable.ic_cloud, if (online.enabled) Mint else Mist); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Proteção online", style = MaterialTheme.typography.titleMedium)
                        Text(when {
                            !online.enabled -> "Desligada. Ligue para baixar a lista de golpes recentes."
                            online.listTime > 0 -> "${online.sites / 1000} mil golpes recentes, de ${DateFormat.getDateInstance(DateFormat.SHORT).format(Date(online.listTime))}"
                            online.error != null -> "${online.error} Continuo usando a lista que veio no app."
                            else -> "Baixando a lista de sites de golpe…"
                        }, style = MaterialTheme.typography.bodyMedium, color = Mist)
                    }
                    Spacer(Modifier.width(8.dp)); Switch(online.enabled, onOnline)
                }
            }
        }
        if (log.isNotEmpty()) {
            item { SectionTitle("Alertas recentes") { TextButton(onClear) { Text("Limpar") } } }
            items(log.take(20)) { e ->
                Panel(padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { Pill(e.kind, e.level.color) }; Spacer(Modifier.width(10.dp)); Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.time)), style = MaterialTheme.typography.labelMedium, color = Mist) }
                    Spacer(Modifier.height(10.dp)); Text(e.reason, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun RowScope.Action(icon: Int, title: String, body: String, tint: Color, onClick: () -> Unit) = Panel(Modifier.weight(1f).press(onClick), padding = 16.dp) {
    IconBadge(icon, tint); Spacer(Modifier.height(14.dp)); Text(title, style = MaterialTheme.typography.titleMedium); Text(body, style = MaterialTheme.typography.bodyMedium, color = Mist)
}

@Composable
private fun RowScope.Stat(n: Int, what: String, period: String) = Panel(Modifier.weight(1f), padding = 14.dp) {
    val shown by animateIntAsState(n, tween(900), label = "contagem")
    Text("$shown", style = MaterialTheme.typography.headlineSmall); Text(what, style = MaterialTheme.typography.labelMedium); Text(period, style = MaterialTheme.typography.labelMedium, color = Mist)
}

@Composable
private fun Guard(icon: Int, title: String, body: String, on: Boolean, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().press(onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
    IconBadge(icon, if (on) Mint else RiskLevel.SUSPICIOUS.color); Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(body, style = MaterialTheme.typography.bodyMedium, color = Mist) }
    Spacer(Modifier.width(8.dp)); Pill(if (on) "Ativa" else "Ativar", if (on) Mint else RiskLevel.SUSPICIOUS.color)
}

@Composable
fun CheckScreen(initial: String, onBack: (() -> Unit)? = null, analyze: (String) -> Verdict) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    val verdict by produceState<Verdict?>(null, text) {
        value = null
        if (text.isBlank()) return@produceState
        delay(300)
        value = withContext(Dispatchers.Default) { analyze(text) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackHeader("É golpe?", onBack)
        Text("Cole a mensagem ou o link que você recebeu. A análise acontece aqui no celular.", color = Mist)
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text("Ex.: \"Mãe, troquei de número…\"") }, minLines = 5, shape = RoundedCornerShape(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton({ clipboard.getText()?.text?.let { text = it } }) { Text("Colar") }
            if (text.isNotEmpty()) TextButton({ text = "" }) { Text("Apagar") }
        }
        verdict?.let { VerdictCard(it, modifier = Modifier.appear(0)) } ?: if (text.isNotBlank()) Dots() else Unit
    }
}

/**
 * [answer] é a resposta do código: relatório, ou guia quando não há conversa online. [talk] é a da IA, com as ferramentas
 * que ela usou em [steps]. [level] é o veredito do celular para uma mensagem colada: a IA explica, mas não decide.
 */
data class ChatItem(val question: String, val answer: Draft? = null, val talk: String? = null, val steps: List<String> = emptyList(), val writing: Boolean = false, val note: String? = null, val level: RiskLevel? = null)

/** [available] é falso quando o app foi montado sem servidor. */
data class ChatState(val available: Boolean, val on: Boolean)

@Composable
fun AssistantScreen(items: List<ChatItem>, onAsk: (String) -> Unit, onShare: (String) -> Unit, state: ChatState = ChatState(false, false), onOnline: (Boolean) -> Unit = {}, onApps: () -> Unit = {}) {
    var text by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    val busy = items.lastOrNull()?.let { it.writing } == true
    LaunchedEffect(items.size, busy) { if (items.isNotEmpty()) list.animateScrollToItem(items.size) }
    fun send(q: String) { if (q.isNotBlank() && !busy) { onAsk(q.trim()); text = "" } }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Assistente", style = MaterialTheme.typography.headlineSmall)
                    Text("Conte o que aconteceu, cole uma mensagem suspeita ou peça para investigar o celular.", color = Mist)
                    if (state.available) OnlineChatCard(state.on, onOnline)
                    if (items.isEmpty()) SUGGESTIONS.forEachIndexed { n, (icon, s) -> Panel(Modifier.appear(n + 1).press { send(s) }, padding = 14.dp) { Row(verticalAlignment = Alignment.CenterVertically) { IconBadge(icon, Sky, 36.dp); Spacer(Modifier.width(12.dp)); Text(s, style = MaterialTheme.typography.titleMedium) } } }
                }
            }
            items(items) { i -> Turn(i, ::send, onShare, onApps) }
        }
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Escreva sua dúvida") }, maxLines = 4, shape = RoundedCornerShape(28.dp))
            Spacer(Modifier.width(10.dp))
            FilledIconButton({ send(text) }, Modifier.size(52.dp), enabled = text.isNotBlank() && !busy) { Icon(painterResource(R.drawable.ic_send), "Enviar", Modifier.size(22.dp)) }
        }
    }
}

@Composable
private fun Turn(i: ChatItem, send: (String) -> Unit, onShare: (String) -> Unit, onApps: () -> Unit) = Column(Modifier.fillMaxWidth().appear(0), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(i.question.take(600), Modifier.align(Alignment.End).widthIn(max = 300.dp).clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 16.dp, vertical = 12.dp), MaterialTheme.colorScheme.onPrimaryContainer)
    val small = MaterialTheme.typography.labelMedium
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        (i.level ?: i.answer?.level)?.takeIf { it != RiskLevel.SAFE }?.let { Pill(it.title, it.color) }
        val looked = i.steps.mapNotNull(CloudChat.STEPS::get).distinct()
        if (i.talk != null) SelectionContainer { Text(i.talk, Modifier.widthIn(max = 340.dp)) }
        if (i.writing) { Dots(); if (i.talk == null && looked.isNotEmpty()) Text("Verificando ${looked.last()}…", style = small, color = Mist) }
        else if (i.talk != null) {
            Text((if (looked.isEmpty()) "" else "Verifiquei ${looked.joinToString()}. ") + "Escrito por IA, pode errar.", style = small, color = Mist)
            if ("checar_apps" in i.steps || "detalhes_do_app" in i.steps) OutlinedButton(onApps) { Text("Abrir aba Apps") }
        }
        i.note?.let { Text(it, style = small, color = RiskLevel.SUSPICIOUS.color) }
        i.answer?.let { a ->
            SelectionContainer { Text(a.text) }
            if (a.sources.isNotEmpty()) Text("Fonte: ${a.sources.joinToString()}", style = small, color = Mist)
            if (a.related.isNotEmpty()) { Text("Era sobre outra coisa?", style = MaterialTheme.typography.labelLarge); a.related.forEach { g -> OutlinedButton({ send(g.title) }) { Text(g.title) } } }
            if (a.text.startsWith("RELATÓRIO")) OutlinedButton({ onShare(a.text) }) { Text("Compartilhar relatório") }
        }
    }
}

@Composable
private fun OnlineChatCard(on: Boolean, onChange: (Boolean) -> Unit) = Panel(padding = 16.dp) {
    var ask by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(R.drawable.ic_spark, Color(0xFFC4A1FF), 36.dp); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text("Conversa com IA", style = MaterialTheme.typography.titleMedium); Text(if (on) "Ligada, pela internet" else "Desligada: respondo só com guias", style = MaterialTheme.typography.bodySmall, color = Mist) }
        Switch(on, { if (it) ask = true else onChange(false) })
    }
    if (ask) AlertDialog({ ask = false }, title = { Text("Conversar pela internet?") }, confirmButton = { Button({ ask = false; onChange(true) }) { Text("Aceitar e ligar") } }, dismissButton = { TextButton({ ask = false }) { Text("Agora não") } }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("O que você escrever aqui vai para o servidor do Sentinela e para o Ollama, empresa que roda a IA, principalmente nos Estados Unidos. No caminho passa pelo Cloudflare, que protege o servidor.")
            Text("Se a conversa pedir, a IA consulta este celular: apps instalados e suas permissões, alertas, bateria e memória. O resultado vai junto. Ela só consulta, não muda nada.")
            Text("CPF, telefone, cartão, e-mail e códigos são escondidos antes de sair. Nomes e o resto do texto não são.")
            Text("O servidor do Sentinela não guarda a conversa, e o Ollama declara que também não guarda nem treina com ela.")
            Text("Você pode desligar quando quiser.", color = Mist)
        }
    })
}

private val SUGGESTIONS = listOf(R.drawable.ic_shield_alert to "Fiz um Pix para um golpista", R.drawable.ic_link to "Cliquei em um link suspeito", R.drawable.ic_apps to "Tem algum app malicioso no meu celular?", R.drawable.ic_spark to "Relatório da semana")

@Composable
fun QrResult(r: QrAnalyzer.Result, raw: String, onOpen: (String) -> Unit, onCopy: (String) -> Unit, onAgain: () -> Unit) {
    val subject = when (val c = r.content) {
        is QrContent.Link -> "Link para ${c.result.host.ifEmpty { raw.take(120) }}"
        is QrContent.Pix -> "Pix para ${c.name.ifEmpty { "recebedor não informado" }}" + (c.amount?.let { "\nValor: R$ $it" } ?: "\nValor: você digita no banco") + (c.city.takeIf { it.isNotEmpty() }?.let { "\nCidade: $it" } ?: "") + "\nConfira se o nome é de quem você quer pagar."
        is QrContent.Wifi -> "Rede Wi-Fi ${c.ssid}"
        is QrContent.Text -> c.text.take(300)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        ShieldRing(listOf(true), r.verdict.level.color, Modifier.size(170.dp), alert = r.verdict.level != RiskLevel.SAFE)
        Text("Resultado do QR code", style = MaterialTheme.typography.headlineSmall)
        VerdictCard(r.verdict, subject, Modifier.appear(1))
        val web = (r.content as? QrContent.Link)?.result?.host?.isNotEmpty() == true
        if (r.verdict.level != RiskLevel.DANGEROUS) {
            if (web) Button({ onOpen(raw) }, Modifier.fillMaxWidth().height(56.dp)) { Text("Abrir no navegador") }
            if (r.content is QrContent.Pix) Button({ onCopy(raw) }, Modifier.fillMaxWidth().height(56.dp)) { Text("Copiar código Pix") }
        }
        TextButton(onAgain) { Text("Voltar ao início") }
    }
}

@Composable
fun AuditScreen(findings: List<AppAudit.Finding>?, storage: AppAudit.Storage, onUninstall: (String) -> Unit, onAccessibility: () -> Unit, onClean: () -> Unit, selfTest: String?, onSelfTest: () -> Unit, uploads: List<String>? = null, onUsageAccess: () -> Unit = {},
    progress: AppAudit.Progress = AppAudit.Progress(), last: Pair<Long, Int>? = null, plan: ScanPlan = ScanPlan(), onPlan: (ScanPlan) -> Unit = {}, onScan: () -> Unit = {}) {
    val danger = findings?.count { it.verdict.level == RiskLevel.DANGEROUS } ?: 0
    val level = when { danger > 0 -> RiskLevel.DANGEROUS; !findings.isNullOrEmpty() -> RiskLevel.SUSPICIOUS; else -> RiskLevel.SAFE }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                ShieldRing(listOf(true), level.color, Modifier.size(190.dp), if (findings == null) progress.done / progress.total.coerceAtLeast(1).toFloat() else null, level != RiskLevel.SAFE)
                Text(when { findings == null -> "Analisando os apps"; danger > 0 -> dangerTitle(danger); findings.isNotEmpty() -> "Confira ${findings.size} ${if (findings.size == 1) "app" else "apps"}"; else -> "Nenhum app suspeito" }, style = MaterialTheme.typography.headlineMedium)
                Text(if (findings == null) { if (progress.total == 0) "Montando a lista de apps" else "${progress.done} de ${progress.total}: lendo ${progress.app}" } else "${last?.second ?: 0} apps analisados" + (last?.let { ", " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.first)) } ?: ""), color = Mist)
                Spacer(Modifier.height(6.dp)); Button(onScan, Modifier.height(52.dp), enabled = findings != null) { Text("Verificar agora") }
            }
        }
        if (!findings.isNullOrEmpty()) { item { SectionTitle("Para você decidir") }; items(findings, { it.packageName }) { f -> FindingCard(f, onUninstall, onAccessibility) } }
        item { SectionTitle("Verificação automática") }
        item { PlanCard(plan, onPlan) }
        item { SectionTitle("Aparelho") }
        item {
            Panel {
                Text("${gb(storage.freeBytes)} livres de ${gb(storage.totalBytes)}", style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(12.dp))
                LinearProgressIndicator({ 1f - storage.freeBytes.toFloat() / storage.totalBytes.coerceAtLeast(1) }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), trackColor = Hairline, drawStopIndicator = {}, gapSize = 0.dp)
                Spacer(Modifier.height(14.dp)); FilledTonalButton(onClean) { Text("Liberar espaço") }
            }
        }
        item {
            Panel {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dados enviados fora da tela", style = MaterialTheme.typography.titleMedium)
                    if (uploads == null) { Text("Autorize o acesso ao uso para ver quais apps mais enviam dados sem você usar. O conteúdo e o destino não são visíveis.", color = Mist); FilledTonalButton(onUsageAccess) { Text("Autorizar") } }
                    else { Text("Últimos 7 dias. Enviar bastante é normal em backup e mensagens; estranhe se for um app que você não usa.", color = Mist); uploads.ifEmpty { listOf("Nenhum app enviou uma quantidade relevante.") }.forEach { Text(it) } }
                }
            }
        }
        item { TextButton(onSelfTest) { Text("Testar a IA neste aparelho") }; selfTest?.let { Text(it, color = Mist) } }
    }
}

@Composable
private fun FindingCard(f: AppAudit.Finding, onUninstall: (String) -> Unit, onAccessibility: () -> Unit) {
    var open by rememberSaveable(f.packageName) { mutableStateOf(false) }; val c = f.verdict.level.color
    Panel(Modifier.press { open = !open }.animateContentSize(), c.copy(alpha = 0.3f), 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(R.drawable.ic_shield_alert, c); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) { Text(f.label, style = MaterialTheme.typography.titleMedium); if (!open) Text(f.verdict.reasons.first().message, style = MaterialTheme.typography.bodyMedium, color = Mist, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            Spacer(Modifier.width(8.dp)); Pill(if (f.verdict.level == RiskLevel.DANGEROUS) "Perigoso" else "Confira", c)
        }
        if (open) {
            Spacer(Modifier.height(14.dp)); Reasons(f.verdict); Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ onUninstall(f.packageName) }, colors = ButtonDefaults.buttonColors(c, Ink)) { Text("Desinstalar") }
                if (f.verdict.reasons.any { it.code == "ACCESSIBILITY" }) TextButton(onAccessibility) { Text("Rever acessibilidade") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanCard(plan: ScanPlan, onPlan: (ScanPlan) -> Unit) = Panel(Modifier.animateContentSize()) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ScanPlan.Mode.entries.forEach { m -> FilterChip(plan.mode == m, { onPlan(plan.copy(mode = m)) }, { Text(m.label) }, shape = CircleShape) } }
    AnimatedVisibility(plan.mode == ScanPlan.Mode.PERIODS) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ScanPlan.Period.entries.forEach { p -> FilterChip(p in plan.periods, { (if (p in plan.periods) plan.periods - p else plan.periods + p).let { if (it.isNotEmpty()) onPlan(plan.copy(periods = it)) } }, { Text(p.label) }, shape = CircleShape) } }
    }
    Spacer(Modifier.height(6.dp))
    Text(when (plan.mode) {
        ScanPlan.Mode.ALWAYS -> "Cada app novo é analisado, e todos são verificados a cada 15 minutos, o mínimo que o Android permite."
        ScanPlan.Mode.PERIODS -> "Cada app novo é analisado, e todos são verificados uma vez em cada período escolhido."
        ScanPlan.Mode.MANUAL -> "Nada é verificado sozinho, nem apps novos."
    }, color = Mist)
}

private fun dangerTitle(n: Int) = if (n == 1) "1 app perigoso" else "$n apps perigosos"

private fun gb(b: Long) = "%.1f GB".format(b / 1e9)
