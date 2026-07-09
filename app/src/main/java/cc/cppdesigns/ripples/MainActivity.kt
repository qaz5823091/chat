package cc.cppdesigns.ripples

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import cc.cppdesigns.ripples.presentation.MainViewModel
import cc.cppdesigns.ripples.presentation.screen.TtsScreen
import cc.cppdesigns.ripples.presentation.theme.RipplesTheme

class MainActivity : ComponentActivity() {

    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* best-effort */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        maybeRequestNotificationPermission()
        val container = (application as RipplesApplication).container
        setContent {
            RipplesTheme {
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
