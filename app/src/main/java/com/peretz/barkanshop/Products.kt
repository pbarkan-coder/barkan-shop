package com.peretz.barkanshop

import org.json.JSONObject

/** What the open databases know about a barcode. */
data class Product(
    val code: String,
    val name: String,
    val brand: String = "",
    val quantity: String = "",
    val details: String = "",
    val source: String = "",
) {
    /** Name for searches and display: brand, name and size. */
    val title: String get() = listOf(brand, name, quantity).filter { it.isNotBlank() }.joinToString(" ").ifBlank { code }
}

object Products {
    private val digits = Regex("""\d{8,14}""")

    /** True when the scanned value looks like a retail barcode (EAN/UPC). */
    fun isBarcode(value: String) = digits.matches(value.trim())

    /**
     * Looks the barcode up in Open Food / Beauty / Products Facts, then UPCitemdb.
     * Returns null when nothing is found. Call off the main thread.
     */
    fun lookup(code: String): Product? {
        if (!isBarcode(code)) return null
        val fields = "product_name,product_name_he,product_name_en,generic_name,generic_name_en,brands,quantity,categories,ingredients_text,ingredients_text_en,allergens_tags,labels,countries"
        for ((host, label) in listOf(
            "world.openfoodfacts.org" to "Open Food Facts",
            "world.openbeautyfacts.org" to "Open Beauty Facts",
            "world.openproductsfacts.org" to "Open Products Facts",
        )) {
            val text = Net.get("https://$host/api/v2/product/$code.json?fields=$fields") ?: continue
            val p = runCatching { fromOff(code, JSONObject(text), label) }.getOrNull()
            if (p != null) return p
        }
        val upc = Net.get("https://api.upcitemdb.com/prod/trial/lookup?upc=$code") ?: return null
        return runCatching {
            val item = JSONObject(upc).optJSONArray("items")?.optJSONObject(0) ?: return null
            val title = item.optString("title").trim()
            if (title.isEmpty()) null else Product(
                code = code,
                name = title,
                brand = item.optString("brand").trim(),
                details = listOf(item.optString("category").takeIf { it.isNotBlank() }?.let { "קטגוריה: $it" }.orEmpty(), item.optString("description").take(600).takeIf { it.isNotBlank() }?.let { "תיאור: $it" }.orEmpty())
                    .filter { it.isNotBlank() }.joinToString("\n"),
                source = "UPCitemdb",
            )
        }.getOrNull()
    }

    private fun fromOff(code: String, obj: JSONObject, source: String): Product? {
        if (obj.optInt("status") != 1) return null
        val p = obj.optJSONObject("product") ?: return null
        val name = listOf("product_name_he", "product_name", "product_name_en", "generic_name")
            .map { p.optString(it).trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        val details = listOfNotNull(
            p.optString("categories").takeIf { it.isNotBlank() }?.let { "קטגוריות: ${it.take(300)}" },
            p.optString("generic_name_en").ifBlank { p.optString("generic_name") }.takeIf { it.isNotBlank() }?.let { "תיאור: ${it.take(300)}" },
            p.optString("ingredients_text_en").ifBlank { p.optString("ingredients_text") }.takeIf { it.isNotBlank() }?.let { "רכיבים: ${it.take(1500)}" },
            p.optJSONArray("allergens_tags")?.let { a -> (0 until a.length()).map { a.optString(it).substringAfter(':') } }
                ?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { "אלרגנים: ${it.joinToString(", ")}" },
            p.optString("labels").takeIf { it.isNotBlank() }?.let { "תוויות: ${it.take(300)}" },
            p.optString("countries").takeIf { it.isNotBlank() }?.let { "נמכר ב: ${it.take(200)}" },
        ).joinToString("\n")
        return Product(
            code = code,
            name = name,
            brand = p.optString("brands").substringBefore(',').trim(),
            quantity = p.optString("quantity").trim(),
            details = details,
            source = source,
        )
    }
}
