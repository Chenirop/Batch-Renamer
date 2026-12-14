package com.batchrenamer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.batchrenamer.app.ui.BatchRenamerScreen
import com.batchrenamer.app.ui.MainViewModel
import com.batchrenamer.app.ui.theme.BatchRenamerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BatchRenamerTheme {
                BatchRenamerScreen(viewModel = viewModel)
            }
        }
    }
}
