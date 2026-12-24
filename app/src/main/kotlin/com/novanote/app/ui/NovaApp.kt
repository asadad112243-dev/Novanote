package com.novanote.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.novanote.app.AppContainer
import com.novanote.app.ui.components.ComingSoon
import com.novanote.app.ui.screens.AiStudioScreen
import com.novanote.app.ui.screens.EditorScreen
import com.novanote.app.ui.screens.DocumentViewerScreen
import com.novanote.app.ui.screens.HomeScreen
import com.novanote.app.ui.screens.LibraryScreen
import com.novanote.app.ui.screens.ModelManagerScreen
import com.novanote.app.ui.screens.NotebookDetailScreen
import com.novanote.app.ui.screens.NotebooksScreen
import com.novanote.app.ui.screens.OnboardingScreen
import com.novanote.app.ui.screens.QuizScreen
import com.novanote.app.ui.screens.ReviewScreen
import com.novanote.app.ui.screens.StudyScreen
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.viewmodels.ChatViewModel
import com.novanote.app.ui.viewmodels.BookViewModel
import com.novanote.app.ui.viewmodels.DocumentViewModel
import com.novanote.app.ui.viewmodels.EditorViewModel
import com.novanote.app.ui.viewmodels.LibraryViewModel
import com.novanote.app.ui.viewmodels.HomeViewModel
import com.novanote.app.ui.viewmodels.ModelsViewModel
import com.novanote.app.ui.viewmodels.NotebooksViewModel
import com.novanote.app.ui.viewmodels.PagesViewModel
import com.novanote.app.ui.viewmodels.QuizViewModel
import com.novanote.app.ui.viewmodels.ReviewViewModel
import com.novanote.app.ui.viewmodels.StudyViewModel
import com.novanote.app.ui.viewmodels.vmOf

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Outlined.Home),
    Notebook("Notebook", Icons.Outlined.Book),
    Library("Library", Icons.Outlined.Folder),
    AiStudio("AI Studio", Icons.Outlined.AutoAwesome),
    Study("Study", Icons.Outlined.School),
}

@Composable
fun NovaApp(container: AppContainer) {
    val nav = rememberNavController()
    val start = if (container.prefs.getBoolean("onboarded", false)) "main" else "onboarding"
    val finishOnboarding = {
        container.prefs.edit().putBoolean("onboarded", true).apply()
        nav.navigate("main") { popUpTo("onboarding") { inclusive = true } }
    }

    NavHost(nav, startDestination = start, modifier = Modifier.background(NovaColors.Ink)) {
        composable("onboarding") {
            OnboardingScreen(onNext = { finishOnboarding() }, onSkip = { finishOnboarding() })
        }
        composable("main") {
            MainScaffold(
                container,
                onOpenNotebook = { nav.navigate("notebook/$it") },
                onOpenPage = { nav.navigate("editor/$it") },
                onManageModels = { nav.navigate("models") },
                onOpenDocument = { nav.navigate("document/$it") },
                onReview = { nav.navigate("review") },
                onPracticeTopic = { nav.navigate("review?topic=${android.net.Uri.encode(it)}") },
                onQuiz = { nav.navigate("quiz") },
            )
        }
        composable("document/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm = vmOf("document$id") { DocumentViewModel(container.documents, id) }
            val book = vmOf("book$id") {
                BookViewModel(id, container.documents, container.books, container.indexer, container.summarizer, container.cardService, container.modelManager)
            }
            DocumentViewerScreen(
                vm, book,
                onAsk = { container.askRequest.value = id; nav.popBackStack() },
                onBack = { nav.popBackStack() },
            )
        }
        composable(
            "review?topic={topic}",
            arguments = listOf(navArgument("topic") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            val topic = entry.arguments?.getString("topic")
            val vm = vmOf("review-${topic ?: "all"}") { ReviewViewModel(container.flashcards, topic) }
            ReviewScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("quiz") {
            val vm = vmOf("quiz") { QuizViewModel(container.flashcards) }
            QuizScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("models") {
            val vm = vmOf("models") { ModelsViewModel(container.modelManager) }
            ModelManagerScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("notebook/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm = vmOf("pages$id") { PagesViewModel(container.repository, id) }
            NotebookDetailScreen(vm, onBack = { nav.popBackStack() }, onOpenPage = { nav.navigate("editor/$it") })
        }
        composable("editor/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm = vmOf("editor$id") { EditorViewModel(container.repository, container.appScope, id) }
            EditorScreen(vm, onBack = { nav.popBackStack() })
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MainScaffold(
    container: AppContainer,
    onOpenNotebook: (Long) -> Unit,
    onOpenPage: (Long) -> Unit,
    onManageModels: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onReview: () -> Unit,
    onPracticeTopic: (String) -> Unit,
    onQuiz: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val homeVm = vmOf("home") { HomeViewModel(container.repository) }
    val notebooksVm = vmOf("notebooks") { NotebooksViewModel(container.repository) }
    val libraryVm = vmOf("library") { LibraryViewModel(container.documents, container.pdfImporter) }
    val studyVm = vmOf("study") { StudyViewModel(container.flashcards, container.repository, container.modelManager, container.profile, container.books) }
    val chatVm = vmOf("chat") { ChatViewModel(container.modelManager, container.documents, container.retriever, container.books, container.profile, container.flashcards) }
    val recent by homeVm.recent.collectAsStateWithLifecycle()
    val askDoc by container.askRequest.collectAsStateWithLifecycle()
    val docs by chatVm.documents.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(askDoc, docs) {
        val id = askDoc ?: return@LaunchedEffect
        docs.firstOrNull { it.id == id }?.let {
            chatVm.setScope(it)
            tab = Tab.AiStudio.ordinal
            container.askRequest.value = null
        }
    }

    // While the keyboard is open the tab bar is hidden behind it, but its space would still be reserved and
    // the screen's own keyboard padding would add to it: that was the empty gap above the keyboard.
    val keyboardOpen = WindowInsets.isImeVisible
    Scaffold(
        containerColor = NovaColors.Ink,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!keyboardOpen) NavigationBar(containerColor = NovaColors.Ink, contentColor = Color.White) {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = NovaColors.Ember,
                            indicatorColor = NovaColors.Rust,
                            unselectedIconColor = NovaColors.TextSecondary,
                            unselectedTextColor = NovaColors.TextSecondary,
                        ),
                    )
                }
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when (Tab.entries[tab]) {
                Tab.Home -> HomeScreen(
                    recentPages = recent,
                    onOpenNotebooks = { tab = Tab.Notebook.ordinal },
                    onOpenAiStudio = { tab = Tab.AiStudio.ordinal },
                    onOpenPage = onOpenPage,
                )
                Tab.Notebook -> NotebooksScreen(notebooksVm, onOpenNotebook, onOpenPage)
                Tab.Library -> LibraryScreen(libraryVm, onOpenDocument)
                Tab.AiStudio -> AiStudioScreen(chatVm, onManageModels)
                Tab.Study -> StudyScreen(
                    studyVm, onReview, onQuiz,
                    onPracticeTopic = onPracticeTopic,
                    onAskTutor = { topic ->
                        chatVm.setScope(null)
                        chatVm.send("Explain $topic simply, with an example.")
                        tab = Tab.AiStudio.ordinal
                    },
                )
            }
        }
    }
}
