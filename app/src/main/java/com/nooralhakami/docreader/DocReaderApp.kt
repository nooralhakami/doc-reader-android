package com.nooralhakami.docreader

import android.app.Application
import com.nooralhakami.docreader.data.AppContainer

/**
 * Application entry point holding the lazy manual DI [AppContainer].
 * No SDK initializers, no Firebase, no analytics, no heavy cold-start work.
 */
class DocReaderApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
