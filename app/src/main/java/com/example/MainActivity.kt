package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.TilawaApp
import com.example.ui.TilawaViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as TilawaApplication
        setContent {
            val vm: TilawaViewModel = viewModel(factory = TilawaViewModel.Factory(app))
            TilawaApp(viewModel = vm)
        }
    }
}
