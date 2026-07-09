package cc.cppdesigns.chat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import cc.cppdesigns.chat.presentation.MainViewModel
import cc.cppdesigns.chat.presentation.screen.TtsScreen
import cc.cppdesigns.chat.presentation.theme.ChatTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ChatApplication).container
        setContent {
            ChatTheme {
                val vm: MainViewModel = viewModel(factory = MainViewModel.Factory(container))
                TtsScreen(viewModel = vm)
            }
        }
    }
}
