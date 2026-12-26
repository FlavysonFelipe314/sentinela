package dev.sentinela.app

import android.net.Uri
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import dev.sentinela.core.RiskLevel

/** Fica entre o toque no link e o navegador. Link sem sinais de risco passa direto, sem tela nenhuma. */
class LinkGuardActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data ?: return finish()
        OnlineLink.loadOnce(this)
        val result = Guard.urls.analyze(uri.toString())
        if (savedInstanceState == null) AlertLog(this).countCheck()
        if (result.verdict.level == RiskLevel.SAFE) return forward(uri)

        if (savedInstanceState == null) AlertLog(this).add("Link", result.verdict)
        SystemBarStyle.dark(Color.TRANSPARENT).let { enableEdgeToEdge(it, it) } // o app é sempre escuro
        setContent { SentinelaTheme { LinkWarning(result, onLeave = ::finish, onProceed = { forward(uri) }) } }
    }

    private fun forward(uri: Uri) {
        if (!BrowserForwarder(this).open(uri)) Toast.makeText(this, "Nenhum navegador encontrado para abrir o link.", Toast.LENGTH_LONG).show()
        finish()
    }
}
