package com.nooralhakami.docreader.data

import android.content.Context

/**
 * Lightweight manual dependency injection container.
 * Chosen over Hilt/Dagger to keep APK size small, builds fast, and code easy to navigate.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: ReaderDatabase by lazy { ReaderDatabase.create(appContext) }
    val safHelper: SafDocumentHelper by lazy { SafDocumentHelper(appContext) }
    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(database.readerDao(), safHelper)
    }
    val preferencesRepository: ReaderPreferencesRepository by lazy {
        ReaderPreferencesRepository(appContext)
    }
}
