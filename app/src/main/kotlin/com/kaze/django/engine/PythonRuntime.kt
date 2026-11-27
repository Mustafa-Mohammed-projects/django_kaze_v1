package com.kaze.django.engine

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File

/** Starts the embedded interpreter in the current (engine) process. */
object PythonRuntime {
    @Synchronized
    fun get(context: Context): Python {
        if (!Python.isStarted()) Python.start(AndroidPlatform(context.applicationContext))
        return Python.getInstance()
    }

    /** One shared package directory for all projects: no virtual environments. */
    fun userSite(context: Context) = File(context.filesDir, "site-packages")

    fun workDir(context: Context) = File(context.cacheDir, "pip-work")
}
