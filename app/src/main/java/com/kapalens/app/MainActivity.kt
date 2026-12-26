package com.kapalens.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.kapalens.app.ui.AppRoot
import com.kapalens.app.ui.KapalensTheme

class MainActivity : ComponentActivity() {
    private val vm: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(clear), SystemBarStyle.dark(clear))
        super.onCreate(savedInstanceState)
        setContent { KapalensTheme { AppRoot(vm) } }
    }

    override fun onStop() {
        super.onStop()
        vm.saveNow()
    }
}
