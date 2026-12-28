package io.github.adamroach.alarmpanel

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import io.github.adamroach.alarmpanel.ui.AlarmPanelUi
import io.github.adamroach.alarmpanel.ui.MainViewModel
import io.github.adamroach.alarmpanel.ui.theme.AlarmPanelTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { viewModel.session.value == PanelSession.State.Loading }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent { AlarmPanelTheme { AlarmPanelUi(viewModel) } }
        // Another app must not trick anyone into arming, disarming or setting off an alarm.
        window.decorView.filterTouchesWhenObscured = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        // Coming back from the recent apps repeats the intent, but not the person's request.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            LaunchRequest.from(intent)?.let {
                viewModel.request(it)
                // Helps launchers suggest the ones that are used.
                ShortcutManagerCompat.reportShortcutUsed(this, checkNotNull(intent.action))
            }
        }
    }
}
