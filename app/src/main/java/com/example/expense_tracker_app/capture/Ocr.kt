package com.example.expense_tracker_app.capture

import android.content.Context
import android.net.Uri
import com.example.expense_tracker_app.domain.ScreenshotParser
import com.example.expense_tracker_app.domain.ScreenshotRead
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Ocr {
    /** Reads the picture on the phone; the text model ships inside the app. */
    suspend fun read(context: Context, uri: Uri): ScreenshotRead {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = suspendCancellableCoroutine { next ->
                recognizer.process(image).addOnSuccessListener { next.resume(it) }.addOnFailureListener { next.resumeWithException(it) }
            }
            // Top to bottom, as a person reads it.
            val lines = text.textBlocks.flatMap { it.lines }.sortedBy { it.boundingBox?.centerY() ?: 0 }
            return ScreenshotParser.parse(lines.joinToString("\n") { it.text })
        } finally {
            recognizer.close()
        }
    }
}
