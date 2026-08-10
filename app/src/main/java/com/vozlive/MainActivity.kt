package com.vozlive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import com.vozlive.permissions.MicPermissionBlockingScreen
import com.vozlive.permissions.rememberPermissionsController
import com.vozlive.ui.MainViewModel
import com.vozlive.ui.VozLiveScreen
import com.vozlive.ui.theme.VozLiveTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VozLiveTheme {
                val permissions = rememberPermissionsController()

                LaunchedEffect(Unit) {
                    if (!permissions.state.micGranted) permissions.requestAll()
                }

                if (permissions.state.micGranted) {
                    VozLiveScreen(viewModel = viewModel, permissionsState = permissions.state)
                } else {
                    MicPermissionBlockingScreen(state = permissions.state, onRequest = permissions.requestAll)
                }
            }
        }
    }
}
