package dev.zax4r0.swiftftps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.zax4r0.swiftftps.data.AppRepository
import dev.zax4r0.swiftftps.ui.MainScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTheme(R.style.Theme_SwiftFTPS)
        enableEdgeToEdge()
        val repo = AppRepository.get(applicationContext)
        setContent { MainScreen(repo) }
    }
}
