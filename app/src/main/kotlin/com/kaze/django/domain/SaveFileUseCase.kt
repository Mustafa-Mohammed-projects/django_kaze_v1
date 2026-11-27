package com.kaze.django.domain

import com.kaze.django.data.FileRepository
import com.kaze.django.data.TextFile
import com.kaze.django.engine.ServerController

data class SaveResult(val file: TextFile, val restarting: Boolean)

/** Saving and reloading are one business rule, so they live in one place. */
class SaveFileUseCase(private val files: FileRepository, private val server: ServerController) {
    suspend operator fun invoke(project: Project, target: TextFile, text: String): SaveResult {
        val saved = files.write(project.root, target, text) // Throws before any restart.
        return SaveResult(saved, server.reloadAfterSave(project))
    }
}
