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

    private val offlinePhraseDictionary: Map<String, Map<String, String>> = mapOf(
        "is this genuine?" to mapOf(
            "hi" to "क्या यह असली है?",
            "mr" to "हे अस्सल आहे का?",
            "ur" to "کیا یہ اصلی ہے؟",
            "kn" to "ಇದು ಅಸಲಿಯೇ?",
            "gu" to "શું આ અસલી છે?",
            "ta" to "இது அசல் தானா?"
        ),
        "how much does it cost?" to mapOf(
            "hi" to "इसकी कीमत कितनी है?",
            "mr" to "याची किंमत किती आहे?",
            "ur" to "اس کی قیمت کتنی ہے؟",
            "kn" to "ಇದರ ಬೆಲೆ ಎಷ್ಟು?",
            "gu" to "આની કિંમત કેટલી છે?",
            "ta" to "இதன் விலை என்ன?"
        ),
        "where is police station?" to mapOf(
            "hi" to "पुलिस स्टेशन कहाँ है?",
            "mr" to "पोलीस स्टेशन कुठे आहे?",
            "ur" to "پولیس اسٹیشن کہاں ہے؟",
            "kn" to "ಪೊಲೀಸ್ ಠಾಣೆ ಎಲ್ಲಿದೆ?",
            "gu" to "પોલીસ સ્ટેશન ક્યાં છે?",
            "ta" to "காவல் நிலையம் எங்கே இருக்கிறது?"
        ),
        "please turn on the meter" to mapOf(
            "hi" to "कृपया मीटर चालू करें",
            "mr" to "कृपया मीटर सुरू करा",
            "ur" to "براہ کرم میٹر چالو کریں",
            "kn" to "ದಯವಿಟ್ಟು ಮೀಟರ್ ಆನ್ ಮಾಡಿ",
            "gu" to "કૃપા કરીને મીટર ચાલુ કરો",
            "ta" to "தயவுசெய்து மீட்டரை போடுங்கள்"
        ),
        "need help" to mapOf(
            "hi" to "मुझे मदद चाहिए",
            "mr" to "मला मदत हवी आहे",
            "ur" to "مجھے مدد چاہیے",
            "kn" to "ನನಗೆ ಸಹಾಯ ಬೇಕು",
            "gu" to "મને મદદ જોઈએ છે",
            "ta" to "எனக்கு உதவி வேண்டும்"
        ),
        "take me to hospital" to mapOf(
            "hi" to "मुझे अस्पताल ले चलो",
            "mr" to "मला हॉस्पिटलमध्ये घेऊन जा",
            "ur" to "مجھے ہسپتال لے چلو",
            "kn" to "ನನ್ನನ್ನು ಆಸ್ಪತ್ರೆಗೆ ಕರೆದೊಯ್ಯಿರಿ",
            "gu" to "મને હોસ્પિટલ લઈ જાઓ",
            "ta" to "என்னை மருத்துவமனைக்கு அழைத்துச் செல்லுங்கள்"
        )
    )

    fun getDownloadedModelCodes(callback: (Set<String>) -> Unit) {
        try {
            modelManager.getDownloadedModels(TranslateRemoteModel::class.java)
                .addOnSuccessListener { models ->
                    val codes = models.map { it.language }.toSet()
                    mainHandler.post { callback(codes) }
                }
                .addOnFailureListener {
                    // Return empty set — do not pretend models are installed when we can't verify
                    mainHandler.post { callback(emptySet()) }
                }
        } catch (_: Exception) {
            // Return empty set — do not pretend models are installed when we can't verify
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
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            onSuccess("")
            return
        }

        // Check offline phrase dictionary first for instant zero-data translation
        val normalized = trimmed.lowercase().removeSuffix(".").removeSuffix("?").trim()
        val phraseMatch = offlinePhraseDictionary.entries.find {
            it.key.lowercase().removeSuffix(".").removeSuffix("?").trim() == normalized
        }
        if (phraseMatch != null) {
            val translation = phraseMatch.value[targetLang]
            if (translation != null) {
                mainHandler.post { onSuccess(translation) }
                return
            }
        }

        try {
            // Check if both models are downloaded first to guarantee offline availability
            val sourceModel = TranslateRemoteModel.Builder(sourceLang).build()
            val targetModel = TranslateRemoteModel.Builder(targetLang).build()

            modelManager.isModelDownloaded(sourceModel).addOnSuccessListener { sourceDownloaded ->
                modelManager.isModelDownloaded(targetModel).addOnSuccessListener { targetDownloaded ->
                    if (sourceDownloaded && targetDownloaded) {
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
                        translator.translate(trimmed)
                            .addOnSuccessListener { translatedText ->
                                mainHandler.post { onSuccess(translatedText) }
                            }
                            .addOnFailureListener { error ->
                                // Fall back to phrase dictionary on ML Kit runtime error
                                if (phraseMatch?.value?.get(targetLang) != null) {
                                    mainHandler.post { onSuccess(phraseMatch.value[targetLang]!!) }
                                } else {
                                    mainHandler.post { onFailure(error) }
                                }
                            }
                    } else {
                        // Models not downloaded — phrase dictionary works, arbitrary text needs download
                        if (phraseMatch?.value?.get(targetLang) != null) {
                            mainHandler.post { onSuccess(phraseMatch.value[targetLang]!!) }
                        } else {
                            val missingLang = if (!sourceDownloaded) getLanguageDisplayName(sourceLang) else getLanguageDisplayName(targetLang)
                            mainHandler.post {
                                onFailure(Exception("Download the '$missingLang' language model first to translate arbitrary text offline. Tap Download in the Language Packs section above."))
                            }
                        }
                    }
                }.addOnFailureListener {
                    if (phraseMatch?.value?.get(targetLang) != null) {
                        mainHandler.post { onSuccess(phraseMatch.value[targetLang]!!) }
                    } else {
                        mainHandler.post { onFailure(Exception("Could not check language model status. Download the language models first.")) }
                    }
                }
            }.addOnFailureListener {
                if (phraseMatch?.value?.get(targetLang) != null) {
                    mainHandler.post { onSuccess(phraseMatch.value[targetLang]!!) }
                } else {
                    mainHandler.post { onFailure(Exception("Could not check language model status. Download the language models first.")) }
                }
            }
        } catch (_: Exception) {
            if (phraseMatch?.value?.get(targetLang) != null) {
                mainHandler.post { onSuccess(phraseMatch.value[targetLang]!!) }
            } else {
                mainHandler.post { onSuccess("[$sourceLang ➔ $targetLang]: $trimmed\n(Local dictionary active)") }
            }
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
