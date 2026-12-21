package com.yasmin.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val Red = Color(0xFFFF1744)

@Composable fun GlassCard(mod: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(mod.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x0DFFFFFF))))
        .border(1.dp, Color(0x44FF1744), RoundedCornerShape(20.dp)).padding(14.dp), content = content)
}
@Composable fun RBtn(text: String, mod: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, mod, colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text(text) }
@Composable fun Field(v: String, onChange: (String) -> Unit, label: String, pass: Boolean = false) =
    OutlinedTextField(v, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        visualTransformation = if (pass) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)

@Composable fun Orb(listening: Boolean, active: Boolean, size: Dp = 100.dp) {
    val t = rememberInfiniteTransition(label = "orb")
    val s by t.animateFloat(1f, if (listening || active) 1.25f else 1.06f,
        infiniteRepeatable(tween(if (listening) 500 else 1400), RepeatMode.Reverse), label = "s")
    Box(Modifier.fillMaxWidth().height(size + 30.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size).scale(s)) { drawCircle(Brush.radialGradient(listOf(Red, Color(0x66FF1744), Color.Transparent))) }
    }
}

@Composable fun Waveform(active: Boolean) {
    val t = rememberInfiniteTransition(label = "wf")
    Row(Modifier.height(70.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 24) {
            val f by t.animateFloat(0.15f, 1f, infiniteRepeatable(tween(300 + i * 23), RepeatMode.Reverse), label = "b$i")
            Box(Modifier.width(4.dp).height(if (active) (70 * f).dp else 6.dp).clip(RoundedCornerShape(2.dp)).background(Red))
        }
    }
}

@Composable fun HomeScreen(b: Brain) {
    val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val g = when { hr < 12 -> "Good morning"; hr < 17 -> "Good afternoon"; else -> "Good evening" }
    val now = remember { SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date()) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Orb(b.listening, b.speaking || b.busy) }
        item { Column { Text(g, fontSize = 28.sp); Text(now, color = Color.Gray) } }
        item { GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Wake word \"Yasmin\" (only while the app is open)", Modifier.weight(1f)); Switch(b.wake, { b.toggleWake(it) }) }
            Text("Notes: ${b.notes.size}   ·   Reminders: ${b.rems.size}", color = Color.Gray)
        } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RBtn("🎤 Talk") { b.tab = 1 }; RBtn("▶ YouTube") { b.send("open youtube") }; RBtn("🌤 Weather") { b.send("weather") } } }
        item { b.msgs.lastOrNull { it.first == "yasmin" }?.let { GlassCard { Text(it.second) } } }
    }
}

@Composable fun VoiceScreen(b: Brain) {
    val status = when { b.listening -> "Listening…"; b.busy -> "Thinking…"; b.speaking -> "Speaking…"; else -> "Tap the mic and talk" }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Orb(b.listening, b.speaking || b.busy, 150.dp)
        Waveform(b.listening || b.speaking)
        Text(status, color = Red, fontSize = 18.sp)
        b.msgs.lastOrNull { it.first == "user" }?.let { Text("You: ${it.second}", color = Color.Gray, maxLines = 3) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            b.msgs.lastOrNull { it.first == "yasmin" }?.let { Text(it.second) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RBtn(if (b.listening) "■ Stop" else "🎤 Talk") { if (b.listening) b.stopListening() else b.startListening() }
            if (b.speaking) RBtn("✋ Interrupt") { b.voice.interrupt() }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { Switch(b.live, { b.live = it }); Spacer(Modifier.width(8.dp)); Text("Live conversation") }
    }
}

@Composable fun ChatScreen(b: Brain) {
    var input by remember { mutableStateOf("") }
    val ls = rememberLazyListState()
    LaunchedEffect(b.msgs.size) { if (b.msgs.isNotEmpty()) ls.animateScrollToItem(b.msgs.size - 1) }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(b.coder, { b.coder = !b.coder }, label = { Text("Code mode") })
            TextButton({ b.clearChat() }) { Text("Clear") }
            if (b.busy) Text("Thinking…", color = Red)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = ls) {
            items(b.msgs) { (role, text) ->
                val me = role == "user"
                Box(Modifier.fillMaxWidth().padding(4.dp), contentAlignment = if (me) Alignment.CenterEnd else Alignment.CenterStart) {
                    SelectionContainer { Text(text, Modifier.background(
                        if (me) Brush.linearGradient(listOf(Red, Color(0xFF7F0020))) else Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x1AFFFFFF))),
                        RoundedCornerShape(16.dp)).padding(12.dp)) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Message Yasmin…") })
            RBtn("➤") { b.send(input); input = "" }
            RBtn("🎤") { if (b.listening) b.stopListening() else b.startListening() }
        }
    }
}

@Composable fun CodeScreen(b: Brain) {
    val ctx = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf("Python") }
    var out by remember { mutableStateOf("") }
    val ext = mapOf("Python" to "py", "HTML" to "html", "JavaScript" to "js", "Kotlin" to "kt", "Bash" to "sh")
    fun go(p: String) { out = "Thinking…"; b.ask(p) { out = it } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ext.keys.forEach { l -> FilterChip(lang == l, { lang = l }, label = { Text(l) }) }
        }
        OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 160.dp),
            label = { Text("Describe what to build, or paste code") })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RBtn("Generate") { go("Write complete, working $lang code for: $prompt. Return one fenced code block, then a short explanation.") }
            RBtn("Explain") { go("Explain this clearly and briefly:\n$prompt") }
            RBtn("Debug") { go("Find and fix the errors in this code. Show the corrected code, then explain each fix:\n$prompt") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RBtn("Project") { go("Generate a complete project structure for: $prompt. Show the file tree, then every file's full contents in separate fenced blocks.") }
            RBtn("Copy") { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", out)) }
            RBtn("Run in Termux") {
                val code = Regex("```[a-zA-Z]*\\n([\\s\\S]*?)```").find(out)?.groupValues?.get(1) ?: out
                val file = "main.${ext[lang]}"
                b.pending = Reply("Save as ~/yasmin-projects/$file and run it in Termux?", confirm = { Tools.runCode(ctx, code, file) })
            }
        }
        if (b.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Red)
        SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(out, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
    }
}

@Composable fun DeviceScreen(b: Brain) {
    val ctx = LocalContext.current
    var app by remember { mutableStateOf("") }; var tap by remember { mutableStateOf("") }; var typ by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { GlassCard {
            Text(if (YasminService.inst != null) "Accessibility: ON" else "Accessibility: OFF", color = Red)
            Text("Needed so Yasmin can tap, scroll, type and press Back/Home when you ask. Tapping and typing always ask you to confirm first.", color = Color.Gray)
            RBtn("Open Accessibility settings") { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RBtn("Back") { b.send("go back") }; RBtn("Home") { b.send("go home") }; RBtn("Recents") { b.send("recent apps") } } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RBtn("Scroll ↑") { b.send("scroll up") }; RBtn("Scroll ↓") { b.send("scroll down") } } }
        item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Field(app, { app = it }, "App name"); RBtn("Open app") { b.send("open $app") } } }
        item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Field(tap, { tap = it }, "Text of button to tap"); RBtn("Tap (asks to confirm)") { b.send("tap $tap") } } }
        item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Field(typ, { typ = it }, "Text to type in focused field"); RBtn("Type (asks to confirm)") { b.send("type $typ") } } }
    }
}

@Composable fun MusicScreen(b: Brain) {
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(q, { q = it }, "Song or artist")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RBtn("Play on YouTube") { b.send("play $q on youtube") }; RBtn("♥ Favourite") { b.send("play my favourite song") } }
        GlassCard {
            Text("Controls the app that is currently playing", color = Color.Gray)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RBtn("⏮") { b.send("previous") }; RBtn("⏸") { b.send("pause") }; RBtn("▶") { b.send("resume") }; RBtn("⏭") { b.send("next") } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { RBtn("Open YouTube") { b.send("open youtube") }; RBtn("YouTube Music") { b.send("open youtube music") } }
    }
}

@Composable fun NotesScreen(b: Brain) {
    var note by remember { mutableStateOf("") }; var rem by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }
    LaunchedEffect(Unit) { b.rems = b.store.rems() }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Notes (also: say \"note buy milk\")", color = Red) }
        item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Field(note, { note = it }, "New note")
            RBtn("Save note") { if (note.isNotBlank()) { b.addNote(note); note = "" } } } }
        itemsIndexed(b.notes) { i, n -> GlassCard { Row(verticalAlignment = Alignment.CenterVertically) {
            Text(n, Modifier.weight(1f)); TextButton({ b.deleteNote(i) }) { Text("✕") } } } }
        item { Text("Reminders", color = Red) }
        item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Field(rem, { rem = it }, "e.g. in 10 minutes to call mom")
            RBtn("Add reminder") { if (rem.isNotBlank()) { b.send("remind me $rem"); rem = "" } } } }
        items(b.rems) { r -> GlassCard { Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${fmt.format(Date(r.at))} — ${r.text}", Modifier.weight(1f)); TextButton({ Tools.cancel(b, r) }) { Text("✕") } } } }
    }
}

@Composable fun SettingsScreen(b: Brain) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var cp by remember { mutableStateOf("") }; var ca by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("AI provider: Google Gemini (key stored encrypted on this device)", color = Red) }
        item { Field(b.key, { b.key = it; b.setting("key", it) }, "Gemini API key", pass = true) }
        item { Field(b.model, { b.model = it; b.setting("model", it) }, "Model") }
        item { RBtn("Test connection & list models") {
            status = "Testing…"
            scope.launch {
                try { models = withContext(Dispatchers.IO) { Gemini.models(b.key) }; status = "Connected. ${models.size} models available." }
                catch (e: Exception) { status = "Failed: ${e.message}" }
            } } }
        item { Text(status) }
        items(models) { m -> TextButton({ b.model = m; b.setting("model", m) }) { Text(m) } }
        item { HorizontalDivider() }
        item { Text("Preferences", color = Red) }
        item { Field(b.city, { b.city = it; b.setting("city", it) }, "Default city for weather") }
        item { Field(b.fav, { b.fav = it; b.setting("fav", it) }, "Favourite song (for \"play my favourite song\")") }
        item { HorizontalDivider() }
        item { Text("Custom voice commands", color = Red) }
        item { Text("When you say the phrase, Yasmin runs the action (any command, or a question for Gemini).", color = Color.Gray) }
        item { Field(cp, { cp = it }, "Phrase, e.g. good night") }
        item { Field(ca, { ca = it }, "Action, e.g. open clock") }
        item { RBtn("Add command") { if (cp.isNotBlank() && ca.isNotBlank()) { b.addCustom(cp, ca); cp = ""; ca = "" } } }
        items(b.customs.entries.toList()) { e -> GlassCard { Row(verticalAlignment = Alignment.CenterVertically) {
            Text("\"${e.key}\" → ${e.value}", Modifier.weight(1f)); TextButton({ b.deleteCustom(e.key) }) { Text("✕") } } } }
        item { HorizontalDivider() }
        item { Text("Termux: run code from the Code tab", color = Red) }
        item { Text("In Termux run: mkdir -p ~/.termux && echo \"allow-external-apps=true\" >> ~/.termux/termux.properties, restart Termux, then grant Yasmin the \"Run commands in Termux environment\" permission in Android app settings.", color = Color.Gray) }
    }
}
