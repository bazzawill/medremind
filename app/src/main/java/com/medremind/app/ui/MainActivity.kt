package com.medremind.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.medremind.app.MedRemindApplication
import com.medremind.app.ui.theme.MedRemindTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MedRemindViewModel by viewModels {
        MedRemindViewModel.Factory(application as MedRemindApplication)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MedRemindTheme {
                MedRemindApp(viewModel = viewModel)
            }
        }
    }
}
