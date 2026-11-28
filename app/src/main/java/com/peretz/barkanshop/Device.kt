package com.peretz.barkanshop

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Barcode/QR scanning through Google Play services. The camera picture stays on the phone. */
object Scanner {
    sealed class Result {
        data class Code(val value: String) : Result()
        object Cancelled : Result()
        data class Failed(val message: String) : Result()
    }

    suspend fun scan(ctx: Context): Result = suspendCancellableCoroutine { cont ->
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(ctx, options).startScan()
            .addOnSuccessListener { b ->
                val v = b.rawValue?.trim().orEmpty()
                if (cont.isActive) cont.resume(if (v.isEmpty()) Result.Failed("הקוד ריק") else Result.Code(v))
            }
            .addOnCanceledListener { if (cont.isActive) cont.resume(Result.Cancelled) }
            .addOnFailureListener { e -> if (cont.isActive) cont.resume(Result.Failed(e.message ?: "הסריקה נכשלה")) }
    }
}

/** A cache file for a photo of the product, shared with the camera app and then with Google Lens. */
object Photos {
    fun newUri(ctx: Context): Uri {
        val dir = java.io.File(ctx.cacheDir, "camera").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = java.io.File(dir, "product-${System.currentTimeMillis()}.jpg")
        return androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
    }
}

/** Opens price searches for Israel. */
object Search {
    fun zap(ctx: Context, query: String) = open(ctx, "https://www.zap.co.il/search.aspx?keyword=${Net.enc(query)}")
    fun google(ctx: Context, query: String) = open(ctx, "https://www.google.com/search?q=${Net.enc("$query מחיר בישראל")}")
    fun about(ctx: Context, query: String) = open(ctx, "https://www.google.com/search?hl=iw&q=${Net.enc(query)}")

    /** A Hebrew Google search, so Google's AI overview (when it shows one) is written in Hebrew. */
    fun explain(ctx: Context, product: String) =
        open(ctx, "https://www.google.com/search?hl=iw&gl=il&q=${Net.enc("מה זה $product ולמה משתמשים בו")}")
    fun translate(ctx: Context, text: String) =
        open(ctx, "https://translate.google.com/?sl=auto&tl=iw&op=translate&text=${Net.enc(text.take(4000))}")

    /**
     * Opens Google Lens on the camera, to identify a product and translate its label.
     * Tries the Google app, then the stand-alone Lens app, then the Lens web page.
     */
    fun lens(ctx: Context) {
        val attempts = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("googleapp://lens")).setPackage("com.google.android.googlequicksearchbox"),
            ctx.packageManager.getLaunchIntentForPackage("com.google.ar.lens"),
        )
        for (intent in attempts) {
            if (intent == null) continue
            try {
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) {
                // try the next way
            }
        }
        open(ctx, "https://lens.google.com/")
    }

    /** The question to paste into Lens, so its answer comes in Hebrew. */
    const val LENS_QUESTION = "מה זה ולמה משתמשים בזה? תשובה בעברית"

    /**
     * Sends a photo to Google Lens (through the Google app's "search image"). The Hebrew
     * question is put on the clipboard first, to paste into Lens's "add to your search" box.
     */
    fun lensPhoto(ctx: Context, photo: Uri) {
        val clip = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clip.setPrimaryClip(android.content.ClipData.newPlainText("שאלה", LENS_QUESTION))
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, photo)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        for (pkg in listOf("com.google.android.googlequicksearchbox", "com.google.ar.lens")) {
            try {
                ctx.startActivity(Intent(send).setPackage(pkg))
                return
            } catch (e: Exception) {
                // try the next app
            }
        }
        try {
            ctx.startActivity(Intent.createChooser(send, "חפש את התמונה עם").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(ctx, "לא נמצאה אפליקציה לחיפוש תמונה", Toast.LENGTH_SHORT).show()
        }
    }

    private fun open(ctx: Context, url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "לא נמצא דפדפן", Toast.LENGTH_SHORT).show()
        }
    }
}
