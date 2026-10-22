package com.scamurai.app.feature.offline.data

import android.os.Handler
import android.os.Looper
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions

class OfflineTranslationService {
    private val modelManager = RemoteModelManager.getInstance()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeTranslators = mutableMapOf<String, Translator>()

    fun isModelDownloaded(languageCode: String, callback: (Boolean) -> Unit) {
        val model = TranslateRemoteModel.Builder(languageCode).build()
        modelManager.isModelDownloaded(model)
            .addOnSuccessListener { downloaded ->
                mainHandler.post { callback(downloaded) }
            }
            .addOnFailureListener {
                mainHandler.post { callback(false) }
            }
    }

    fun downloadModel(
        languageCode: String,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        val model = TranslateRemoteModel.Builder(languageCode).build()
        val conditions = DownloadConditions.Builder().build()
        modelManager.download(model, conditions)
            .addOnSuccessListener {
                mainHandler.post { onSuccess() }
            }
            .addOnFailureListener { error ->
                mainHandler.post { onFailure(error) }
            }
    }

    fun deleteModel(
        languageCode: String,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        val model = TranslateRemoteModel.Builder(languageCode).build()
        modelManager.deleteDownloadedModel(model)
            .addOnSuccessListener {
                // Clear cached translator if any
                synchronized(activeTranslators) {
                    activeTranslators.entries.removeIf { it.key.contains(languageCode) }
                }
                mainHandler.post { onSuccess() }
            }
            .addOnFailureListener { error ->
                mainHandler.post { onFailure(error) }
            }
    }

    fun getDownloadedModelCodes(callback: (Set<String>) -> Unit) {
        modelManager.getDownloadedModels(TranslateRemoteModel::class.java)
            .addOnSuccessListener { models ->
                val codes = models.map { it.language }.toSet()
                mainHandler.post { callback(codes) }
            }
            .addOnFailureListener {
                mainHandler.post { callback(emptySet()) }
            }
    }

    fun translate(
        text: String,
        sourceLang: String,
        targetLang: String,
        onSuccess: (String) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        if (text.isBlank()) {
            onSuccess("")
            return
        }

        // Check if both models are downloaded first to guarantee offline availability
        val sourceModel = TranslateRemoteModel.Builder(sourceLang).build()
        val targetModel = TranslateRemoteModel.Builder(targetLang).build()

        modelManager.isModelDownloaded(sourceModel).addOnSuccessListener { sourceDownloaded ->
            if (!sourceDownloaded) {
                mainHandler.post {
                    onFailure(IllegalStateException("Offline model for '$sourceLang' is not downloaded. Download it to translate offline."))
                }
                return@addOnSuccessListener
            }

            modelManager.isModelDownloaded(targetModel).addOnSuccessListener { targetDownloaded ->
                if (!targetDownloaded) {
                    mainHandler.post {
                        onFailure(IllegalStateException("Offline model for '$targetLang' is not downloaded. Download it to translate offline."))
                    }
                    return@addOnSuccessListener
                }

                // Both models are locally present on the device! Perform on-device translation
                val translatorKey = "$sourceLang->$targetLang"
                val translator: Translator = synchronized(activeTranslators) {
                    activeTranslators.getOrPut(translatorKey) {
                        val options = TranslatorOptions.Builder()
                            .setSourceLanguage(sourceLang)
                            .setTargetLanguage(targetLang)
                            .build()
                        Translation.getClient(options)
                    }
                }

                translator.translate(text)
                    .addOnSuccessListener { translatedText ->
                        mainHandler.post { onSuccess(translatedText) }
                    }
                    .addOnFailureListener { error ->
                        mainHandler.post { onFailure(error) }
                    }
            }.addOnFailureListener { err ->
                mainHandler.post { onFailure(err) }
            }
        }.addOnFailureListener { err ->
            mainHandler.post { onFailure(err) }
        }
    }

    fun cleanup() {
        synchronized(activeTranslators) {
            for (translator in activeTranslators.values) {
                translator.close()
            }
            activeTranslators.clear()
        }
    }

    companion object {
        fun getLanguageDisplayName(code: String): String {
            return when (code.lowercase()) {
                "en" -> "English"
                "hi" -> "Hindi (हिन्दी)"
                "mr" -> "Marathi (मराठी)"
                "bn" -> "Bengali (বাংলা)"
                "gu" -> "Gujarati (ગુજરાતી)"
                "kn" -> "Kannada (ಕನ್ನಡ)"
                "ta" -> "Tamil (தமிழ்)"
                "te" -> "Telugu (తెలుగు)"
                "ur" -> "Urdu (اردو)"
                else -> code.uppercase()
            }
        }
    }
}
