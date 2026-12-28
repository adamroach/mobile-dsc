package io.github.adamroach.alarmpanel.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settings: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** The person's choices, none of them secret. */
class SettingsStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.settings)

    val usesDemo: Flow<Boolean> = flag(USES_DEMO, default = false)
    val playsSounds: Flow<Boolean> = flag(PLAYS_SOUNDS, default = true)
    val showsUnnamedZones: Flow<Boolean> = flag(SHOWS_UNNAMED_ZONES, default = false)
    val showsImportantOnly: Flow<Boolean> = flag(SHOWS_IMPORTANT_ONLY, default = false)

    suspend fun setUsesDemo(on: Boolean) = set(USES_DEMO, on)

    suspend fun setPlaysSounds(on: Boolean) = set(PLAYS_SOUNDS, on)

    suspend fun setShowsUnnamedZones(on: Boolean) = set(SHOWS_UNNAMED_ZONES, on)

    suspend fun setShowsImportantOnly(on: Boolean) = set(SHOWS_IMPORTANT_ONLY, on)

    private fun flag(key: Preferences.Key<Boolean>, default: Boolean): Flow<Boolean> =
        store.data
            .map { it[key] ?: default }
            .distinctUntilChanged()

    private suspend fun set(key: Preferences.Key<Boolean>, on: Boolean) {
        try {
            store.edit { it[key] = on }
        } catch (_: IOException) {
            // The device's storage is full, perhaps. A choice that isn't kept isn't worth a crash.
        }
    }

    private companion object {
        val USES_DEMO = booleanPreferencesKey("uses_demo")
        val PLAYS_SOUNDS = booleanPreferencesKey("plays_sounds")
        val SHOWS_UNNAMED_ZONES = booleanPreferencesKey("shows_unnamed_zones")
        val SHOWS_IMPORTANT_ONLY = booleanPreferencesKey("shows_important_only")
    }
}
