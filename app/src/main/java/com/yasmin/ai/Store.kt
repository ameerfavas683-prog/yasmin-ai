package com.yasmin.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Rem(val id: Int, val at: Long, val text: String)

/** Local persistence: notes, reminders, chat history, custom voice commands. */
class Store(c: Context) {
    private val sp = c.getSharedPreferences("yasmin_data", Context.MODE_PRIVATE)
    private fun arr(k: String) = JSONArray(sp.getString(k, "[]"))
    private fun save(k: String, a: JSONArray) = sp.edit().putString(k, a.toString()).apply()

    fun notes(): List<String> = arr("notes").let { a -> (0 until a.length()).map { a.getString(it) } }
    fun saveNotes(l: List<String>) = save("notes", JSONArray(l))

    fun rems(): List<Rem> = arr("rems").let { a -> (0 until a.length()).map {
        val o = a.getJSONObject(it); Rem(o.getInt("id"), o.getLong("at"), o.getString("text")) } }
    fun saveRems(l: List<Rem>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("at", it.at).put("text", it.text)) }
        save("rems", a)
    }

    fun history(): List<Pair<String, String>> = arr("hist").let { a -> (0 until a.length()).map {
        val o = a.getJSONArray(it); o.getString(0) to o.getString(1) } }
    fun saveHistory(l: List<Pair<String, String>>) {
        val a = JSONArray()
        l.takeLast(200).forEach { a.put(JSONArray().put(it.first).put(it.second)) }
        save("hist", a)
    }

    fun customs(): Map<String, String> {
        val o = JSONObject(sp.getString("cust", "{}"))
        return o.keys().asSequence().associateWith { o.getString(it) }
    }
    fun saveCustoms(m: Map<String, String>) = sp.edit().putString("cust", JSONObject(m).toString()).apply()
}
