package com.yasmin.ai

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("rem", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val id = i.getIntExtra("id", 0)
        nm.notify(id, Notification.Builder(c, "rem").setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Yasmin reminder").setContentText(i.getStringExtra("text")).setAutoCancel(true).build())
        val st = Store(c); st.saveRems(st.rems().filter { it.id != id })
    }
}

object Tools {
    private fun pi(c: Context, id: Int, text: String, flags: Int) = PendingIntent.getBroadcast(
        c, id, Intent(c, ReminderReceiver::class.java).putExtra("id", id).putExtra("text", text), flags or PendingIntent.FLAG_IMMUTABLE)

    fun schedule(b: Brain, at: Long, text: String): String {
        val id = (System.currentTimeMillis() % 1000000000L).toInt()
        b.rems = (b.rems + Rem(id, at, text)).sortedBy { it.at }; b.store.saveRems(b.rems)
        (b.ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(b.ctx, id, text, PendingIntent.FLAG_UPDATE_CURRENT))
        return "Okay, I'll remind you at ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(at))} to $text."
    }

    fun cancel(b: Brain, r: Rem) {
        pi(b.ctx, r.id, r.text, PendingIntent.FLAG_NO_CREATE)?.let {
            (b.ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it)
        }
        b.rems = b.rems.filter { it.id != r.id }; b.store.saveRems(b.rems)
    }

    fun clipboard(c: Context): String? =
        (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString()?.takeIf { it.isNotBlank() }

    /** Evaluates + - * / % ^ and parentheses. Returns null if the text isn't a valid expression. */
    fun calc(raw: String): String? {
        val s = raw.lowercase().replace("divided by", "/").replace("multiplied by", "*").replace("times", "*")
            .replace("plus", "+").replace("minus", "-").replace("to the power of", "^").replace("x", "*").replace(",", "")
        return try {
            val v = P(s).parse()
            if (v.isNaN() || v.isInfinite()) null
            else if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong().toString()
            else "%.6f".format(Locale.US, v).trimEnd('0').trimEnd('.')
        } catch (e: Exception) { null }
    }
    private class P(val s: String) {
        var i = 0
        fun parse(): Double { val v = expr(); ws(); if (i < s.length) error("bad"); return v }
        fun ws() { while (i < s.length && s[i] == ' ') i++ }
        fun expr(): Double {
            var v = term()
            while (true) { ws()
                if (i < s.length && (s[i] == '+' || s[i] == '-')) { val o = s[i++]; val r = term(); v = if (o == '+') v + r else v - r } else return v }
        }
        fun term(): Double {
            var v = pow()
            while (true) { ws()
                if (i < s.length && (s[i] == '*' || s[i] == '/' || s[i] == '%')) {
                    val o = s[i++]; val r = pow(); v = when (o) { '*' -> v * r; '/' -> v / r; else -> v % r } } else return v }
        }
        fun pow(): Double { val b = unary(); ws(); if (i < s.length && s[i] == '^') { i++; return Math.pow(b, pow()) }; return b }
        fun unary(): Double { ws()
            if (i < s.length && s[i] == '-') { i++; return -unary() }
            if (i < s.length && s[i] == '+') { i++; return unary() }
            return atom() }
        fun atom(): Double { ws()
            if (i < s.length && s[i] == '(') { i++; val v = expr(); ws(); if (i >= s.length || s[i] != ')') error("paren"); i++; return v }
            val st = i; while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) error("num"); return s.substring(st, i).toDouble() }
    }

    /** Open-Meteo: free, no API key. Blocking. */
    fun weather(city: String): String {
        val g = JSONObject(Net.call("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + Uri.encode(city)))
        val p = g.optJSONArray("results")?.getJSONObject(0) ?: return "I couldn't find a place called $city."
        val w = JSONObject(Net.call("https://api.open-meteo.com/v1/forecast?latitude=${p.getDouble("latitude")}" +
            "&longitude=${p.getDouble("longitude")}&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"))
            .getJSONObject("current")
        val d = when (w.getInt("weather_code")) {
            0 -> "clear sky"; 1, 2, 3 -> "partly cloudy"; 45, 48 -> "foggy"; in 51..57 -> "drizzle"; in 61..67 -> "rainy"
            in 71..77 -> "snowy"; in 80..82 -> "showers"; in 95..99 -> "thunderstorms"; else -> "mixed conditions" }
        return "In ${p.getString("name")} it's ${w.getDouble("temperature_2m")} degrees Celsius with $d, " +
            "humidity ${w.getInt("relative_humidity_2m")} percent, wind ${w.getDouble("wind_speed_10m")} kilometres per hour."
    }

    /** Sends a script to Termux. Needs allow-external-apps=true in ~/.termux/termux.properties and the Run command permission. */
    fun termux(c: Context, args: Array<String>): String = try {
        c.startForegroundService(Intent("com.termux.RUN_COMMAND").setClassName("com.termux", "com.termux.app.RunCommandService")
            .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args)
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", false))
        "Sent to Termux."
    } catch (e: Exception) {
        "Termux refused: ${e.message}. Set allow-external-apps=true in ~/.termux/termux.properties, restart Termux and grant Yasmin the Run command permission."
    }

    fun runCode(c: Context, code: String, file: String): String {
        val runner = when (file.substringAfterLast('.')) { "py" -> "python"; "js" -> "node"; "sh" -> "bash"; else -> "echo saved" }
        val script = "mkdir -p ~/yasmin-projects && cd ~/yasmin-projects && printf '%s' \"\$1\" > \"\$2\" && $runner \"\$2\"; echo; echo '[done]'"
        return termux(c, arrayOf("-c", script, "_", code, file))
    }
}
