package com.hartmann.pixeldream.model.safety

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer

/**
 * The last line of defence: every generated image is scored on the phone by an image
 * classifier (NSFWJS InceptionV3, MIT licence, converted to ONNX) before it is shown or saved.
 * Thresholds are deliberately low, so anything that looks even partly nude, sexual or
 * suggestive is thrown away. See [ImageSafetyPolicy].
 */
class NsfwImageClassifier(private val context: Context) : AutoCloseable {

    private var environment: OrtEnvironment? = null
    private var session: OrtSession? = null

    private fun ensureLoaded(): OrtSession {
        session?.let { return it }
        val env = OrtEnvironment.getEnvironment()
        val bytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
        return env.createSession(bytes, options).also {
            environment = env
            session = it
        }
    }

    /** Scores [bitmap]. Throws if the model can't run, so the caller can block the image. */
    fun score(bitmap: Bitmap): ImageSafetyScores {
        val active = ensureLoaded()
        val scaled = Bitmap.createScaledBitmap(bitmap, SIZE, SIZE, true)
        val pixels = IntArray(SIZE * SIZE)
        scaled.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        if (scaled !== bitmap) scaled.recycle()
        val input = FloatBuffer.allocate(SIZE * SIZE * 3)
        for (p in pixels) {
            input.put(((p shr 16) and 0xFF) / 255f)
            input.put(((p shr 8) and 0xFF) / 255f)
            input.put((p and 0xFF) / 255f)
        }
        input.rewind()
        val env = environment ?: error("Image check not loaded")
        OnnxTensor.createTensor(env, input, longArrayOf(1, SIZE.toLong(), SIZE.toLong(), 3)).use { tensor ->
            active.run(mapOf(active.inputNames.first() to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val out = (result[0].value as Array<FloatArray>)[0]
                check(out.size == 5) { "Unexpected image check output" }
                return ImageSafetyScores(out[0], out[1], out[2], out[3], out[4])
            }
        }
    }

    override fun close() {
        session?.close()
        session = null
    }

    private companion object {
        const val MODEL_ASSET = "safety/nsfw_inception_v3_q8.onnx"
        const val SIZE = 299
    }
}
