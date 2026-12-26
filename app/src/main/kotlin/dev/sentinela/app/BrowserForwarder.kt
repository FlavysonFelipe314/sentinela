package dev.sentinela.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.edit

/** Entrega o link já verificado ao navegador de verdade. */
class BrowserForwarder(private val context: Context) {
    data class Browser(val component: ComponentName, val label: String)

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun browsers(): List<Browser> {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        return pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != context.packageName && it.activityInfo.exported }
            .distinctBy { it.activityInfo.packageName }
            .map { Browser(ComponentName(it.activityInfo.packageName, it.activityInfo.name), it.loadLabel(pm).toString()) }
    }

    fun selected(): Browser? = browsers().let { all ->
        all.find { it.component.packageName == prefs.getString("browser", null) }
            ?: all.minByOrNull { b -> PREFERRED.indexOf(b.component.packageName).let { if (it < 0) PREFERRED.size else it } }
    }

    fun select(b: Browser) = prefs.edit { putString("browser", b.component.packageName) }

    /** Monta um intent novo: nada do intent original (extras, flags) é repassado. */
    fun open(uri: Uri): Boolean {
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return false
        val target = selected() ?: return false
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE).setComponent(target.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
    }

    private companion object {
        val PREFERRED = listOf("com.android.chrome", "org.mozilla.firefox", "com.sec.android.app.sbrowser", "com.brave.browser", "com.microsoft.emmx", "com.opera.browser")
    }
}
