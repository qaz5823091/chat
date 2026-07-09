package cc.cppdesigns.chat

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import cc.cppdesigns.chat.presentation.MainViewModel
import cc.cppdesigns.chat.presentation.screen.TtsScreen
import cc.cppdesigns.chat.presentation.theme.ChatTheme

class MainActivity : ComponentActivity() {

    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best-effort */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        maybeRequestNotificationPermission()
        val container = (application as ChatApplication).container
        setContent {
            ChatTheme {
                val vm: MainViewModel = viewModel(factory = MainViewModel.Factory(container))
                TtsScreen(viewModel = vm)
            }
        }
    }

    /** The media notification needs POST_NOTIFICATIONS on Android 13+. */
    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
