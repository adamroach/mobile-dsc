package io.github.adamroach.alarmpanel.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import io.github.adamroach.alarmpanel.R
import kotlinx.serialization.Serializable

sealed interface Screen : NavKey {
    @Serializable
    data object Panel : Screen

    @Serializable
    data object Zones : Screen

    @Serializable
    data class ZoneDetail(val number: Int) : Screen

    @Serializable
    data object Keypad : Screen

    @Serializable
    data object Activity : Screen

    @Serializable
    data object Settings : Screen

    @Serializable
    data object EditServer : Screen

    @Serializable
    data object Licenses : Screen
}

enum class Tab(
    val root: Screen,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    Panel(Screen.Panel, R.string.tab_panel, R.drawable.ic_shield),
    Zones(Screen.Zones, R.string.tab_zones, R.drawable.ic_door_open),
    Keypad(Screen.Keypad, R.string.tab_keypad, R.drawable.ic_dialpad),
    Activity(Screen.Activity, R.string.tab_activity, R.drawable.ic_history),
}

/** Where the person is. Each tab keeps its own history, and going back from any tab leads to the first. */
class Navigator(selected: MutableState<Tab>, private val backStacks: Map<Tab, NavBackStack<NavKey>>) {
    var tab: Tab by selected
        private set

    private val current: NavBackStack<NavKey> get() = backStacks.getValue(tab)

    /** Whether a screen belonging to no tab is showing. */
    val isInSettings: Boolean get() = Screen.Settings in current

    fun select(tab: Tab) {
        // The selected tab leads back to its first screen.
        if (tab == this.tab) goToRoot() else this.tab = tab
    }

    /** Shows the first tab's first screen. */
    fun goHome() {
        current.removeAll { it == Screen.Settings || it == Screen.EditServer || it == Screen.Licenses }
        tab = Tab.Panel
        goToRoot()
    }

    private fun goToRoot() {
        while (current.size > 1) current.removeAt(current.lastIndex)
    }

    fun open(screen: Screen) {
        // One zone replaces another where the list stays beside it.
        if (screen is Screen.ZoneDetail) current.removeAll { it is Screen.ZoneDetail }
        if (current.last() != screen) current += screen
    }

    fun goBack() {
        if (current.size > 1) current.removeAt(current.lastIndex) else tab = Tab.Panel
    }

    /** The history of every tab, kept alive, of which only those that back leads through are returned. */
    @Composable
    fun entries(entryProvider: (NavKey) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
        val all = Tab.entries.associateWith { tab ->
            rememberDecoratedNavEntries(
                backStack = backStacks.getValue(tab),
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = entryProvider,
            )
        }
        return listOf(Tab.Panel, tab).distinct().flatMap(all::getValue)
    }
}

@Composable
fun rememberNavigator(): Navigator {
    val selected = rememberSaveable { mutableStateOf(Tab.Panel) }
    val backStacks = Tab.entries.associateWith { rememberNavBackStack(it.root) }
    return remember { Navigator(selected, backStacks) }
}
