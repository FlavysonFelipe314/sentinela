package dev.sentinela.core.apps

import dev.sentinela.core.Reason
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.Verdict
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Modelo linear treinado em ml/src/train_apps.py: um peso por sinal. Positivo tende a malicioso. */
class AppModel(input: DataInputStream) {
    private val base = input.readFloat()

    /** Cortes com 0,5% e 0,1% de alarme falso em apps de 2022 a 2025. */
    val likely = input.readFloat(); val veryLikely = input.readFloat()
    private val weights = HashMap<String, Float>().apply { repeat(input.readInt()) { put(String(ByteArray(input.readUnsignedShort()).also(input::readFully)), input.readFloat()) } }
    val hosts = weights.keys.filter { it.startsWith("URLDomainList_") }.map { it.substringAfter('_') }.toSet()

    fun score(tokens: Collection<String>): Float = tokens.fold(base) { s, t -> s + (weights[t] ?: 0f) }
}

/** Analisa o arquivo de um app: impressão digital conhecida, IA sobre o conteúdo e capacidades perigosas combinadas. */
class AppAnalyzer {
    val model = DataInputStream(open("app_model.bin").buffered()).use(::AppModel)
    private val known = ByteBuffer.wrap(open("app_hashes.bin").use { it.readBytes() }).let { b -> LongArray(b.remaining() / 8) { b.getLong() }.also { it.sort() } }
    private val reader = ApkReader(model.hosts)

    fun read(apk: File) = reader.read(apk)

    fun analyze(apk: File, fromStore: Boolean): List<Reason> = reasons(read(apk), fromStore) +
        listOfNotNull(Reason("KNOWN_FILE", 0.95, "O arquivo é idêntico ao de um app espião conhecido.").takeIf { isKnown(apk) })

    fun isKnown(apk: File): Boolean {
        val d = MessageDigest.getInstance("SHA-256")
        apk.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return known.binarySearch(ByteBuffer.wrap(d.digest()).getLong()) >= 0
    }

    fun reasons(f: ApkFacts, fromStore: Boolean): List<Reason> = buildList {
        fun can(p: String) = "android.permission.$p" in f.permissions
        if (Hint.MINER in f.hints) add(Reason("MINER", 0.75, "Tem código de mineração de criptomoeda: gasta sua bateria para dar dinheiro a outra pessoa."))
        // A loja já analisa os apps e pede permissões parecidas para usos legítimos: ali só valem as provas diretas.
        if (fromStore) return@buildList
        val score = model.score(f.tokens)
        if (score > model.veryLikely) add(Reason("APP_AI", 0.65, "A IA achou este app muito parecido com vírus conhecidos."))
        else if (score > model.likely) add(Reason("APP_AI", 0.45, "A IA achou este app parecido com vírus conhecidos."))
        val boot = can("RECEIVE_BOOT_COMPLETED")
        val senses = listOfNotNull("ouvir o microfone".takeIf { can("RECORD_AUDIO") }, "usar a câmera".takeIf { can("CAMERA") }, "ver onde você está".takeIf { can("ACCESS_FINE_LOCATION") || can("ACCESS_BACKGROUND_LOCATION") },
            "ler SMS".takeIf { can("READ_SMS") || can("RECEIVE_SMS") }, "ver suas ligações".takeIf { can("READ_CALL_LOG") || can("PROCESS_OUTGOING_CALLS") }, "ver seus contatos".takeIf { can("READ_CONTACTS") })
        if (senses.size >= 4 && boot && can("INTERNET")) add(Reason("SPY_PROFILE", 0.5, "Tem perfil de espião: pode ${senses.joinToString()} e enviar pela internet."))
        if (can("SYSTEM_ALERT_WINDOW")) {
            add(Reason("OVERLAY", 0.2, "Pode desenhar por cima de outros apps, como o do banco."))
            if (boot && Hint.ADS in f.hints) add(Reason("ADS", 0.35, "Pode abrir anúncios sozinho, por cima de qualquer tela."))
        }
        if (can("BIND_ACCESSIBILITY_SERVICE")) add(Reason("WANTS_ACCESSIBILITY", 0.25, "Pede acessibilidade, que permite ler a tela e tocar por você."))
        if (can("READ_SMS") || can("RECEIVE_SMS")) add(Reason("SMS", 0.3, "Pode ler seus SMS, inclusive códigos de banco."))
        if (can("SEND_SMS")) add(Reason("SEND_SMS", 0.25, "Pode enviar SMS, o que pode gerar cobrança."))
        if (can("REQUEST_INSTALL_PACKAGES")) add(if (Hint.LOADER in f.hints) Reason("DROPPER", 0.4, "Pode baixar código escondido e instalar outros apps.") else Reason("INSTALLER", 0.15, "Pode pedir para instalar outros apps."))
    }

    companion object {
        /** Provas, e não só capacidades: sem uma delas o app pode ser suspeito, mas nunca é chamado de perigoso. */
        private val PROOF = setOf("KNOWN_SPY", "KNOWN_FILE", "MINER", "APP_AI", "ACCESSIBILITY", "HIDDEN", "DISGUISED", "ADMIN", "NOTIFICATIONS", "UPLOAD", "BUSY")

        fun verdict(reasons: List<Reason>): Verdict = Verdict.of(reasons).let { v ->
            if (v.level == RiskLevel.DANGEROUS && reasons.none { it.code in PROOF }) v.copy(score = 0.69, level = RiskLevel.SUSPICIOUS) else v
        }

        const val SIDELOADED = 0.15
        val shared by lazy { AppAnalyzer() }
        private fun open(name: String) = checkNotNull(AppAnalyzer::class.java.getResourceAsStream("/sentinela/$name")) { "Recurso ausente: $name" }
    }
}
