package com.andon0v.opentorque

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.andon0v.opentorque.ui.OpenTorqueApp
import com.andon0v.opentorque.ui.ScannerViewModel
import com.andon0v.opentorque.ui.theme.OpenTorqueTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScannerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val uiState by viewModel.uiState.collectAsState()
            OpenTorqueTheme {
                OpenTorqueApp(
                    uiState = uiState,
                    onToggleConnection = viewModel::toggleConnection,
                    onScanDtcs = viewModel::scanDtcs,
                    onClearDtcs = viewModel::clearDtcs,
                    onResetMockFaults = viewModel::resetMockFaults
                )
            }
        }
    }
}
