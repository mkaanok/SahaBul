package com.halisaha.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.halisaha.app.ui.SessionViewModel
import com.halisaha.app.ui.navigation.AppNavHost
import com.halisaha.app.ui.theme.SahaBulTheme

/** Tek Activity mimarisi: tüm ekranlar Compose Navigation ile bu Activity içinde değişir. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Yeşil üst bar üzerinde beyaz durum çubuğu ikonları
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            SahaBulTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val session: SessionViewModel = viewModel()
                    AppNavHost(session)
                }
            }
        }
    }
}
