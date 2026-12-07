package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.auth.observeCurrentUser
import com.example.data.ai.FirebaseAiRepository
import com.example.data.firestore.ChatHistoryRepository
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.ThemePreference
import com.example.data.network.NetworkMonitor
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.chat.ConversationWorkspaceScreen
import com.example.ui.theme.SmartConversationsTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)

        // STEP 2: Initialize edge-to-edge Compose UI
        enableEdgeToEdge()
        setContent {
            SmartConversationsRoot()
        }
    }
}

@Composable
fun SmartConversationsRoot() {
    val context = LocalContext.current
    val preferencesRepository = remember(context) { UserPreferencesRepository(context) }
    val appPreferences by preferencesRepository.preferencesFlow.collectAsStateWithLifecycle(
        initialValue = AppPreferences()
    )
    val darkTheme = when (appPreferences.themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    SmartConversationsTheme(darkTheme = darkTheme) {
        val currentUser by remember { Firebase.auth.observeCurrentUser() }
            .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

        val user = currentUser
        if (user == null) {
            AuthScreen(onSignedIn = {})
        } else {
            val uid = user.uid
            key(uid) {
                val chatViewModel: ChatViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val db = FirestoreProvider.getDatabase(app)
                            ChatViewModel(
                                currentUserId = uid,
                                userDisplayName = user.displayName,
                                userEmail = user.email,
                                historyRepository = ChatHistoryRepository(db),
                                aiRepository = FirebaseAiRepository(),
                                preferencesRepository = UserPreferencesRepository(app),
                                networkMonitor = NetworkMonitor(app)
                            )
                        }
                    }
                )
                ConversationWorkspaceScreen(
                    viewModel = chatViewModel,
                    userDisplayName = user.displayName,
                    userEmail = user.email
                )
            }
        }
    }
}
