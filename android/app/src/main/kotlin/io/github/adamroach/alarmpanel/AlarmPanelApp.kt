package io.github.adamroach.alarmpanel

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch

class AlarmPanelApp : Application() {
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        val process = ProcessLifecycleOwner.get()
        process.lifecycleScope.launch {
            process.repeatOnLifecycle(Lifecycle.State.STARTED) { container.session.follow() }
        }
        container.widgets.follow()
        container.sounds.follow()
        container.shortcuts.follow()
    }
}

/** A factory for a view model that takes its dependencies from the [AppContainer]. */
inline fun <reified VM : ViewModel> containerViewModelFactory(
    crossinline create: AppContainer.() -> VM,
): ViewModelProvider.Factory = viewModelFactory {
    initializer { (checkNotNull(this[APPLICATION_KEY]) as AlarmPanelApp).container.create() }
}
