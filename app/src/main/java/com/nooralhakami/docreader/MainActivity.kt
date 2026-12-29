package com.nooralhakami.docreader

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nooralhakami.docreader.data.AppContainer
import com.nooralhakami.docreader.data.DocumentFormat
import com.nooralhakami.docreader.data.ReaderPreferences
import com.nooralhakami.docreader.ui.library.LibraryScreen
import com.nooralhakami.docreader.ui.library.LibraryViewModel
import com.nooralhakami.docreader.ui.markdown.MarkdownReaderScreen
import com.nooralhakami.docreader.ui.markdown.MarkdownReaderViewModel
import com.nooralhakami.docreader.ui.pdf.PdfReaderScreen
import com.nooralhakami.docreader.ui.pdf.PdfReaderViewModel
import com.nooralhakami.docreader.ui.text.TextReaderScreen
import com.nooralhakami.docreader.ui.text.TextReaderViewModel
import com.nooralhakami.docreader.ui.theme.DocReaderTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val incomingDocument = MutableStateFlow<Pair<String, DocumentFormat>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as DocReaderApp).container

        handleIncomingIntent(intent, container)

        setContent {
            val prefs by container.preferencesRepository.preferences
                .collectAsStateWithLifecycle(initialValue = ReaderPreferences())
            val pendingDoc by incomingDocument.collectAsStateWithLifecycle()

            DocReaderTheme(
                readerTheme = prefs.theme,
                useDynamicColor = prefs.useDynamicColor,
            ) {
                DocReaderNavGraph(
                    container = container,
                    pendingExternalDoc = pendingDoc,
                    onConsumeExternalDoc = { incomingDocument.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val container = (application as DocReaderApp).container
        handleIncomingIntent(intent, container)
    }

    private fun handleIncomingIntent(intent: Intent?, container: AppContainer) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }
        if (uri == null) return

        lifecycleScope.launch {
            val entity = container.libraryRepository.registerPickedFile(uri, intent.type) ?: return@launch
            val fmt = try {
                DocumentFormat.valueOf(entity.format)
            } catch (_: Exception) {
                DocumentFormat.TEXT
            }
            incomingDocument.value = entity.uri to fmt
        }
    }
}

@Composable
private fun DocReaderNavGraph(
    container: AppContainer,
    pendingExternalDoc: Pair<String, DocumentFormat>?,
    onConsumeExternalDoc: () -> Unit,
) {
    val navController = rememberNavController()

    fun navigateToReader(uriString: String, format: DocumentFormat) {
        val encoded = Uri.encode(uriString)
        val route = when (format) {
            DocumentFormat.PDF -> "pdf/$encoded"
            DocumentFormat.MARKDOWN -> "md/$encoded"
            DocumentFormat.TEXT -> "txt/$encoded"
        }
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(pendingExternalDoc) {
        val target = pendingExternalDoc ?: return@LaunchedEffect
        navigateToReader(target.first, target.second)
        onConsumeExternalDoc()
    }

    NavHost(navController = navController, startDestination = "library") {
        composable("library") {
            val vm: LibraryViewModel = viewModel(
                factory = simpleFactory {
                    LibraryViewModel(container.libraryRepository, container.preferencesRepository)
                },
            )
            LibraryScreen(
                viewModel = vm,
                onOpenDocument = { doc ->
                    val fmt = try {
                        DocumentFormat.valueOf(doc.format)
                    } catch (_: Exception) {
                        DocumentFormat.TEXT
                    }
                    navigateToReader(doc.uri, fmt)
                },
            )
        }

        composable(
            route = "pdf/{uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
        ) { backStackEntry ->
            val encoded = backStackEntry.arguments?.getString("uri").orEmpty()
            val decoded = Uri.decode(encoded)
            val context = navController.context
            val vm: PdfReaderViewModel = viewModel(
                key = "pdf_$decoded",
                factory = simpleFactory {
                    PdfReaderViewModel(
                        context = context,
                        uriString = decoded,
                        libraryRepo = container.libraryRepository,
                        prefsRepo = container.preferencesRepository,
                        safHelper = container.safHelper,
                    )
                },
            )
            PdfReaderScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        composable(
            route = "md/{uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
        ) { backStackEntry ->
            val encoded = backStackEntry.arguments?.getString("uri").orEmpty()
            val decoded = Uri.decode(encoded)
            val vm: MarkdownReaderViewModel = viewModel(
                key = "md_$decoded",
                factory = simpleFactory {
                    MarkdownReaderViewModel(
                        uriString = decoded,
                        libraryRepo = container.libraryRepository,
                        prefsRepo = container.preferencesRepository,
                        safHelper = container.safHelper,
                    )
                },
            )
            MarkdownReaderScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }

        composable(
            route = "txt/{uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
        ) { backStackEntry ->
            val encoded = backStackEntry.arguments?.getString("uri").orEmpty()
            val decoded = Uri.decode(encoded)
            val vm: TextReaderViewModel = viewModel(
                key = "txt_$decoded",
                factory = simpleFactory {
                    TextReaderViewModel(
                        uriString = decoded,
                        libraryRepo = container.libraryRepository,
                        prefsRepo = container.preferencesRepository,
                        safHelper = container.safHelper,
                    )
                },
            )
            TextReaderScreen(viewModel = vm, onBack = { navController.popBackStack() })
        }
    }
}

private inline fun <reified VM : ViewModel> simpleFactory(crossinline creator: () -> VM): ViewModelProvider.Factory {
    return object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = creator() as T
    }
}
