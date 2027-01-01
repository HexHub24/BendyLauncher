package com.hex.bendylauncher

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface DialogState {
    data object Settings : DialogState
    data object ChooseApps : DialogState
    data object Jellyfin : DialogState
    data object TvInputs : DialogState
    data object CopySettings : DialogState
    data object Profiles : DialogState
    data object NewProfile : DialogState
    data object WeatherLocation : DialogState
    data object Background : DialogState
    data object BackgroundImage : DialogState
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

    var weather by mutableStateOf<WeatherInfo?>(null)
        private set
    var weatherCity by mutableStateOf(store.weatherCity)
        private set

    // Layout of the active profile.
    private var order by mutableStateOf(store.order(active))
    private var shown by mutableStateOf(store.shown(active))
    private var hidden by mutableStateOf(store.hidden(active))

    // Background of the active profile: "theme:<id>" or "url:<link>".
    var background by mutableStateOf(store.background(active))
        private set
    var bgImage by mutableStateOf<ImageBitmap?>(null)
        private set
    var bgStatus by mutableStateOf("")

    // Jellyfin: server is shared, sign-in is per profile.
    var jfServer by mutableStateOf(store.jfServer)
        private set
    var jfName by mutableStateOf(store.jfUserName(active))
        private set
    var jfContinue by mutableStateOf<List<JfItem>>(emptyList())
        private set
    var jfLatest by mutableStateOf<List<JfItem>>(emptyList())
        private set
    var jfStatus by mutableStateOf("")
    var jfCode by mutableStateOf("")
        private set
    var jfQuickConnect by mutableStateOf(false)
        private set
    private var jfJob: Job? = null

    val jfSignedIn: Boolean get() = jfName.isNotEmpty()

    fun jfSetServer(raw: String) {
        val server = Jellyfin.normalize(raw)
        if (server.isEmpty()) return
        jfStatus = "Checking..."
        viewModelScope.launch {
            val id = store.deviceId
            val ok = withContext(Dispatchers.IO) { Jellyfin.ping(server, id) }
            if (!ok) {
                jfStatus = "Couldn't find a Jellyfin server at $server"
                return@launch
            }
            jfQuickConnect = withContext(Dispatchers.IO) { Jellyfin.quickConnectEnabled(server, id) }
            store.jfServer = server
            jfServer = server
            jfStatus = ""
        }
    }

    private fun jfFinishLogin(profile: String, login: JfLogin) {
        store.setJfLogin(profile, login.token, login.userId, login.name)
        jfCode = ""
        jfStatus = ""
        if (profile == active) {
            jfName = login.name
            jfRefresh()
        }
    }

    fun jfStartQuickConnect() {
        jfJob?.cancel()
        val profile = active
        val server = jfServer
        val id = store.deviceId
        jfStatus = "Contacting server..."
        jfJob = viewModelScope.launch {
            val qc = withContext(Dispatchers.IO) { Jellyfin.quickConnectStart(server, id) }
            if (qc == null) {
                jfStatus = "Quick Connect isn't available on that server."
                return@launch
            }
            jfCode = qc.code
            jfStatus = "Waiting for you to enter the code..."
            repeat(100) {
                delay(3000)
                if (dialog != DialogState.Jellyfin) {
                    jfCode = ""
                    jfStatus = ""
                    return@launch
                }
                val approved = withContext(Dispatchers.IO) { Jellyfin.quickConnectApproved(server, id, qc.secret) }
                if (approved) {
                    val login = withContext(Dispatchers.IO) { Jellyfin.loginWithQuickConnect(server, id, qc.secret) }
                    if (login != null) jfFinishLogin(profile, login)
                    else {
                        jfCode = ""
                        jfStatus = "Sign-in failed. Try again."
                    }
                    return@launch
                }
            }
            jfCode = ""
            jfStatus = "Code expired. Try again."
        }
    }

    fun jfPasswordLogin(user: String, password: String) {
        val profile = active
        val server = jfServer
        val id = store.deviceId
        jfStatus = "Signing in..."
        viewModelScope.launch {
            val login = withContext(Dispatchers.IO) { Jellyfin.loginWithPassword(server, id, user.trim(), password) }
            if (login != null) jfFinishLogin(profile, login)
            else jfStatus = "Wrong name or password."
        }
    }

    fun jfSignOut() {
        jfJob?.cancel()
        store.clearJfLogin(active)
        jfName = ""
        jfContinue = emptyList()
        jfLatest = emptyList()
        jfCode = ""
        jfStatus = ""
    }

    fun jfChangeServer() {
        jfSignOut()
        store.jfServer = ""
        jfServer = ""
    }

    private var jfRefreshJob: Job? = null

    fun jfRefresh() {
        val profile = active
        val token = store.jfToken(profile)
        val userId = store.jfUserId(profile)
        val server = jfServer
        if (token.isEmpty() || server.isEmpty()) return
        val id = store.deviceId
        jfRefreshJob?.cancel()
        jfRefreshJob = viewModelScope.launch {
            // After a reboot the network can take a while to come up, so retry for a few minutes.
            repeat(20) { attempt ->
                val rows = withContext(Dispatchers.IO) { Jellyfin.fetchRows(server, id, token, userId) }
                if (profile != active) return@launch
                if (rows != null) {
                    jfContinue = rows.continueWatching
                    jfLatest = rows.latest
                    return@launch
                }
                delay(if (attempt < 6) 10_000L else 30_000L)
            }
        }
    }

    /** Opens the Jellyfin app, then (best effort) asks it to play this item from where it left off. */
    fun jfOpen(item: JfItem) {
        val ctx = getApplication<Application>()
        Apps.launch(ctx, Jellyfin.APP_PACKAGE)
        val profile = active
        val token = store.jfToken(profile)
        val userId = store.jfUserId(profile)
        val server = jfServer
        val id = store.deviceId
        val names = listOf(
            android.os.Build.MODEL,
            android.provider.Settings.Global.getString(ctx.contentResolver, "device_name") ?: "",
        )
        viewModelScope.launch(Dispatchers.IO) {
            Jellyfin.remotePlay(server, id, token, userId, item, names)
        }
    }

    // Copying settings between TVs.
    var backupStatus by mutableStateOf("")
    var sharing by mutableStateOf(false)
        private set

    fun backupShare() {
        val pin = (1000..9999).random().toString()
        val ok = Backup.startSharing(store.exportJson(), pin)
        sharing = ok
        backupStatus = if (ok) {
            val ip = Backup.localAddress().ifEmpty { "this TV's address" }
            "Sharing for 5 minutes.\nOn the other TV enter: $ip\nCode: $pin"
        } else {
            "Couldn't start sharing. Try again."
        }
    }

    fun backupStopSharing() {
        Backup.stopSharing()
        sharing = false
        backupStatus = ""
    }

    fun backupImport(host: String, pin: String) {
        if (host.isBlank() || pin.isBlank()) return
        val ctx = getApplication<Application>()
        backupStatus = "Copying..."
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { Backup.fetch(host, pin) }
            if (text == null) {
                backupStatus = "Couldn't reach the other TV. Check the address and code, and that it is still sharing."
                return@launch
            }
            val ok = store.importJson(text)
            if (!ok) {
                backupStatus = "That didn't look like BendyLauncher settings."
                return@launch
            }
            withContext(Dispatchers.IO) { Backup.fetchBackgroundImages(ctx, store) }
            reloadFromStore()
            backupStatus = "Done. Settings copied."
        }
    }

    private fun reloadFromStore() {
        profiles = store.profiles
        active = store.active
        order = store.order(active)
        shown = store.shown(active)
        hidden = store.hidden(active)
        weatherCity = store.weatherCity
        weather = null
        refreshWeather()
        jfServer = store.jfServer
        jfName = store.jfUserName(active)
        jfContinue = emptyList()
        jfLatest = emptyList()
        loadBackground()
        jfRefresh()
    }

    // Fire TV input switching.
    var tvHost by mutableStateOf(store.tvHost)
        private set
    var tvType by mutableStateOf(store.tvType)
        private set
    var tvStatus by mutableStateOf("")

    fun tvSetup(type: String, raw: String) {
        val clean = raw.trim()
        store.tvType = type
        store.tvHost = clean
        tvType = type
        tvHost = clean
        tvStatus = ""
    }

    fun tvSwitch(input: TvControl.Input) {
        val host = tvHost
        if (host.isEmpty()) return
        val type = tvType
        val ctx = getApplication<Application>()
        tvStatus = if (type == TvControl.FIRE) {
            "Sending ${input.label}... (the first time, approve the request on the TV)"
        } else {
            "Sending ${input.label}..."
        }
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) { TvControl.send(ctx, type, host, input) }
            tvStatus = if (error == null) "Sent ${input.label}" else "Couldn't reach the TV: $error"
        }
    }

    // Self-update: "" hides the pill; otherwise it shows this text.
    var updateStatus by mutableStateOf("")
        private set
    private var pending: Updater.Release? = null
    private var busy = false

    var sportsOn by mutableStateOf(store.sportsOn)
    var games by mutableStateOf<List<Game>>(emptyList())
    var sportsNote by mutableStateOf("")
    private var sportsJob: Job? = null

    fun setSports(on: Boolean) {
        store.sportsOn = on
        sportsOn = on
        if (!on) games = emptyList()
        startSports()
    }

    private fun startSports() {
        sportsJob?.cancel()
        if (!sportsOn) return
        sportsJob = viewModelScope.launch {
            while (true) {
                val result = withContext(Dispatchers.IO) { runCatching { Sports.fetch() }.getOrNull() }
                // Keep the last good list if this refresh failed (e.g. no network yet at boot).
                if (result != null) games = result
                sportsNote = Sports.lastError
                delay(if (result == null) 15_000L else if (result.any { it.live }) 60_000L else 300_000L)
            }
        }
    }

    init {
        startSports()
        loadBackground()
        checkUpdate(manual = false)
        jfRefresh()
    }

    fun checkUpdate(manual: Boolean) {
        if (busy) return
        busy = true
        if (manual) updateStatus = "Checking for updates..."
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val release = withContext(Dispatchers.IO) { Updater.fetchLatest() }
            busy = false
            if (release != null && Updater.isNewer(ctx, release)) {
                pending = release
                updateStatus = "Update available"
            } else if (manual) {
                updateStatus = if (release == null) "Couldn't check for updates" else "You're up to date"
                delay(4000)
                if (pending == null) updateStatus = ""
            }
        }
    }

    fun installUpdate() {
        val release = pending ?: return
        if (busy) return
        busy = true
        updateStatus = "Downloading update..."
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val file = withContext(Dispatchers.IO) { Updater.download(ctx, release) }
            busy = false
            if (file == null) {
                updateStatus = "Download failed - retry"
            } else {
                val started = Updater.install(ctx, file)
                updateStatus = if (started) "Update available"
                else "Allow installs, then tap again"
            }
        }
    }

    private fun loadBackground() {
        background = store.background(active)
        bgStatus = ""
        val profile = active
        if (background.startsWith("url:")) {
            viewModelScope.launch {
                val image = withContext(Dispatchers.IO) {
                    Backgrounds.load(getApplication<Application>(), profile)
                }
                if (profile == active) bgImage = image
            }
        } else {
            bgImage = null
        }
    }

    fun setWallpaper(id: String) {
        store.setBackground(active, "wp:$id")
        loadBackground()
    }

    fun setTheme(id: String) {
        store.setBackground(active, "theme:$id")
        loadBackground()
    }

    fun setImageUrl(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val url = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
        val profile = active
        bgStatus = "Downloading..."
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                Backgrounds.download(getApplication<Application>(), url, profile)
            }
            if (ok) {
                store.setBackground(profile, "url:$url")
                if (profile == active) {
                    loadBackground()
                    dialog = null
                }
            } else {
                bgStatus = "Couldn't download that image. Use a direct https link to a .jpg or .png."
            }
        }
    }

    fun reload() {
        viewModelScope.launch {
            apps = withContext(Dispatchers.Default) { Apps.load(getApplication<Application>()) }
        }
        jfRefresh()
    }

    fun refreshWeather() {
        val city = weatherCity
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { Weather.fetch(city) }
            // Keep showing the last good reading if this refresh failed.
            if (result != null) weather = result
        }
    }

    fun updateWeatherCity(city: String) {
        val clean = city.trim()
        store.weatherCity = clean
        weatherCity = clean
        weather = null
        refreshWeather()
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

    /** Moves an app one step among the apps that are showing, skipping hidden ones. */
    fun moveVisible(pkg: String, delta: Int) {
        val visible = visibleApps().map { it.pkg }
        val i = visible.indexOf(pkg)
        val j = i + delta
        if (i < 0 || j !in visible.indices) return
        val target = visible[j]
        val list = ordered().map { it.pkg }.toMutableList()
        list.remove(pkg)
        val at = list.indexOf(target)
        list.add(if (delta > 0) at + 1 else at, pkg)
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
        loadBackground()
        editMode = false
        jfJob?.cancel()
        jfCode = ""
        jfStatus = ""
        jfName = store.jfUserName(name)
        jfContinue = emptyList()
        jfLatest = emptyList()
        jfRefresh()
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
        Backgrounds.fileFor(getApplication<Application>(), gone).delete()
        profiles = list
        switchProfile(list.first())
    }
}
