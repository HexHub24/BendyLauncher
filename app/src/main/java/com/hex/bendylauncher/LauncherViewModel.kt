package com.hex.bendylauncher

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface DialogState {
    data object Profiles : DialogState
    data object NewProfile : DialogState
    data class EditApp(val pkg: String) : DialogState
}

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var profiles by mutableStateOf(store.profiles)
        private set
    var active by mutableStateOf(store.active)
        private set

    var editMode by mutableStateOf(false)
    var dialog by mutableStateOf<DialogState?>(null)

    // Layout of the active profile.
    private var order by mutableStateOf(store.order(active))
    private var shown by mutableStateOf(store.shown(active))
    private var hidden by mutableStateOf(store.hidden(active))

    fun reload() {
        viewModelScope.launch {
            apps = withContext(Dispatchers.Default) { Apps.load(getApplication<Application>()) }
        }
    }

    /** Called when the Home button is pressed while the launcher is already open. */
    fun goHome() {
        dialog = null
        editMode = false
    }

    fun isVisible(app: AppEntry): Boolean = when {
        app.pkg in hidden -> false
        app.pkg in shown -> true
        else -> !Apps.isDefaultHidden(app.pkg)
    }

    /** All apps in this profile's order; apps without a saved position follow alphabetically. */
    fun ordered(): List<AppEntry> {
        val position = order.withIndex().associate { it.value to it.index }
        return apps.sortedWith(
            compareBy<AppEntry> { position[it.pkg] ?: Int.MAX_VALUE }.thenBy { it.label.lowercase() }
        )
    }

    fun visibleApps(): List<AppEntry> = ordered().filter { isVisible(it) }

    fun move(pkg: String, delta: Int) {
        val list = ordered().map { it.pkg }.toMutableList()
        val from = list.indexOf(pkg)
        if (from < 0) return
        val to = (from + delta).coerceIn(0, list.lastIndex)
        list.removeAt(from)
        list.add(to, pkg)
        order = list
        store.setOrder(active, list)
    }

    fun setVisible(pkg: String, visible: Boolean) {
        shown = if (visible) shown + pkg else shown - pkg
        hidden = if (visible) hidden - pkg else hidden + pkg
        store.setShown(active, shown)
        store.setHidden(active, hidden)
    }

    fun switchProfile(name: String) {
        store.active = name
        active = name
        order = store.order(name)
        shown = store.shown(name)
        hidden = store.hidden(name)
        editMode = false
    }

    fun addProfile(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || clean in profiles) return
        val list = profiles + clean
        store.profiles = list
        profiles = list
        switchProfile(clean)
    }

    fun deleteActiveProfile() {
        if (profiles.size <= 1) return
        val gone = active
        val list = profiles - gone
        store.profiles = list
        store.deleteProfile(gone)
        profiles = list
        switchProfile(list.first())
    }
}
