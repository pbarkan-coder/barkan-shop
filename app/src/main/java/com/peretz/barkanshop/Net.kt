package com.peretz.barkanshop

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

/** Small HTTPS GET helper for the public, key-less lookups (products and exchange rates). */
object Net {
    fun get(url: String, maxChars: Int = 2_000_000): String? {
        val conn = URL(url).openConnection() as? HttpsURLConnection ?: return null
        return try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            // Open Food Facts asks every client to identify itself
            conn.setRequestProperty("User-Agent", "BarkanShop/${BuildConfig.VERSION_NAME} (Android; personal use)")
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.bufferedReader().use { it.readText().take(maxChars) }
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
