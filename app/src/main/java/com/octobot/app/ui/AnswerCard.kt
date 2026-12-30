package com.octobot.app.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.octobot.app.data.Question
import com.octobot.app.data.User
import com.octobot.app.data.askPageUrl

/**
 * Answer cards: render an answered Q&A as a 9:16 shareable image — the
 * organic content engine (WhatsApp status / IG / TikTok). Brand gradient,
 * question + answer, the answerer's username, and the covenant line.
 */
object AnswerCard {

    private const val W = 1080
    private const val H = 1920

    fun render(question: Question, answerer: User): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Brand gradient background: violet -> rose, diagonal.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, W.toFloat(), H.toFloat(),
            Color.rgb(106, 77, 244), Color.rgb(232, 76, 123),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)

        val margin = 90f
        val width = W - 2 * margin
        var y = 150f

        // Wordmark.
        val brand = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("🐙 octobot", margin, y, brand)
        y += 120f

        // Question (italic, dimmed).
        val qPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 215
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        val qLayout = StaticLayout(question.text, qPaint, width.toInt(), Layout.Alignment.ALIGN_NORMAL, 1.15f, 0f, false)
        canvas.save()
        canvas.translate(margin, y)
        qLayout.draw(canvas)
        canvas.restore()
        y += qLayout.height + 70f

        // Answer (large, bold).
        val aPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 64f
            typeface = Typeface.DEFAULT_BOLD
        }
        val aLayout = StaticLayout(question.answerText, aPaint, width.toInt(), Layout.Alignment.ALIGN_NORMAL, 1.25f, 0f, false)
        canvas.save()
        canvas.translate(margin, y)
        aLayout.draw(canvas)
        canvas.restore()
        y += aLayout.height + 80f

        // Attribution.
        val whoPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 46f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("@${answerer.username} · ask me anything", margin, y, whoPaint)
        y += 70f

        // Covenant.
        val covPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 180
            textSize = 30f
        }
        canvas.drawText("Anonymity is enforced by the database — no reveal. Ever.", margin, y, covPaint)

        return bmp
    }

    /** Saves the card to the gallery and returns its content URI (or null). */
    fun saveToGallery(context: Context, bmp: Bitmap, fileName: String): android.net.Uri? {
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/OctoBot")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            uri
        }.getOrNull()
    }

    /** Launches the system share sheet with the card + a text caption. */
    fun share(context: Context, question: Question, answerer: User) {
        val bmp = render(question, answerer)
        val uri = saveToGallery(context, bmp, "octobot-${answerer.username}-${question.id.take(8)}") ?: return
        val text = "\"${question.text}\" — ${answerer.displayName} answered on OctoBot 🐙\n" +
            "Ask me anything: ${askPageUrl(answerer.username)}"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share this answer"))
    }
}
