package dev.sentinela.app

import dev.sentinela.core.assistant.ChatGuard
import dev.sentinela.core.assistant.Redactor
import org.json.JSONArray
import org.json.JSONObject

/**
 * A conversa com o LLM. Ele pede ferramentas, o celular executa e devolve o resultado, até sair a resposta.
 * O histórico fica só na memória do app: o servidor recebe tudo de novo a cada fala e não guarda nada.
 */
class CloudChat(private val send: (JSONArray, (JSONObject) -> Unit) -> Unit, private val tool: (String, Map<String, String>, String) -> String) {
    data class Reply(val text: String, val used: Set<String>)

    private val history = ArrayList<JSONObject>()

    /** [context] são blocos escritos pelo app (guia, análise). [onStep] recebe a ferramenta em uso; [onText], o texto já filtrado. */
    @Synchronized
    fun ask(question: String, context: String, onStep: (String) -> Unit = {}, onText: (String) -> Unit = {}): Reply {
        trim(); val start = history.size; val used = LinkedHashSet<String>()
        history += message("user", (context + "\nPESSOA: ").takeIf { context.isNotEmpty() }.orEmpty() + Redactor.mask(question.take(3_000)))
        try {
            repeat(ROUNDS) {
                val known = question + history.filter { it.getString("role") != "assistant" }.joinToString("\n") { it.getString("content") }
                val text = StringBuilder(); val calls = JSONArray(); var shown = ""; var done = false
                send(JSONArray(history)) { l ->
                    when {
                        l.has("erro") -> throw ChatLink.Refused(l.getString("erro"))
                        l.has("texto") -> { text.append(l.getString("texto")); val ready = ChatGuard.keep(ChatGuard.complete(tidy(text)), known); if (ready != shown && calls.length() == 0) { shown = ready; onText(ready) } }
                        l.has("ferramenta") -> calls.put(JSONObject().put("function", JSONObject().put("name", l.getString("ferramenta")).put("arguments", l.optJSONObject("argumentos") ?: JSONObject())))
                        l.has("fim") -> done = true
                    }
                }
                if (!done) throw ChatLink.Refused("A resposta foi interrompida.")
                history += message("assistant", text.toString()).apply { if (calls.length() > 0) put("tool_calls", calls) }
                if (calls.length() == 0) {
                    val final = ChatGuard.keep(tidy(text), known)
                    if (final.isEmpty()) throw ChatLink.Refused("A resposta da IA não passou no filtro de segurança.")
                    return Reply(final, used)
                }
                for (i in 0 until calls.length()) {
                    val f = calls.getJSONObject(i).getJSONObject("function"); val name = f.getString("name"); val a = f.getJSONObject("arguments")
                    onStep(name); used += name
                    val result = runCatching { tool(name, a.keys().asSequence().associateWith { a.optString(it) }, question) }.getOrDefault("Não consegui verificar isso agora.")
                    history += message("tool", Redactor.mask(result).take(4_000)).put("tool_name", name)
                }
            }
            throw ChatLink.Refused("A IA demorou demais para concluir.")
        } catch (e: Exception) { while (history.size > start) history.removeAt(history.lastIndex); throw e }
    }

    /** Descarta as falas mais antigas, sempre inteiras, para caber no limite do servidor. */
    private fun trim() {
        while (history.size > 30 || history.sumOf { it.toString().length } > 24_000) { history.removeAt(0); while (history.isNotEmpty() && history[0].getString("role") != "user") history.removeAt(0) }
    }

    /** O modelo às vezes deixa uma chave solta depois de usar ferramentas. */
    private fun tidy(t: CharSequence) = t.toString().trimStart('{', '}', ' ', '\n')

    private fun message(role: String, text: String) = JSONObject().put("role", role).put("content", text)

    companion object {
        const val ROUNDS = 5
        /** O que aparece na tela enquanto a ferramenta roda e depois, na linha "o que verifiquei". */
        val STEPS = mapOf(
            "checar_apps" to "os apps instalados", "detalhes_do_app" to "as permissões do app", "apps_recentes" to "as instalações recentes", "acessos_especiais" to "quem lê a tela e as notificações",
            "ver_envio_de_dados" to "o envio de dados", "estado_do_aparelho" to "bateria, memória e sistema", "ver_alertas" to "os alertas", "ver_protecao" to "as proteções",
            "analisar_mensagem" to "a mensagem", "analisar_link" to "o link", "buscar_guia" to "os guias de segurança",
        )
    }
}
