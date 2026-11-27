package com.kaze.django.engine

/** Messenger protocol between the UI process and the two engine processes. */
object Protocol {
    // UI -> engine
    const val REGISTER = 1
    const val INPUT = 2
    const val STOP = 3
    const val RUN = 4

    // engine -> UI
    const val OUTPUT = 100
    const val STATE = 101
    const val DONE = 102

    const val KEY_TEXTS = "texts"
    const val KEY_ERRORS = "errors"
    const val KEY_TEXT = "text"
    const val KEY_STATE = "state"
    const val KEY_CODE = "code"
    const val KEY_KIND = "kind"
    const val KEY_ARGS = "args"
    const val KEY_ENV = "env"
    const val KEY_PROJECT_DIR = "projectDir"
    const val KEY_PROJECT_ID = "projectId"
    const val KEY_HOST = "host"
    const val KEY_PORT = "port"
    const val KEY_EXTRA_HOSTS = "extraHosts"
    const val KEY_TITLE = "title"
    const val KEY_STOP_LABEL = "stopLabel"
    const val KEY_CHANNEL = "channel"
}
