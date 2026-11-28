package com.peretz.barkanshop

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Currency
import java.util.Locale

/** Countries and their currencies, and where the phone is now (from the mobile network, no permission needed). */
object Country {
    private val hebrew = Locale("iw")

    /** Countries whose currency changed after older phones' built-in data was made. */
    private val currencyOverrides = mapOf(
        "BG" to "EUR", // Bulgaria joined the euro on 1 Jan 2026
        "HR" to "EUR", // Croatia, 2023
    )

    fun name(code: String): String =
        Locale("", code).getDisplayCountry(hebrew).ifBlank { code }

    fun currency(code: String): String? =
        currencyOverrides[code] ?: runCatching { Currency.getInstance(Locale("", code)).currencyCode }.getOrNull()

    /** Every country the phone knows, sorted by Hebrew name, with a currency. */
    val all: List<String> by lazy {
        Locale.getISOCountries().filter { currency(it) != null }.sortedBy { name(it) }
    }

    /** The country of the mobile network the phone is on, e.g. "BG", or null when unknown. */
    fun detect(ctx: Context): String? {
        val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
        val net = tm.networkCountryIso?.uppercase().orEmpty()
        return net.takeIf { it.length == 2 }
    }
}
