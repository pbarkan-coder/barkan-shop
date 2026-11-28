package com.peretz.barkanshop

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject

/** One price check, kept in the history. Prices may be null when not entered. */
data class Check(
    val time: Long,
    val code: String,
    val name: String,
    val localPrice: Double?,
    val currency: String,
    val ilsPrice: Double?,
    val israelPrice: Double?,
)

/** Settings and history, in the app's private preferences. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("barkan_shop", Context.MODE_PRIVATE)

    val currency = mutableStateOf(prefs.getString("currency", "EUR") ?: "EUR")

    /** Chosen country code, or "" to follow the mobile network. */
    val countryChoice = mutableStateOf(prefs.getString("country", "") ?: "")

    /** The country in use: the chosen one, else the one detected last. */
    val country = mutableStateOf(prefs.getString("country", "")?.ifBlank { null } ?: prefs.getString("detected", "") ?: "")

    /** Sets a country by hand ("" = automatic) and switches to its currency. */
    fun chooseCountry(code: String, detected: String?) {
        countryChoice.value = code
        prefs.edit().putString("country", code).apply()
        applyCountry(code.ifBlank { detected.orEmpty() })
    }

    /** Called on start with the network's country; only acts in automatic mode. */
    fun onDetected(detected: String?) {
        if (detected.isNullOrBlank()) return
        prefs.edit().putString("detected", detected).apply()
        if (countryChoice.value.isBlank() && detected != country.value) applyCountry(detected)
    }

    private fun applyCountry(code: String) {
        country.value = code
        // At home, keep the last foreign currency rather than switching to shekels
        if (code.isNotBlank() && code != "IL") Country.currency(code)?.let { setCurrency(it) }
    }
    val history = mutableStateListOf<Check>().apply { addAll(load()) }

    fun setCurrency(c: String) {
        currency.value = c
        prefs.edit().putString("currency", c).apply()
    }

    fun add(check: Check) {
        history.add(0, check)
        while (history.size > 200) history.removeAt(history.lastIndex)
        save()
    }

    fun remove(check: Check) {
        history.remove(check)
        save()
    }

    private fun save() {
        val arr = JSONArray()
        history.forEach { c ->
            val o = JSONObject()
                .put("time", c.time).put("code", c.code).put("name", c.name).put("currency", c.currency)
            c.localPrice?.let { o.put("local", it) }
            c.ilsPrice?.let { o.put("ils", it) }
            c.israelPrice?.let { o.put("israel", it) }
            arr.put(o)
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun load(): List<Check> = try {
        val arr = JSONArray(prefs.getString("history", "[]"))
        (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
            Check(
                time = o.optLong("time"),
                code = o.optString("code"),
                name = o.optString("name"),
                localPrice = if (o.has("local")) o.getDouble("local") else null,
                currency = o.optString("currency", "EUR"),
                ilsPrice = if (o.has("ils")) o.getDouble("ils") else null,
                israelPrice = if (o.has("israel")) o.getDouble("israel") else null,
            )
        }
    } catch (e: Exception) {
        emptyList()
    }
}
