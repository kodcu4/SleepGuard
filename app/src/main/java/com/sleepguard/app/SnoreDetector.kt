
package com.sleepguard.app

import android.content.Context
import com.google.mediapipe.tasks.audio.audioclassifier.AudioClassifier
import com.google.mediapipe.tasks.components.containers.AudioData
import com.google.mediapipe.tasks.core.BaseOptions

class SnoreDetector(context: Context) : AutoCloseable {

    private val classifier = AudioClassifier.createFromOptions(
        context,
        AudioClassifier.AudioClassifierOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath("yamnet.tflite")
                    .build()
            )
            .setMaxResults(521)
            .build()
    )

    data class Detection(
        val label: String,
        val confidence: Float,
        val snoreScore: Float,
        val isSnoring: Boolean
    )

    fun analyze(samples: ShortArray): Detection {

        require(samples.isNotEmpty())

        val floats = FloatArray(samples.size) {
            samples[it] / 32768f
        }

        val format = AudioData.AudioDataFormat.builder()
            .setNumOfChannels(1)
            .setSampleRate(16000f)
            .build()

        val audioData = AudioData.create(
            format,
            floats.size
        )

        audioData.load(floats)

        val result = classifier.classify(audioData)

        val categories = result.classificationResults()
            .flatMap { it.classifications() }
            .flatMap { it.categories() }

        val best = categories.maxByOrNull { it.score() }

        val snoreScore = categories
            .filter {
                it.categoryName().contains(
                    "Snoring",
                    ignoreCase = true
                )
            }
            .maxOfOrNull { it.score() } ?: 0f

        return Detection(
            label = best?.categoryName() ?: "Unknown",
            confidence = best?.score() ?: 0f,
            snoreScore = snoreScore,
            isSnoring = snoreScore >= 0.80f &&
    best?.categoryName()?.equals(
        "Snoring", ignoreCase = true
    ) == true
        )
    }

    override fun close() {
        classifier.close()
    }
}
