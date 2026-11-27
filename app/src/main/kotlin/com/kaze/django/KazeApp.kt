package com.kaze.django

import android.app.Application
import com.kaze.django.data.FileRepository
import com.kaze.django.data.ProjectRepository
import com.kaze.django.data.SettingsRepository
import com.kaze.django.domain.SaveFileUseCase
import com.kaze.django.engine.CommandRunner
import com.kaze.django.engine.ServerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency injection. */
class AppContainer(app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(app)
    val projects = ProjectRepository(app)
    val files = FileRepository()
    val server = ServerController(app, scope)
    val commands = CommandRunner(app, scope)
    val saveFile = SaveFileUseCase(files, server)
}

class KazeApp : Application() {
    // Lazy: the engine processes also create an Application and must stay lightweight.
    val container by lazy { AppContainer(this) }
}
