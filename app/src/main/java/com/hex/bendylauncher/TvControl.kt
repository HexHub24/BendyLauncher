package com.hex.bendylauncher

import android.content.Context
import dadb.AdbKeyPair
import dadb.Dadb
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Switches the TV's input over the home network. Supports Roku TVs and Fire TVs. */
object TvControl {

    const val ROKU = "roku"
    const val FIRE = "fire"

    /** One button. [keyCode] is the Android key (Fire TV); [rokuKey] is the Roku remote key name. */
    class Input(val label: String, val keyCode: Int, val rokuKey: String)

    private val fireInputs = listOf(
        Input("HDMI 1", 243, ""),
        Input("HDMI 2", 244, ""),
        Input("HDMI 3", 245, ""),
        Input("HDMI 4", 246, ""),
        Input("Next input", 178, ""),
    )

    private val rokuInputs = listOf(
        Input("HDMI 1", 0, "InputHDMI1"),
        Input("HDMI 2", 0, "InputHDMI2"),
        Input("HDMI 3", 0, "InputHDMI3"),
        Input("HDMI 4", 0, "InputHDMI4"),
        Input("Roku home screen", 0, "Home"),
        Input("Power off", 0, "PowerOff"),
    )

    fun inputsFor(type: String): List<Input> = if (type == ROKU) rokuInputs else fireInputs

    fun typeName(type: String): String = if (type == ROKU) "Roku TV" else "Fire TV"

    /** Blocking. Returns null on success, or a short error message. */
    fun send(context: Context, type: String, host: String, input: Input): String? =
        if (type == ROKU) sendRoku(host, input.rokuKey) else sendFire(context, host, input.keyCode)

    private fun sendRoku(host: String, key: String): String? {
        return try {
            val conn = URL("http://${host.trim()}:8060/keypress/$key").openConnection() as HttpURLConnection
            conn.connectTimeout = 4_000
            conn.readTimeout = 5_000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(0)
            try {
                conn.outputStream.close()
                if (conn.responseCode in 200..299) null else "the TV answered ${conn.responseCode}"
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        }
    }

    private fun keyPair(context: Context): AdbKeyPair {
        val priv = File(context.filesDir, "adbkey")
        val pub = File(context.filesDir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
        return AdbKeyPair.read(priv, pub)
    }

    private fun sendFire(context: Context, host: String, keyCode: Int): String? {
        return try {
            Dadb.create(host.trim(), 5555, keyPair(context)).use { it.shell("input keyevent $keyCode") }
            null
        } catch (e: Exception) {
            e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        }
    }
}
