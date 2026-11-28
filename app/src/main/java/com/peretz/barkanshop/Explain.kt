package com.peretz.barkanshop

import android.util.Base64
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.Base64ImageSource
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.ImageBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam

/** Asks Claude to explain a product in Hebrew, from what the databases found and/or a photo. */
object Explain {
    private const val MODEL = "claude-opus-5-5"

    private val SYSTEM = """
        You help an Israeli traveller who is shopping abroad. Answer in Hebrew, in short plain sentences.
        Explain what the product is: what it is used for, its main ingredients or materials, and anything
        worth knowing before buying it (allergens, kosher certification if it is shown, age limits, how to use).
        End with one line about whether a similar product is common in Israel.
        Use only the barcode lookup and the photo you are given. If they do not tell you what the product is,
        say so plainly and ask for a clearer photo of the front of the package. Never guess a product from a
        barcode number alone.
    """.trimIndent()

    class ExplainError(message: String) : Exception(message)

    /** Call off the main thread. [jpeg] is an optional photo of the product. */
    fun run(apiKey: String, code: String, product: Product?, jpeg: ByteArray?): String {
        val facts = buildString {
            if (code.isNotBlank()) appendLine("Scanned code: $code")
            if (product != null) {
                appendLine("Database (${product.source}) says:")
                appendLine("Name: ${product.name}")
                if (product.brand.isNotBlank()) appendLine("Brand: ${product.brand}")
                if (product.quantity.isNotBlank()) appendLine("Size: ${product.quantity}")
                if (product.details.isNotBlank()) appendLine(product.details)
            } else {
                appendLine("The barcode was not found in the product databases.")
            }
            if (jpeg != null) appendLine("A photo of the product is attached.")
            append("Explain this product.")
        }

        val blocks = mutableListOf<ContentBlockParam>()
        if (jpeg != null) {
            blocks += ContentBlockParam.ofImage(
                ImageBlockParam.builder()
                    .source(
                        Base64ImageSource.builder()
                            .data(Base64.encodeToString(jpeg, Base64.NO_WRAP))
                            .mediaType(Base64ImageSource.MediaType.IMAGE_JPEG)
                            .build()
                    )
                    .build()
            )
        }
        blocks += ContentBlockParam.ofText(TextBlockParam.builder().text(facts).build())

        val params = MessageCreateParams.builder()
            .model(MODEL)
            .maxTokens(4000L)
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .system(SYSTEM)
            .addUserMessageOfContentBlockParams(blocks)
            .build()

        val client = AnthropicOkHttpClient.builder().apiKey(apiKey).build()
        try {
            val message = client.messages().create(params)
            if (message.stopReason().orElse(null) == StopReason.REFUSAL) {
                throw ExplainError("Claude לא יכול להסביר את המוצר הזה.")
            }
            val text = message.content()
                .mapNotNull { block -> block.text().orElse(null)?.text() }
                .joinToString("\n")
                .trim()
            if (text.isEmpty()) throw ExplainError("לא התקבל הסבר. נסה שוב.")
            return text
        } catch (e: UnauthorizedException) {
            throw ExplainError("מפתח ה-API לא תקין. בדוק אותו במסך ההגדרות.")
        } catch (e: PermissionDeniedException) {
            throw ExplainError("למפתח אין הרשאה להשתמש במודל.")
        } catch (e: RateLimitException) {
            throw ExplainError("יותר מדי בקשות. נסה שוב בעוד דקה.")
        } catch (e: AnthropicServiceException) {
            val billing = e.errorType().map { it.toString().contains("billing", ignoreCase = true) }.orElse(false)
            throw ExplainError(if (billing) "אין יתרה בחשבון Anthropic." else "שגיאה מהשרת של Claude (${e.statusCode()}).")
        } catch (e: AnthropicIoException) {
            throw ExplainError("אין חיבור לאינטרנט.")
        } finally {
            client.close()
        }
    }
}
