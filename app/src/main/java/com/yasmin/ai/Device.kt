package com.yasmin.ai

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class YasminService : AccessibilityService() {
    companion object { var inst: YasminService? = null }
    override fun onServiceConnected() { inst = this }
    override fun onUnbind(i: Intent?): Boolean { inst = null; return super.onUnbind(i) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun clickText(t: String): Boolean {
        val nodes = rootInActiveWindow?.findAccessibilityNodeInfosByText(t) ?: return false
        for (n in nodes) {
            var c: AccessibilityNodeInfo? = n
            while (c != null && !c.isClickable) c = c.parent
            if (c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        }
        return false
    }
    private fun findScrollable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isScrollable) return n
        for (i in 0 until n.childCount) findScrollable(n.getChild(i))?.let { return it }
        return null
    }
    fun scroll(down: Boolean): Boolean = findScrollable(rootInActiveWindow)?.performAction(
        if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true
    fun typeText(t: String): Boolean {
        val f = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t) }
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }
}

/** text = immediate reply; confirm = ask first, then run; async = run in background (network) and speak the result. */
class Reply(val text: String, val confirm: (() -> String)? = null, val async: (suspend () -> String)? = null)

object Commands {
    private const val NEED = "Please enable Yasmin in Accessibility settings first (Device tab)."
    private val svc get() = YasminService.inst
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    /** Returns null when the text isn't a local command (it then goes to Gemini). */
    fun handle(b: Brain, raw: String, depth: Int = 0): Reply? {
        val c = b.ctx
        val r = raw.trim().trimEnd('.', '!', '?')
        val t = r.lowercase()

        b.customs[t]?.let { act ->
            if (depth < 1) return handle(b, act, depth + 1) ?: Reply("", async = { Gemini.ask(b.key, b.model, act) })
        }
        rx("^(?:open|launch)\\s+(.+)").find(r)?.let { return Reply(openApp(c, it.groupValues[1].lowercase())) }
        when (t) {
            "pause", "pause music", "stop music" -> return Reply(media(c, KeyEvent.KEYCODE_MEDIA_PAUSE, "Paused."))
            "resume", "play", "resume music", "play music" -> return Reply(media(c, KeyEvent.KEYCODE_MEDIA_PLAY, "Playing."))
            "next", "skip", "next song", "skip song" -> return Reply(media(c, KeyEvent.KEYCODE_MEDIA_NEXT, "Next track."))
            "previous", "previous song" -> return Reply(media(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous track."))
            "go back", "back" -> return Reply(global(AccessibilityService.GLOBAL_ACTION_BACK, "Going back."))
            "go home", "home" -> return Reply(global(AccessibilityService.GLOBAL_ACTION_HOME, "Going home."))
            "recent apps", "recents" -> return Reply(global(AccessibilityService.GLOBAL_ACTION_RECENTS, "Opening recents."))
            "scroll down" -> return Reply(svc?.let { if (it.scroll(true)) "Scrolled down." else "Nothing to scroll." } ?: NEED)
            "scroll up" -> return Reply(svc?.let { if (it.scroll(false)) "Scrolled up." else "Nothing to scroll." } ?: NEED)
            "what time is it", "time", "what's the time", "current time" ->
                return Reply("It's ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())}.")
            "date", "what's the date", "today's date", "what day is it", "what is today's date" ->
                return Reply("Today is ${SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())}.")
            "clear chat" -> { b.clearChat(); return Reply("Chat cleared.") }
            "read clipboard", "read my clipboard", "what's on my clipboard" ->
                return Reply(Tools.clipboard(c)?.let { "Your clipboard says: ${it.take(500)}" } ?: "Your clipboard is empty.")
            "summarize clipboard", "summarise clipboard", "explain clipboard" -> {
                val clip = Tools.clipboard(c) ?: return Reply("Your clipboard is empty.")
                return Reply("", async = { Gemini.ask(b.key, b.model, "Summarize or explain this clearly and briefly:\n$clip") })
            }
        }
        // Notes
        rx("^(?:take a note|note|memo|remember(?: that)?)[: ]+(.+)").find(r)?.let { b.addNote(it.groupValues[1]); return Reply("Saved your note.") }
        // Reminders
        rx("^remind me in (\\d+)\\s*(second|sec|minute|min|hour|hr|day)s?\\s+(?:to\\s+)?(.+)").find(r)?.let {
            val u = it.groupValues[2].lowercase()
            val ms = when { u.startsWith("sec") -> 1000L; u.startsWith("min") -> 60000L; u.startsWith("h") -> 3600000L; else -> 86400000L }
            return Reply(Tools.schedule(b, System.currentTimeMillis() + it.groupValues[1].toLong() * ms, it.groupValues[3]))
        }
        rx("^remind me to (.+?)\\s+in (\\d+)\\s*(minute|min|hour|hr)s?$").find(r)?.let {
            val ms = if (it.groupValues[3].lowercase().startsWith("h")) 3600000L else 60000L
            return Reply(Tools.schedule(b, System.currentTimeMillis() + it.groupValues[2].toLong() * ms, it.groupValues[1]))
        }
        rx("^remind me at (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\s+(?:to\\s+)?(.+)").find(r)?.let {
            var hr = it.groupValues[1].toInt(); val mn = it.groupValues[2].ifEmpty { "0" }.toInt(); val ap = it.groupValues[3].lowercase()
            if (ap == "pm" && hr < 12) hr += 12; if (ap == "am" && hr == 12) hr = 0
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hr); set(Calendar.MINUTE, mn); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1) }
            return Reply(Tools.schedule(b, cal.timeInMillis, it.groupValues[4]))
        }
        // Calculator
        rx("^(?:calculate|calc|compute|what is|what's)\\s+(.+)").find(r)?.let { m ->
            Tools.calc(m.groupValues[1])?.let { return Reply("${m.groupValues[1]} equals $it.") }
        }
        if (t.any { it.isDigit() } && t.any { it in "+-*/^x%" } && t.matches(Regex("[0-9+\\-*/^().% x]+")))
            Tools.calc(t)?.let { return Reply("$t equals $it.") }
        // Weather
        rx("^(?:what.s the |what is the )?weather(?: like)?(?: in| for| at)?\\s*(.*)").find(r)?.let {
            val city = it.groupValues[1].ifBlank { b.city }
            if (city.isBlank()) return Reply("Which city? Say \"weather in Mumbai\", or set a default city in Settings.")
            return Reply("", async = { Tools.weather(city) })
        }
        // Translation and web search (both use Gemini)
        rx("^translate\\s+(.+?)\\s+(?:to|into)\\s+([\\p{L} ]+)$").find(r)?.let {
            val txt = it.groupValues[1]; val lang = it.groupValues[2]
            return Reply("", async = { Gemini.ask(b.key, b.model, "Translate into $lang. Output only the translation, then on a new line its pronunciation in Latin letters if the script is not Latin.\n\n$txt") })
        }
        rx("^(?:search(?: the web)?(?: for)?|google|look up|web search)\\s+(.+)").find(r)?.let {
            val q = it.groupValues[1]
            return Reply("", async = { Gemini.ask(b.key, b.model, q, Gemini.PERSONA + " Use web search for current facts and answer concisely.", true) })
        }
        // Termux
        rx("^run in termux\\s+(.+)").find(r)?.let {
            val cmd = it.groupValues[1]
            return Reply("Run \"$cmd\" in Termux?", confirm = { Tools.termux(c, arrayOf("-c", "$cmd; echo; echo '[done]'")) })
        }
        // YouTube
        rx("^play\\s+(.+?)(?:\\s+on youtube)?$").find(r)?.let {
            var q = it.groupValues[1]
            if (rx("my fav(?:ou)?rite").containsMatchIn(q)) {
                if (b.fav.isBlank()) return Reply("Set your favourite song in Settings first.")
                q = b.fav
            }
            return Reply(youtube(c, q))
        }
        // Screen interaction is sensitive: always confirm first.
        rx("^(?:tap|click|press)\\s+(.+)").find(r)?.let {
            val x = it.groupValues[1]
            return Reply("Tap \"$x\" on the screen?", confirm = {
                svc?.let { s -> if (s.clickText(x)) "Tapped $x." else "I couldn't find \"$x\" on screen." } ?: NEED })
        }
        rx("^type\\s+(.+)").find(r)?.let {
            val x = it.groupValues[1]
            return Reply("Type \"$x\" into the focused field?", confirm = {
                svc?.let { s -> if (s.typeText(x)) "Typed." else "No focused text field found." } ?: NEED })
        }
        return null
    }

    private fun global(a: Int, ok: String) = svc?.let { it.performGlobalAction(a); ok } ?: NEED

    private fun openApp(c: Context, name: String): String {
        val pm = c.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.loadLabel(pm).toString().lowercase().contains(name) }
        val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == name }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().startsWith(name) } ?: apps.firstOrNull()
            ?: return "I couldn't find an app called $name."
        c.startActivity(pm.getLaunchIntentForPackage(hit.activityInfo.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Opening ${hit.loadLabel(pm)}."
    }

    private fun youtube(c: Context, q: String): String {
        try {
            c.startActivity(Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube")
                .putExtra("query", q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return "Searching YouTube for $q. Say \"tap\" followed by the video title to start it."
    }

    private fun media(c: Context, key: Int, ok: String): String {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        return ok
    }
}
