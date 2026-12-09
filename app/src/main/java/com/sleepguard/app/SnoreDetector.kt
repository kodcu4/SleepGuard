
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
        val isSnoring: Boolean,
        val breathingScore: Float = 0f,
        val rawSnoreScore: Float = 0f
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

        val frames = result.classificationResults()

        val categories = frames
            .flatMap { it.classifications() }
            .flatMap { it.categories() }

        val best = categories.maxByOrNull {
            it.score()
        }

        var rawSnoreScore = 0f
        var breathingScore = 0f
        var filteredSnoreScore = 0f

        for (frame in frames) {

            val frameCategories = frame.classifications()
                .flatMap { it.categories() }

            fun getScore(vararg names: String): Float {

                return frameCategories
                    .filter { category ->
                        names.any { name ->
                            category.categoryName()
                                .equals(name, ignoreCase = true)
                        }
                    }
                    .maxOfOrNull { it.score() } ?: 0f
            }

            val snore = getScore("Snoring")

            val breathing = getScore("Breathing")

            val otherSound = getScore(
                "Speech",
                "Cough",
                "Sneeze",
                "Laugh",
                "Gasp",
                "Wheeze",
                "Sniff",
                "Snort",
                "Music"
            )

            rawSnoreScore = maxOf(
                rawSnoreScore,
                snore
            )

            breathingScore = maxOf(
                breathingScore,
                breathing
            )

            val passesBreathingFilter =
                snore >= breathing + 0.12f

            val passesOtherSoundFilter =
                snore >= otherSound + 0.08f

            val passesMinimumScore =
                snore >= 0.30f

            if (
                passesBreathingFilter &&
                passesOtherSoundFilter &&
                passesMinimumScore
            ) {

                filteredSnoreScore = maxOf(
                    filteredSnoreScore,
                    snore
                )
            }
        }

        val label = when {

            filteredSnoreScore >= 0.30f ->
                "Snoring"

            breathingScore >= 0.25f &&
                breathingScore >= rawSnoreScore ->
                "Breathing"

            best?.categoryName()?.equals(
                "Snoring",
                ignoreCase = true
            ) == true ->
                "Belirsiz ses"

            else ->
                best?.categoryName() ?: "Unknown"
        }

        return Detection(
            label = label,
            confidence = best?.score() ?: 0f,
            snoreScore = filteredSnoreScore,
            isSnoring = filteredSnoreScore >= 0.45f,
            breathingScore = breathingScore,
            rawSnoreScore = rawSnoreScore
        )
    }

    override fun close() {

        classifier.close()
    }
}
