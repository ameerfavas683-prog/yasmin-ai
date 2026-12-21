package com.yasmin.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** App-wide state + logic: chat, voice loop, wake word, settings. */
class Brain(val ctx: Context) {
    val sp = Prefs.sp(ctx)
    val store = Store(ctx)
    val msgs = mutableStateListOf<Pair<String, String>>().also { it.addAll(store.history()) }
    var key by mutableStateOf(sp.getString("key", "") ?: "")
    var model by mutableStateOf(sp.getString("model", "gemini-2.5-flash") ?: "gemini-2.5-flash")
    var city by mutableStateOf(sp.getString("city", "") ?: "")
    var fav by mutableStateOf(sp.getString("fav", "") ?: "")
    var coder by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var live by mutableStateOf(false)
    var wake by mutableStateOf(false)
    var pending by mutableStateOf<Reply?>(null)
    var micRequest by mutableStateOf(0)
    var tab by mutableStateOf(0)
    var notes by mutableStateOf(store.notes())
    var rems by mutableStateOf(store.rems())
    var customs by mutableStateOf(store.customs())

    private var followUp = false
    private val h = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val voice = Voice(ctx) { onSpeaking(it) }

    fun setting(k: String, v: String) { sp.edit().putString(k, v).apply() }
    fun addNote(t: String) { notes = notes + t; store.saveNotes(notes) }
    fun deleteNote(i: Int) { notes = notes.filterIndexed { n, _ -> n != i }; store.saveNotes(notes) }
    fun addCustom(p: String, a: String) { customs = customs + (p.lowercase().trim() to a.trim()); store.saveCustoms(customs) }
    fun deleteCustom(p: String) { customs = customs - p; store.saveCustoms(customs) }
    fun clearChat() { msgs.clear(); store.saveHistory(msgs) }

    fun reply(t: String) {
        msgs.add("yasmin" to t); store.saveHistory(msgs)
        voice.speak(t.replace(Regex("```[\\s\\S]*?```"), " The code is shown on screen. "))
    }

    fun send(text: String) {
        if (text.isBlank()) return
        msgs.add("user" to text)
        val r = Commands.handle(this, text)
        if (r != null) {
            val conf = r.confirm; val a = r.async
            when { conf != null -> pending = r; a != null -> runAsync(a); else -> reply(r.text) }
            return
        }
        if (key.isBlank()) { reply("Please add your Gemini API key in Settings."); return }
        busy = true
        scope.launch {
            val out = try { withContext(Dispatchers.IO) { Gemini.chat(key, model, msgs.toList(), coder) } }
            catch (e: Exception) { "Error: ${e.message}" }
            busy = false; reply(out)
        }
    }

    private fun runAsync(f: suspend () -> String) {
        busy = true
        scope.launch {
            val out = try { withContext(Dispatchers.IO) { f() } } catch (e: Exception) { "Error: ${e.message}" }
            busy = false; reply(out)
        }
    }

    /** One-off request for the Coding Studio (not added to chat history, not spoken). */
    fun ask(prompt: String, onDone: (String) -> Unit) {
        if (key.isBlank()) { onDone("Add your Gemini API key in Settings."); return }
        busy = true
        scope.launch {
            val out = try { withContext(Dispatchers.IO) { Gemini.ask(key, model, prompt, Gemini.PERSONA + Gemini.CODER) } }
            catch (e: Exception) { "Error: ${e.message}" }
            busy = false; onDone(out)
        }
    }

    private fun hasMic() = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun startListening() {
        if (listening) return
        if (!hasMic()) { micRequest++; return }
        listening = true
        voice.listen({ send(it) }, { listening = false; if (wake) h.postDelayed({ wakeLoop() }, 700) })
    }
    fun stopListening() { voice.cancel(); voice.interrupt(); listening = false; if (wake) wakeLoop() }

    private fun onSpeaking(s: Boolean) {
        speaking = s
        if (!s && (live || followUp)) {
            followUp = false
            h.postDelayed({ if (!speaking && !busy) startListening() }, 400)
        }
    }

    // Wake word: works only while the app is open (Android blocks background microphone access).
    fun toggleWake(on: Boolean) {
        if (on && !hasMic()) { micRequest++; return }
        wake = on
        if (on) wakeLoop() else voice.cancel()
    }
    private fun wakeLoop() {
        if (!wake) return
        if (listening || speaking || busy) { h.postDelayed({ wakeLoop() }, 1500); return }
        voice.listen({ onWake(it) }, { h.postDelayed({ wakeLoop() }, 700) })
    }
    private fun onWake(t: String) {
        val l = t.lowercase()
        val n = listOf("yasmin", "yasmeen", "यास्मीन", "यासमीन").firstOrNull { l.contains(it) } ?: return
        val rest = l.substringAfter(n).trim().trimStart(',', '.', ' ')
        if (rest.isBlank()) { followUp = true; reply("Yes?") } else send(rest)
    }

    fun destroy() { wake = false; voice.release() }
}

class MainActivity : ComponentActivity() {
    private lateinit var brain: Brain
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        brain = Brain(applicationContext)
        setContent { App(brain) }
    }
    override fun onDestroy() { super.onDestroy(); brain.destroy() }
}

@Composable
fun App(b: Brain) {
    val micL = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) b.startListening() }
    val notifL = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) notifL.launch(Manifest.permission.POST_NOTIFICATIONS) }
    LaunchedEffect(b.micRequest) { if (b.micRequest > 0) micL.launch(Manifest.permission.RECORD_AUDIO) }

    b.pending?.let { p ->
        AlertDialog(onDismissRequest = { b.pending = null }, title = { Text("Confirm action") }, text = { Text(p.text) },
            confirmButton = { TextButton({ b.pending = null; b.reply(p.confirm!!()) }) { Text("Allow", color = Red) } },
            dismissButton = { TextButton({ b.pending = null; b.reply("Cancelled.") }) { Text("Cancel") } })
    }
    val tabs = listOf("Home", "Voice", "Chat", "Code", "Device", "Music", "Notes", "Settings")
    MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Color.Black, surface = Color.Black)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            ScrollableTabRow(selectedTabIndex = b.tab, containerColor = Color.Black, contentColor = Red, edgePadding = 0.dp) {
                tabs.forEachIndexed { i, n -> Tab(selected = b.tab == i, onClick = { b.tab = i }, text = { Text(n) }) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                when (b.tab) {
                    0 -> HomeScreen(b); 1 -> VoiceScreen(b); 2 -> ChatScreen(b); 3 -> CodeScreen(b)
                    4 -> DeviceScreen(b); 5 -> MusicScreen(b); 6 -> NotesScreen(b); else -> SettingsScreen(b)
                }
            }
        }
    }
}
