package com.peretz.barkanshop

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.File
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

/** Camera photos for Claude: a cache file shared with the camera app, shrunk before sending. */
object Photos {
    fun newUri(ctx: Context): Uri {
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "product.jpg")
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
    }

    /** Reads the photo and scales it so the long side is at most [maxSide] pixels. */
    fun jpeg(ctx: Context, uri: Uri, maxSide: Int = 1280): ByteArray? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        bmp?.let {
            val scale = maxSide.toFloat() / maxOf(it.width, it.height)
            val out = if (scale < 1f) Bitmap.createScaledBitmap(it, (it.width * scale).toInt(), (it.height * scale).toInt(), true) else it
            ByteArrayOutputStream().also { s -> out.compress(Bitmap.CompressFormat.JPEG, 85, s) }.toByteArray()
        }
    } catch (e: Exception) {
        null
    }
}

/** Opens price searches for Israel. */
object Search {
    fun zap(ctx: Context, query: String) = open(ctx, "https://www.zap.co.il/search.aspx?keyword=${Net.enc(query)}")
    fun google(ctx: Context, query: String) = open(ctx, "https://www.google.com/search?q=${Net.enc("$query מחיר בישראל")}")

    private fun open(ctx: Context, url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(ctx, "לא נמצא דפדפן", Toast.LENGTH_SHORT).show()
        }
    }
}
