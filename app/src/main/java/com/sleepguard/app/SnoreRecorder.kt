
package com.sleepguard.app

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SnoreRecorder(context: Context) {

    private val folder = File(
        context.filesDir,
        "snore_recordings"
    ).apply {
        mkdirs()
    }

    fun save(samples: ShortArray): File {

        val file = File(
            folder,
            "snore_${System.currentTimeMillis()}.wav"
        )

        val dataSize = samples.size * 2

        val header = ByteBuffer.allocate(44)
            .order(ByteOrder.LITTLE_ENDIAN)

        header.put("RIFF".toByteArray())
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(1.toShort())
        header.putShort(1.toShort())
        header.putInt(16000)
        header.putInt(32000)
        header.putShort(2.toShort())
        header.putShort(16.toShort())
        header.put("data".toByteArray())
        header.putInt(dataSize)

        val audio = ByteBuffer.allocate(dataSize)
            .order(ByteOrder.LITTLE_ENDIAN)

        for (sample in samples) {
            audio.putShort(sample)
        }

        FileOutputStream(file).use { output ->
            output.write(header.array())
            output.write(audio.array())
        }

        return file
    }

    fun getRecordings(): List<File> {

        return folder.listFiles()
            ?.filter { it.extension == "wav" }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun deleteRecording(file: File): Boolean {

        if (file.parentFile != folder) {
            return false
        }

        return file.delete()
    }
}
