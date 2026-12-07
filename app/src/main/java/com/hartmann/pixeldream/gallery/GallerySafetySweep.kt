package com.hartmann.pixeldream.gallery

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.hartmann.pixeldream.data.generation.RoomGenerationRepository
import com.hartmann.pixeldream.model.safety.ImageSafetyPolicy
import com.hartmann.pixeldream.model.safety.NsfwImageClassifier
import java.io.File
import kotlinx.coroutines.flow.first

/**
 * Pictures made before the image check existed are checked once with it; any that fail are
 * removed from the gallery and the phone. Runs again whenever [VERSION] goes up.
 */
object GallerySafetySweep {
    private const val VERSION = 1
    private const val PREFS = "safety_sweep"

    suspend fun runIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt("version", 0) >= VERSION) return
        val repository = RoomGenerationRepository(context)
        var removed = 0
        NsfwImageClassifier(context).use { checker ->
            // If the check itself can't run, try again next launch rather than clearing the gallery.
            val probe = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
            checker.score(probe)
            probe.recycle()
            for (generation in repository.observeAll().first()) {
                val file = File(generation.imageFilePath)
                val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                val safe = bitmap != null && runCatching { ImageSafetyPolicy.isSafe(checker.score(bitmap)) }
                    .getOrDefault(false)
                bitmap?.recycle()
                if (!safe) {
                    repository.delete(generation.id)
                    file.delete()
                    generation.thumbnailPath?.let { File(it).delete() }
                    removed++
                }
            }
        }
        Log.i("GallerySafetySweep", "Checked the gallery; removed $removed pictures")
        prefs.edit().putInt("version", VERSION).apply()
    }
}
