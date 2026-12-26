package dev.sentinela.app

import android.content.Context
import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Leva a conversa ao servidor do Sentinela. Só funciona depois que a pessoa aceita, e só envia o que [CloudChat] já mascarou. */
class ChatLink(context: Context, private val server: String = BuildConfig.SERVIDOR) {
    class Refused(message: String) : IOException(message)

    private val prefs = context.getSharedPreferences("chat", Context.MODE_PRIVATE)
    val available get() = server.isNotEmpty()
    val enabled get() = available && prefs.getBoolean("aceito", false)

    /** Ao desligar, o número deste aparelho é esquecido. Ele é sorteado e só serve para o limite diário de mensagens. */
    fun enable(on: Boolean) { prefs.edit().clear().apply(); if (on) prefs.edit().putBoolean("aceito", true).putString("aparelho", UUID.randomUUID().toString()).apply() }

    /** Envia a conversa e entrega cada linha da resposta em [onLine]. Bloqueia: chamar fora da thread principal. */
    fun send(messages: JSONArray, onLine: (JSONObject) -> Unit) {
        if (!enabled) throw Refused("A conversa online está desligada.")
        val c = URL("$server/v1/conversa").openConnection() as HttpURLConnection
        try {
            c.apply { connectTimeout = 10_000; readTimeout = 70_000; doOutput = true; instanceFollowRedirects = false; setRequestProperty("Content-Type", "application/json"); setRequestProperty("User-Agent", "Sentinela"); setRequestProperty("X-Aparelho", prefs.getString("aparelho", "")) }
            c.outputStream.use { it.write(JSONObject().put("mensagens", messages).toString().toByteArray()) }
            if (c.responseCode != 200) throw Refused(runCatching { JSONObject(c.errorStream.reader().use { it.readText() }).getString("erro") }.getOrDefault("A IA está indisponível agora."))
            var read = 0
            c.inputStream.bufferedReader().useLines { lines -> for (l in lines) { read += l.length; if (read > 200_000) throw IOException("resposta grande demais"); if (l.isNotBlank()) onLine(JSONObject(l)) } }
        } catch (e: Refused) { throw e } catch (e: Exception) { Log.w("Sentinela", "Conversa online falhou: ${e.javaClass.simpleName}"); throw Refused("Não consegui falar com a IA. Confira a internet.") } finally { c.disconnect() }
    }
}
