package io.github.adamroach.alarmpanel

import android.app.Application
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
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
        with(container) {
            scope.launch { widgets.follow() }
            scope.launch { sounds.follow() }
            scope.launch { shortcuts.follow() }
        }
    }
}

val Context.container: AppContainer get() = (applicationContext as AlarmPanelApp).container

/** A factory for a view model that takes its dependencies from the [AppContainer]. */
inline fun <reified VM : ViewModel> containerViewModelFactory(
    crossinline create: AppContainer.(CreationExtras) -> VM,
): ViewModelProvider.Factory = viewModelFactory {
    initializer { checkNotNull(this[APPLICATION_KEY]).container.create(this) }
}
