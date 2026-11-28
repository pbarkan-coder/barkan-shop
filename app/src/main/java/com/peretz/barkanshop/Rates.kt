package com.peretz.barkanshop

import android.content.Context
import org.json.JSONObject
import java.time.LocalDate

/**
 * Exchange rates against the shekel, from the European Central Bank's daily
 * reference rates (Frankfurter service). Fetched at most once a day; the last
 * good set is kept so the app also works offline.
 */
class Rates(context: Context) {
    private val prefs = context.getSharedPreferences("rates", Context.MODE_PRIVATE)

    /** 1 ILS = rates[CUR] units of CUR. */
    var rates: Map<String, Double> = load()
        private set
    var date: String = prefs.getString("date", "") ?: ""
        private set

    /** Price in shekels, or null when the currency's rate is unknown. */
    fun toIls(amount: Double, currency: String): Double? {
        if (currency == "ILS") return amount
        val r = rates[currency] ?: return null
        return if (r > 0) amount / r else null
    }

    val currencies: List<String> get() = (rates.keys + "ILS").sorted()

    /** Downloads today's rates unless they were already fetched today. Returns true if rates are available. */
    fun refreshIfNeeded(): Boolean {
        val today = LocalDate.now().toString()
        if (prefs.getString("fetched_on", "") == today && rates.isNotEmpty()) return true
        val text = Net.get("https://api.frankfurter.dev/v1/latest?base=ILS")
            ?: Net.get("https://api.frankfurter.app/latest?from=ILS")
            ?: return rates.isNotEmpty()
        return try {
            val obj = JSONObject(text)
            val r = obj.getJSONObject("rates")
            val map = r.keys().asSequence().associateWith { r.getDouble(it) }.filterValues { it > 0 }
            if (map.isEmpty()) return rates.isNotEmpty()
            rates = map
            date = obj.optString("date", today)
            prefs.edit()
                .putString("rates", r.toString())
                .putString("date", date)
                .putString("fetched_on", today)
                .apply()
            true
        } catch (e: Exception) {
            rates.isNotEmpty()
        }
    }

    private fun load(): Map<String, Double> = try {
        val r = JSONObject(prefs.getString("rates", "{}") ?: "{}")
        r.keys().asSequence().associateWith { r.getDouble(it) }
    } catch (e: Exception) {
        emptyMap()
    }
}
