package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import com.example.firebase.configureAppCheck
import com.example.firebase.signOutUser
import com.example.ui.MainApp
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.EpargneZenTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI, ViewModels, or AI calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            EpargneZenTheme {
                var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                val scope = rememberCoroutineScope()
                val credentialManager = remember { CredentialManager.create(this@MainActivity) }

                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                    }
                    Firebase.auth.addAuthStateListener(listener)
                    onDispose {
                        Firebase.auth.removeAuthStateListener(listener)
                    }
                }

                val user = currentUser
                if (user == null) {
                    AuthScreen(
                        onAuthSuccess = { currentUser = Firebase.auth.currentUser }
                    )
                } else {
                    key(user.uid) {
                        MainApp(
                            userId = user.uid,
                            userEmail = user.email,
                            onSignOut = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = { currentUser = null }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
