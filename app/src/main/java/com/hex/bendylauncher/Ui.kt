package com.hex.bendylauncher

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.util.Date

private val TileColor = Color(0xFF232A4A)
private val FocusColor = Color.White

/** TV focus look: grows slightly and gets a white outline when the D-pad lands on it. */
@Composable
fun Modifier.tvFocus(shape: Shape, onClick: () -> Unit): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "focusScale")
    return this
        .onFocusChanged { focused = it.isFocused }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .border(3.dp, if (focused) FocusColor else Color.Transparent, shape)
        .clip(shape)
        .clickable(onClick = onClick)
}

@Composable
fun HomeScreen(vm: LauncherViewModel) {
    val context = LocalContext.current
    val tiles = vm.visibleApps()
    val firstFocus = remember { FocusRequester() }

    // Back leaves edit mode; on the home screen itself it does nothing.
    BackHandler { vm.editMode = false }

    LaunchedEffect(tiles.isNotEmpty(), vm.active) {
        delay(300)
        runCatching { firstFocus.requestFocus() }
    }

    val theme = Backgrounds.theme(vm.background.removePrefix("theme:"))
    val image = vm.bgImage
    val wallpaper = if (vm.background.startsWith("wp:")) Backgrounds.wallpaper(vm.background.removePrefix("wp:")) else null

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(theme.top, theme.bottom)))
    ) {
        if (wallpaper != null) {
            Image(
                painter = painterResource(wallpaper.res),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Light shade so tiles and text stay readable without hiding the picture.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x80000000))))
            )
        }
        if (vm.background.startsWith("url:") && image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // Darken the picture so tiles and text stay readable.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0x66000000), Color(0xB3000000))))
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp, vertical = 28.dp)
        ) {
            TopBar(vm)
            Spacer(Modifier.height(12.dp))
            if (vm.jfSignedIn || vm.games.isNotEmpty()) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "apps") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            rowItemsIndexed(tiles, key = { _, app -> app.pkg }) { index, app ->
                                Box(Modifier.width(134.dp)) {
                                    AppTile(
                                        app = app,
                                        dimmed = false,
                                        focusRequester = if (index == 0) firstFocus else null,
                                        onLongPress = { vm.dialog = DialogState.EditApp(app.pkg) },
                                    ) { Apps.launch(context, app.pkg) }
                                }
                            }
                        }
                    }
                    if (vm.games.isNotEmpty()) {
                        item(key = "games") {
                            Column {
                                SectionHeader("Games")
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    items(vm.games, key = { it.id }) { g ->
                                        GameCard(g) { Apps.launch(context, "com.google.android.youtube.tvunplugged") }
                                    }
                                }
                            }
                        }
                    }
                    if (vm.jfContinue.isNotEmpty()) {
                        item(key = "continue") {
                            Column {
                                SectionHeader("Continue Watching")
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    items(vm.jfContinue, key = { it.id }) { item -> ContinueCard(item) { vm.jfOpen(item) } }
                                }
                            }
                        }
                    }
                    if (vm.jfLatest.isNotEmpty()) {
                        item(key = "latest") {
                            Column {
                                SectionHeader("Latest")
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    items(vm.jfLatest) { item -> PosterCard(item) { vm.jfOpen(item) } }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (tiles.size <= 6) 3 else 4),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    itemsIndexed(tiles, key = { _, app -> app.pkg }) { index, app ->
                        AppTile(
                            app = app,
                            dimmed = false,
                            focusRequester = if (index == 0) firstFocus else null,
                            onLongPress = { vm.dialog = DialogState.EditApp(app.pkg) },
                        ) {
                            Apps.launch(context, app.pkg)
                        }
                    }
                }
            }
        }
    }

    DialogHost(vm)
}

@Composable
private fun TopBar(vm: LauncherViewModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GearButton { vm.dialog = DialogState.Settings }
        Spacer(Modifier.width(16.dp))
        Text(vm.active, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (vm.tvHost.isNotEmpty()) {
            Spacer(Modifier.width(20.dp))
            PillButton("Inputs") { vm.dialog = DialogState.TvInputs }
        }
        if (vm.updateStatus.isNotEmpty()) {
            Spacer(Modifier.width(20.dp))
            PillButton(vm.updateStatus) {
                if (vm.updateStatus.startsWith("Update") || vm.updateStatus.startsWith("Download failed") ||
                    vm.updateStatus.startsWith("Allow")
                ) vm.installUpdate()
            }
        }
        Spacer(Modifier.weight(1f))
        WeatherPill(vm)
        Spacer(Modifier.width(28.dp))
        Clock()
    }
}

@Composable
private fun GearButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .tvFocus(RoundedCornerShape(50), onClick)
            .background(Color(0x33FFFFFF))
            .drawBehind {
                val c = Offset(size.width / 2, size.height / 2)
                val r = size.minDimension * 0.30f
                val w = size.minDimension * 0.075f
                drawCircle(Color.White, radius = r, center = c, style = Stroke(width = w))
                drawCircle(Color.White, radius = r * 0.38f, center = c, style = Stroke(width = w))
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val dx = Math.cos(a).toFloat()
                    val dy = Math.sin(a).toFloat()
                    drawLine(
                        Color.White,
                        start = Offset(c.x + dx * r, c.y + dy * r),
                        end = Offset(c.x + dx * r * 1.42f, c.y + dy * r * 1.42f),
                        strokeWidth = w * 1.6f,
                        cap = StrokeCap.Round,
                    )
                }
            }
    )
}

@Composable
private fun WeatherPill(vm: LauncherViewModel) {
    // Refresh now, whenever the city changes, then every 20 minutes.
    LaunchedEffect(vm.weatherCity) {
        while (true) {
            vm.refreshWeather()
            // Right after boot the network may not be up yet: retry quickly until a reading arrives.
            delay(if (vm.weather == null) 15_000L else 20 * 60_000L)
        }
    }
    val info = vm.weather
    val text = if (info != null) {
        "${info.temp}${info.unit} ${info.summary} · ${info.place}"
    } else {
        "Weather: set location"
    }
    Box(
        Modifier
            .tvFocus(RoundedCornerShape(50), { vm.dialog = DialogState.WeatherLocation })
            .background(Color(0x33FFFFFF))
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(text, color = Color.White, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Clock() {
    val context = LocalContext.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    Text(
        text = DateFormat.getTimeFormat(context).format(Date(now)),
        color = Color.White,
        fontSize = 36.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
    )
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .tvFocus(RoundedCornerShape(50), onClick)
            .background(Color(0x33FFFFFF))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(text, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun AppTile(
    app: AppEntry,
    dimmed: Boolean,
    focusRequester: FocusRequester?,
    onLongPress: () -> Unit,
    onClick: () -> Unit,
) {
    var longFired by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .onPreviewKeyEvent { e ->
                val isSelect = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    !isSelect -> false
                    e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 0 -> {
                        if (!longFired) {
                            longFired = true
                            onLongPress()
                        }
                        true
                    }
                    e.type == KeyEventType.KeyUp && longFired -> {
                        longFired = false
                        true
                    }
                    else -> false
                }
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .alpha(if (dimmed) 0.4f else 1f)
            .tvFocus(RoundedCornerShape(14.dp), onClick)
            .background(TileColor),
        contentAlignment = Alignment.Center,
    ) {
        if (app.banner != null) {
            Image(
                bitmap = app.banner,
                contentDescription = app.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    app.label,
                    color = Color.White,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        if (dimmed) {
            Text(
                "Hidden",
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
            )
        }
    }
}

@Composable
private fun LabelTile(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .tvFocus(RoundedCornerShape(14.dp), onClick)
            .background(TileColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- dialogs

private class DialogAction(val label: String, val onClick: () -> Unit)

private class SettingsItem(val title: String, val subtitle: String, val onClick: () -> Unit)

@Composable
private fun DialogHost(vm: LauncherViewModel) {
    val context = LocalContext.current
    when (val state = vm.dialog) {
        null -> Unit

        DialogState.Settings -> {
            val homeOn = HomeService.isEnabled(context)
            SettingsDialog(
                onDismiss = { vm.dialog = null },
                sections = listOf(
                    "Home screen" to listOf(
                        SettingsItem("Profile", vm.active) { vm.dialog = DialogState.Profiles },
                        SettingsItem("Choose apps", "${vm.visibleApps().size} shown") { vm.dialog = DialogState.ChooseApps },
                        SettingsItem("Background", "Wallpaper and colors") { vm.dialog = DialogState.Background },
                        SettingsItem("Get apps", "Open the Play Store") {
                            vm.dialog = null
                            Apps.launch(context, "com.android.vending")
                        },
                    ),
                    "Connections" to listOf(
                        SettingsItem("Jellyfin", if (vm.jfSignedIn) "Signed in" else "Not set up") { vm.dialog = DialogState.Jellyfin },
                        SettingsItem("TV inputs", if (vm.tvHost.isNotEmpty()) vm.tvHost else "Not set up") { vm.dialog = DialogState.TvInputs },
                        SettingsItem("Sports scores", if (!vm.sportsOn) "Off"
                            else if (vm.sportsNote.isNotEmpty()) vm.sportsNote
                            else if (vm.games.isEmpty()) "On, no games nearby"
                            else "On: Lakers, Seahawks, Fever") {
                            vm.setSports(!vm.sportsOn)
                        },
                        SettingsItem("Copy settings", "Send to another TV") {
                            vm.backupStatus = ""
                            vm.dialog = DialogState.CopySettings
                        },
                    ),
                    "This TV" to listOf(
                        SettingsItem("Home button", if (homeOn) "On" else "Off, tap to fix") {
                            vm.dialog = null
                            HomeService.openSettings(context)
                        },
                        SettingsItem("Check for updates", "Get the latest version") {
                            vm.dialog = null
                            vm.checkUpdate(manual = true)
                        },
                        SettingsItem("Device settings", "Wi-Fi, display, sound") {
                            vm.dialog = null
                            Apps.openSettings(context)
                        },
                    ),
                ),
            )
        }

        DialogState.Profiles -> {
            val actions = buildList {
                vm.profiles.forEach { name ->
                    add(DialogAction(if (name == vm.active) "$name  (current)" else name) {
                        vm.switchProfile(name)
                        vm.dialog = null
                    })
                }
                add(DialogAction("+ Add profile") { vm.dialog = DialogState.NewProfile })
                if (vm.profiles.size > 1) {
                    add(DialogAction("Delete \"${vm.active}\"") {
                        vm.deleteActiveProfile()
                        vm.dialog = null
                    })
                }
                add(DialogAction("Back") { vm.dialog = DialogState.Settings })
            }
            ActionDialog("Who's watching?", actions) { vm.dialog = null }
        }

        DialogState.NewProfile -> NewProfileDialog(
            onCreate = {
                vm.addProfile(it)
                vm.dialog = null
            },
            onDismiss = { vm.dialog = null },
        )

        DialogState.Background -> {
            val actions = buildList {
                Backgrounds.wallpapers.forEach { w ->
                    val current = vm.background == "wp:${w.id}"
                    add(DialogAction(if (current) "${w.name}  (current)" else w.name) {
                        vm.setWallpaper(w.id)
                        vm.dialog = null
                    })
                }
                Backgrounds.themes.forEach { t ->
                    val current = vm.background == "theme:${t.id}"
                    add(DialogAction(if (current) "${t.name}  (current)" else t.name) {
                        vm.setTheme(t.id)
                        vm.dialog = null
                    })
                }
                val usingImage = vm.background.startsWith("url:")
                add(DialogAction(if (usingImage) "Image from web link  (current)" else "Image from web link...") {
                    vm.bgStatus = ""
                    vm.dialog = DialogState.BackgroundImage
                })
                add(DialogAction("Close") { vm.dialog = null })
            }
            ActionDialog("Background for ${vm.active}", actions) { vm.dialog = null }
        }

        DialogState.ChooseApps -> ChooseAppsDialog(vm)

        DialogState.Jellyfin -> JellyfinDialog(vm)

        DialogState.TvInputs -> TvInputsDialog(vm)

        DialogState.CopySettings -> CopySettingsDialog(vm)

        DialogState.BackgroundImage -> BackgroundImageDialog(vm)

        DialogState.WeatherLocation -> WeatherLocationDialog(
            current = vm.weatherCity,
            onSave = {
                vm.updateWeatherCity(it)
                vm.dialog = null
            },
            onDismiss = { vm.dialog = null },
        )

        is DialogState.EditApp -> {
            val app = vm.apps.firstOrNull { it.pkg == state.pkg }
            if (app != null) {
                val actions = listOf(
                    DialogAction("Move earlier") { vm.moveVisible(app.pkg, -1) },
                    DialogAction("Move later") { vm.moveVisible(app.pkg, 1) },
                    DialogAction("Hide from home") {
                        vm.setVisible(app.pkg, false)
                        vm.dialog = null
                    },
                    DialogAction("Done") { vm.dialog = null },
                )
                ActionDialog(app.label, actions) { vm.dialog = null }
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    sections: List<Pair<String, List<SettingsItem>>>,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { first.requestFocus() }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF21B1F3B),
            modifier = Modifier.widthIn(min = 640.dp, max = 760.dp),
        ) {
            Column(
                Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Settings", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("Press Back to close", color = Color(0xFF8E94B8), fontSize = 14.sp)
                }
                var isFirst = true
                sections.forEach { (heading, items) ->
                    Text(
                        heading.uppercase(),
                        color = Color(0xFF8E94B8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp,
                        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
                    )
                    items.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { item ->
                                val mod = if (isFirst) Modifier.focusRequester(first) else Modifier
                                isFirst = false
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .then(mod)
                                        .tvFocus(RoundedCornerShape(14.dp), item.onClick)
                                        .background(Color(0x22FFFFFF))
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                ) {
                                    Text(item.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                                    Text(item.subtitle, color = Color(0xFFB8BEDD), fontSize = 14.sp, maxLines = 1)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionDialog(title: String, actions: List<DialogAction>, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(100)
            runCatching { first.requestFocus() }
        }
        DialogCard(title) {
            actions.forEachIndexed { index, action ->
                DialogButton(action.label, if (index == 0) first else null, action.onClick)
            }
        }
    }
}

@Composable
private fun ChooseAppsDialog(vm: LauncherViewModel) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = { vm.dialog = null }) {
        LaunchedEffect(Unit) {
            delay(100)
            runCatching { first.requestFocus() }
        }
        DialogCard("Choose apps for ${vm.active}") {
            Text(
                "Pick the apps to show on the home screen.",
                color = Color(0xFFB8BEDD),
                fontSize = 15.sp,
            )
            DialogButton("Done", first) { vm.dialog = null }
            vm.ordered().forEach { app ->
                val on = vm.isVisible(app)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .tvFocus(RoundedCornerShape(12.dp)) { vm.setVisible(app.pkg, !on) }
                        .background(Color(0x22FFFFFF))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .border(2.dp, Color.White, RoundedCornerShape(6.dp))
                            .padding(4.dp)
                            .background(if (on) Color(0xFF4CAF50) else Color.Transparent, RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(app.label, color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            DialogButton("Done", null) { vm.dialog = null }
        }
    }
}

@Composable
private fun NewProfileDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        DialogCard("New profile") {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Name") },
                modifier = Modifier.fillMaxWidth(),
            )
            DialogButton("Create", null) { onCreate(name) }
            DialogButton("Cancel", null, onDismiss)
        }
    }
}

@Composable
private fun BackgroundImageDialog(vm: LauncherViewModel) {
    var url by remember { mutableStateOf("") }
    Dialog(onDismissRequest = { vm.dialog = null }) {
        DialogCard("Background image") {
            Text(
                "Paste a direct https link to a .jpg or .png picture.",
                color = Color(0xFFB8BEDD),
                fontSize = 15.sp,
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                singleLine = true,
                label = { Text("Image link") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (vm.bgStatus.isNotEmpty()) {
                Text(vm.bgStatus, color = Color.White, fontSize = 15.sp)
            }
            DialogButton("Download and use", null) { vm.setImageUrl(url) }
            DialogButton("Back", null) { vm.dialog = DialogState.Background }
        }
    }
}

@Composable
private fun WeatherLocationDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var city by remember { mutableStateOf(current) }
    Dialog(onDismissRequest = onDismiss) {
        DialogCard("Weather location") {
            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                singleLine = true,
                label = { Text("City (for example: Seattle)") },
                modifier = Modifier.fillMaxWidth(),
            )
            DialogButton("Save", null) { onSave(city) }
            DialogButton("Use automatic location", null) { onSave("") }
            DialogButton("Cancel", null, onDismiss)
        }
    }
}

@Composable
internal fun DialogCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF1B1F3B),
        modifier = Modifier.widthIn(min = 360.dp, max = 520.dp),
    ) {
        Column(
            Modifier.heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
internal fun DialogButton(text: String, focusRequester: FocusRequester?, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .tvFocus(RoundedCornerShape(12.dp), onClick)
            .background(Color(0x22FFFFFF))
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text(text, color = Color.White, fontSize = 18.sp)
    }
}
