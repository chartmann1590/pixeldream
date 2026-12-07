package com.hartmann.pixeldream.gallery

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hartmann.pixeldream.analytics.Analytics
import com.hartmann.pixeldream.data.generation.GenerationEntity
import com.hartmann.pixeldream.data.generation.GenerationRepository
import com.hartmann.pixeldream.data.generation.RoomGenerationRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: GenerationRepository = RoomGenerationRepository(application)

    val generations: StateFlow<List<GenerationEntity>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(generation: GenerationEntity) {
        viewModelScope.launch {
            repository.delete(generation.id)
            java.io.File(generation.imageFilePath).delete()
            generation.thumbnailPath?.let { java.io.File(it).delete() }
        }
    }

    /**
     * Reports a generated image: tells the developer privately (reason, model and the start of
     * the prompt; never the image), blocks the same prompt on this phone, and removes the image.
     */
    fun reportAndRemove(generation: GenerationEntity, reason: String) {
        Analytics.contentReported(reason)
        Analytics.generatedContentReport(reason, generation.modelVersion, generation.originalPrompt)
        ReportedPrompts.add(getApplication(), generation.originalPrompt)
        ReportedPrompts.add(getApplication(), generation.enhancedPrompt)
        viewModelScope.launch {
            repository.flag(generation.id, reason)
            delete(generation)
        }
    }
}
