package com.foldersnap.app

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.model.AppSettings
import com.foldersnap.app.navigation.NavGraph
import com.foldersnap.app.ui.theme.FolderSnapTheme

class MainActivity : ComponentActivity() {
    companion object {
        var onVolumeKeyPressed: (() -> Boolean)? = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val listener = onVolumeKeyPressed
            if (listener != null) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    listener.invoke()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Enable edge-to-edge layout out of the box
        enableEdgeToEdge()
        
        val settingsDataStore = SettingsDataStore(applicationContext)
        
        setContent {
            val settingsState = settingsDataStore.settingsFlow.collectAsState(initial = AppSettings())
            val themeMode = settingsState.value.themeMode
            
            val isDarkTheme = when (themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> isSystemInDarkTheme() // "SYSTEM"
            }
            
            FolderSnapTheme(darkTheme = isDarkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NavGraph()
                }
            }
        }
    }
}

