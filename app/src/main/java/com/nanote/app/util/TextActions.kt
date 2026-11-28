package com.nanote.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.nanote.app.R
import java.net.URLEncoder

/** An AI assistant the user can route selected text to. */
data class AiAppInfo(
    val label: String,
    val pkg: String,
    /** Query deep link template; null = open the app with the text on the clipboard. */
    val queryLink: ((String) -> String)? = null
)

/** Registry of well-known Android AI assistants. */
object AiApps {
    val CHATGPT = AiAppInfo(
        "ChatGPT", "com.openai.chatgpt",
        queryLink = { q -> "https://chatgpt.com/?q=" + URLEncoder.encode(q, "UTF-8") }
    )
    val GEMINI = AiAppInfo("Gemini", "com.google.android.apps.bard")
    val COPILOT = AiAppInfo(
        "Copilot", "com.microsoft.copilot",
        queryLink = { q -> "https://copilot.microsoft.com/?q=" + URLEncoder.encode(q, "UTF-8") }
    )
    val PERPLEXITY = AiAppInfo(
        "Perplexity", "com.perplexity.ai.android",
        queryLink = { q -> "https://www.perplexity.ai/search?q=" + URLEncoder.encode(q, "UTF-8") }
    )
    val CLAUDE = AiAppInfo("Claude", "com.anthropic.claude")
    val DEEPSEEK = AiAppInfo("DeepSeek", "com.deepseek.chat")

    val KNOWN = listOf(CHATGPT, GEMINI, COPILOT, PERPLEXITY, CLAUDE, DEEPSEEK)

    fun byPackage(pkg: String): AiAppInfo? = KNOWN.firstOrNull { it.pkg == pkg }
}

/** Intents behind the text-selection action menu. */
object TextActions {

    fun copy(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Nanote", text))
        Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
    }

    fun share(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }

    /** Web search for the selected text. */
    fun search(context: Context, text: String) {
        val url = "https://www.google.com/search?q=" + URLEncoder.encode(text, "UTF-8")
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    /** Opens the device's translator app or falls back to Google Translate on the web. */
    fun translate(context: Context, text: String) {
        // 1) Try the Google Translate app's inline action.
        val appIntent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("https://translate.google.com/?sl=auto&op=translate&text=" +
                URLEncoder.encode(text, "UTF-8"))
            setPackage("com.google.android.apps.translate")
        }
        val webIntent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("https://translate.google.com/?sl=auto&op=translate&text=" +
                URLEncoder.encode(text, "UTF-8"))
        }
        val launched = runCatching {
            context.startActivity(appIntent)
            true
        }.getOrDefault(false)
        if (!launched) runCatching { context.startActivity(webIntent) }
    }

    /**
     * Sends the selected text to the user's chosen AI assistant. When the app
     * supports a query deep link, the question is pre-filled; otherwise the text
     * is copied and the app opens ready to paste.
     */
    fun askAi(context: Context, text: String, app: AiAppInfo) {
        val link = app.queryLink?.invoke(text)
        if (link != null) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).apply {
                setPackage(app.pkg)
            }
            val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
            if (ok) return
        }
        // Fallback: copy + launch the app's main screen.
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Nanote", text))
        val launched = runCatching {
            context.packageManager.getLaunchIntentForPackage(app.pkg)?.let {
                context.startActivity(it)
                true
            } ?: false
        }.getOrDefault(false)
        val msg = if (launched) context.getString(R.string.ask_ai_copied, app.label)
        else context.getString(R.string.ask_ai_not_installed, app.label)
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    }
}
