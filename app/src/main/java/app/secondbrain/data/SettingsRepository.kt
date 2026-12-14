package app.secondbrain.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {

    private val themeKey = stringPreferencesKey("theme_mode")

    private val accentKey = stringPreferencesKey("accent")

    private val layoutKey = stringPreferencesKey("library_layout")

    val libraryLayout: Flow<LibraryLayout> = context.dataStore.data.map { prefs ->
        LibraryLayout.entries.firstOrNull { it.name == prefs[layoutKey] } ?: LibraryLayout.GRID
    }

    suspend fun setLibraryLayout(layout: LibraryLayout) {
        context.dataStore.edit { it[layoutKey] = layout.name }
    }

    private val splitKey = booleanPreferencesKey("split_thoughts")

    private val notificationKey = booleanPreferencesKey("capture_notification")

    private val hiddenKey = stringSetPreferencesKey("hidden_subjects")

    val splitThoughts: Flow<Boolean> = context.dataStore.data.map { it[splitKey] ?: false }

    suspend fun setSplitThoughts(split: Boolean) {
        context.dataStore.edit { it[splitKey] = split }
    }

    val captureNotification: Flow<Boolean> = context.dataStore.data.map { it[notificationKey] ?: false }

    suspend fun setCaptureNotification(on: Boolean) {
        context.dataStore.edit { it[notificationKey] = on }
    }

    /** Names the user said are not people or projects. */
    val hiddenSubjects: Flow<Set<String>> = context.dataStore.data.map { it[hiddenKey].orEmpty() }

    suspend fun hideSubject(name: String) {
        context.dataStore.edit { it[hiddenKey] = it[hiddenKey].orEmpty() + name }
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        prefs[themeKey]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM
    }

    val accent: Flow<Accent> = context.dataStore.data.map { prefs ->
        Accent.entries.firstOrNull { it.name == prefs[accentKey] } ?: Accent.Default
    }

    suspend fun setAccent(accent: Accent) {
        context.dataStore.edit { it[accentKey] = accent.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[themeKey] = mode.name }
    }
}
