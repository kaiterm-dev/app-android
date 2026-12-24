package dev.kaiterm.kaiterm

import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Reads the Android Verified Boot state (ro.boot.verifiedbootstate). Only the explicit
 * "orange" value means the bootloader is unlocked; devices reporting "green" (locked,
 * stock) or "yellow" (locked, custom AVB key) are left alone, and devices that don't
 * expose the property at all are not blocked by default.
 */
internal fun isBootloaderUnlocked(): Boolean = systemProperty("ro.boot.verifiedbootstate") == "orange"

private fun systemProperty(name: String): String? = try {
    val process = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
    BufferedReader(InputStreamReader(process.inputStream)).readLine()?.trim()?.takeIf(String::isNotBlank)
} catch (error: Exception) {
    null
}
