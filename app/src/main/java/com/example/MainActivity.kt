package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AiProductionService
import com.example.data.ProjectRepository
import com.example.firebase.configureAppCheck
import com.example.ui.AuthScreen
import com.example.ui.PipelineScreen
import com.example.ui.SkillsMatrixScreen
import com.example.ui.StagePlayerScreen
import com.example.ui.StudioScreen
import com.example.ui.attemptAutoSignIn
import com.example.ui.signOut
import com.example.ui.theme.AnimForgeTheme
import com.example.viewmodel.StudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class StudioTab(val labelRes: Int, val tag: String) {
    STUDIO(R.string.nav_studio, "nav_studio"),
    STAGE(R.string.nav_stage, "nav_stage"),
    PIPELINE(R.string.nav_pipeline, "nav_pipeline"),
    SKILLS(R.string.nav_skills, "nav_skills")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            AnimForgeTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent()
                }
            }
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        key(uid) {
            MainStudioShell(
                currentUserId = uid,
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}

@Composable
fun MainStudioShell(
    currentUserId: String,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: StudioViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StudioViewModel(
                    repository = ProjectRepository(db),
                    aiService = AiProductionService(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val selectedProject by viewModel.selectedProject.collectAsStateWithLifecycle()
    val productionState by viewModel.productionState.collectAsStateWithLifecycle()
    val uploadedAudio by viewModel.uploadedAudio.collectAsStateWithLifecycle()
    val audioImportLoading by viewModel.audioImportLoading.collectAsStateWithLifecycle()
    val mp4RenderState by viewModel.mp4RenderState.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(StudioTab.STUDIO) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(actionMessage) {
        val msg = actionMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    if (currentTab != StudioTab.STUDIO) {
        BackHandler { currentTab = StudioTab.STUDIO }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        StudioTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { TabIcon(tab) },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        StudioTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { TabIcon(tab) },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                when (currentTab) {
                    StudioTab.STUDIO -> StudioScreen(
                        projectsState = projectsState,
                        selectedProject = selectedProject,
                        productionState = productionState,
                        uploadedAudio = uploadedAudio,
                        audioImportLoading = audioImportLoading,
                        onGenerateNarration = { masterPrompt, prevEp ->
                            viewModel.generateNarrationFromMasterPrompt(masterPrompt, prevEp)
                        },
                        onAudioPicked = { uri ->
                            viewModel.importNarratorAudio(context, uri)
                        },
                        onProduceVideoNow = {
                            currentTab = StudioTab.STAGE
                        },
                        onSelectProject = { ep ->
                            viewModel.selectProject(ep)
                        },
                        onDeleteProject = { viewModel.deleteProject(it) },
                        onDismissProductionError = { viewModel.clearProductionError() },
                        onCopiedNarration = {
                            viewModel.notifyMessage("Narasi disalin! Tempel di generator suara Anda lalu unggah file audionya.")
                        },
                        onSignOut = onSignOut
                    )

                    StudioTab.STAGE -> StagePlayerScreen(
                        project = selectedProject,
                        uploadedAudio = uploadedAudio,
                        mp4RenderState = mp4RenderState,
                        onProduceMp4 = { viewModel.produceMp4Video(context) },
                        onUpdateScene = { idx, shot -> viewModel.updateSceneShot(idx, shot) },
                        onExportMessage = { msg ->
                            uiScope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        onGoToStudio = { currentTab = StudioTab.STUDIO }
                    )

                    StudioTab.PIPELINE -> PipelineScreen(
                        project = selectedProject,
                        onGoToStudio = { currentTab = StudioTab.STUDIO }
                    )

                    StudioTab.SKILLS -> SkillsMatrixScreen(
                        hasActiveProject = selectedProject != null
                    )
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: StudioTab) {
    val icon = when (tab) {
        StudioTab.STUDIO -> Icons.Default.AutoAwesome
        StudioTab.STAGE -> Icons.Default.PlayCircle
        StudioTab.PIPELINE -> Icons.Default.AccountTree
        StudioTab.SKILLS -> Icons.Default.Checklist
    }
    Icon(imageVector = icon, contentDescription = stringResource(tab.labelRes))
}
