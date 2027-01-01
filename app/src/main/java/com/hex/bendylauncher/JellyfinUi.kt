package com.hex.bendylauncher

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private val imageCache = LruCache<String, ImageBitmap>(60)
private val CardColor = Color(0xFF232A4A)

private fun fetchBitmap(url: String): ImageBitmap? {
    return try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 15_000
        try {
            if (conn.responseCode !in 200..299) return null
            BitmapFactory.decodeStream(conn.inputStream)?.asImageBitmap()
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        null
    }
}

@Composable
internal fun RemoteImage(url: String, modifier: Modifier) {
    var bitmap by remember(url) { mutableStateOf(imageCache.get(url)) }
    LaunchedEffect(url) {
        if (bitmap == null && url.isNotEmpty()) {
            val loaded = withContext(Dispatchers.IO) { fetchBitmap(url) }
            if (loaded != null) {
                imageCache.put(url, loaded)
                bitmap = loaded
            }
        }
    }
    val image = bitmap
    if (image != null) {
        Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Box(modifier)
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        color = Color.White,
        fontSize = 18.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 16.dp, bottom = 2.dp),
    )
}

@Composable
fun ContinueCard(item: JfItem, onClick: () -> Unit) {
    Box(
        Modifier
            .width(190.dp)
            .height(107.dp)
            .tvFocus(RoundedCornerShape(10.dp), onClick)
            .background(CardColor)
    ) {
        if (item.landscapeUrl.isNotEmpty()) RemoteImage(item.landscapeUrl, Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, end = 8.dp, bottom = 10.dp)
        ) {
            Text(
                item.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotEmpty()) {
                Text(
                    item.subtitle,
                    color = Color(0xFFD0D4EA),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.progress > 0f) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(item.progress)
                    .height(4.dp)
                    .background(Color(0xFFAA5CC3))
            )
        }
    }
}

@Composable
fun PosterCard(item: JfItem, onClick: () -> Unit) {
    Box(
        Modifier
            .width(88.dp)
            .height(132.dp)
            .tvFocus(RoundedCornerShape(8.dp), onClick)
            .background(CardColor),
        contentAlignment = Alignment.Center,
    ) {
        if (item.posterUrl.isNotEmpty()) {
            RemoteImage(item.posterUrl, Modifier.fillMaxSize())
        } else {
            Text(
                item.title,
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(6.dp),
            )
        }
    }
}

@Composable
fun JellyfinDialog(vm: LauncherViewModel) {
    var passwordMode by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf(vm.jfServer) }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val hint = Color(0xFFB8BEDD)

    Dialog(onDismissRequest = { vm.dialog = null }) {
        DialogCard("Jellyfin") {
            when {
                vm.jfServer.isEmpty() -> {
                    Text("Your server address, for example 192.168.1.50:8096", color = hint, fontSize = 15.sp)
                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        singleLine = true,
                        label = { Text("Server address") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (vm.jfStatus.isNotEmpty()) Text(vm.jfStatus, color = Color.White, fontSize = 15.sp)
                    DialogButton("Connect", null) { vm.jfSetServer(server) }
                    DialogButton("Close", null) { vm.dialog = null }
                }

                !vm.jfSignedIn -> {
                    Text("Server: ${vm.jfServer}\nSigning in for profile: ${vm.active}", color = hint, fontSize = 15.sp)
                    if (passwordMode) {
                        OutlinedTextField(
                            value = user,
                            onValueChange = { user = it },
                            singleLine = true,
                            label = { Text("Jellyfin user name") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            label = { Text("Password") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (vm.jfStatus.isNotEmpty()) Text(vm.jfStatus, color = Color.White, fontSize = 15.sp)
                        DialogButton("Sign in", null) { vm.jfPasswordLogin(user, password) }
                        DialogButton("Back", null) { passwordMode = false }
                    } else {
                        if (vm.jfCode.isNotEmpty()) {
                            Text(
                                "On your phone, open Jellyfin, go to Settings > Quick Connect and enter:",
                                color = hint,
                                fontSize = 15.sp,
                            )
                            Text(vm.jfCode, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                        } else if (vm.jfQuickConnect) {
                            DialogButton("Sign in with Quick Connect", null) { vm.jfStartQuickConnect() }
                        } else {
                            Text("Quick Connect is off on this server, so use your password.", color = hint, fontSize = 15.sp)
                        }
                        if (vm.jfStatus.isNotEmpty()) Text(vm.jfStatus, color = Color.White, fontSize = 15.sp)
                        DialogButton("Sign in with password", null) { passwordMode = true }
                        DialogButton("Change server", null) { vm.jfChangeServer() }
                        DialogButton("Close", null) { vm.dialog = null }
                    }
                }

                else -> {
                    Text("Signed in as ${vm.jfName}\nServer: ${vm.jfServer}", color = hint, fontSize = 15.sp)
                    DialogButton("Refresh now", null) {
                        vm.jfRefresh()
                        vm.dialog = null
                    }
                    DialogButton("Sign out", null) { vm.jfSignOut() }
                    DialogButton("Change server", null) { vm.jfChangeServer() }
                    DialogButton("Close", null) { vm.dialog = null }
                }
            }
        }
    }
}

@Composable
fun TvInputsDialog(vm: LauncherViewModel) {
    var host by remember { mutableStateOf(vm.tvHost) }
    var type by remember { mutableStateOf(vm.tvType) }
    var editing by remember { mutableStateOf(vm.tvHost.isEmpty()) }
    val hint = Color(0xFFB8BEDD)
    Dialog(onDismissRequest = { vm.dialog = null }) {
        DialogCard("TV inputs") {
            if (editing) {
                DialogButton(
                    if (type == TvControl.ROKU) "TV type: Roku TV (tap to change)" else "TV type: Fire TV (tap to change)",
                    null,
                ) { type = if (type == TvControl.ROKU) TvControl.FIRE else TvControl.ROKU }
                Text(
                    if (type == TvControl.ROKU) {
                        "On the Roku TV: Settings > System > Advanced system settings > Control by mobile apps > " +
                            "Network access: Default or Permissive. Then enter its address (Settings > Network > About)."
                    } else {
                        "On the Fire TV, turn on ADB debugging in Developer options, then enter its address."
                    },
                    color = hint,
                    fontSize = 15.sp,
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    singleLine = true,
                    label = { Text("TV address, for example 192.168.1.60") },
                    modifier = Modifier.fillMaxWidth(),
                )
                DialogButton("Save", null) {
                    vm.tvSetup(type, host)
                    editing = host.isBlank()
                }
                DialogButton("Close", null) { vm.dialog = null }
            } else {
                TvControl.inputsFor(vm.tvType).forEach { input ->
                    DialogButton(input.label, null) { vm.tvSwitch(input) }
                }
                if (vm.tvStatus.isNotEmpty()) Text(vm.tvStatus, color = Color.White, fontSize = 15.sp)
                DialogButton("Change TV type or address (${TvControl.typeName(vm.tvType)})", null) {
                    host = vm.tvHost
                    type = vm.tvType
                    editing = true
                }
                DialogButton("Close", null) { vm.dialog = null }
            }
        }
    }
}

@Composable
fun CopySettingsDialog(vm: LauncherViewModel) {
    var host by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val hint = Color(0xFFB8BEDD)
    Dialog(onDismissRequest = {
        vm.backupStopSharing()
        vm.dialog = null
    }) {
        DialogCard("Copy settings between TVs") {
            Text(
                "Copies profiles, app layouts and backgrounds. Jellyfin sign-ins are not copied.",
                color = hint,
                fontSize = 15.sp,
            )
            if (vm.sharing) {
                Text(vm.backupStatus, color = Color.White, fontSize = 18.sp)
                DialogButton("Stop sharing", null) { vm.backupStopSharing() }
            } else {
                DialogButton("Share this TV's settings", null) { vm.backupShare() }
                Text("Or copy FROM another TV that is sharing:", color = hint, fontSize = 15.sp)
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    singleLine = true,
                    label = { Text("Other TV's address") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    singleLine = true,
                    label = { Text("4-digit code") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (vm.backupStatus.isNotEmpty()) Text(vm.backupStatus, color = Color.White, fontSize = 15.sp)
                DialogButton("Copy from that TV", null) { vm.backupImport(host, pin) }
            }
            DialogButton("Close", null) {
                vm.backupStopSharing()
                vm.dialog = null
            }
        }
    }
}

@androidx.compose.runtime.Composable
fun GameCard(game: Game, onClick: () -> Unit) {
    Column(
        Modifier
            .width(190.dp)
            .height(107.dp)
            .tvFocus(RoundedCornerShape(10.dp), onClick)
            .background(CardColor)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        GameTeamRow(game.awayAbbr, game.awayLogo, if (game.started) game.awayScore else "")
        GameTeamRow(game.homeAbbr, game.homeLogo, if (game.started) game.homeScore else "")
        Text(
            game.status,
            color = if (game.live) Color(0xFFFF6B6B) else Color(0xFFB8BEDD),
            fontSize = 13.sp,
            fontWeight = if (game.live) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@androidx.compose.runtime.Composable
private fun GameTeamRow(abbr: String, logo: String, score: String) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteImage(logo, Modifier.size(22.dp))
        androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
        Text(abbr, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(score, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}
