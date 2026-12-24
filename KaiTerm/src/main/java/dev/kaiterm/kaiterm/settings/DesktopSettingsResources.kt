package dev.kaiterm.kaiterm.settings

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object DesktopSettingsResources {
    val fontFamilies = listOf(
        "Anonymous Pro", "B612", "Courier Prime", "Cousine", "Cutive", "DejaVu Sans", "DM",
        "Fira", "Fragment", "Hack", "IBM Plex", "Inconsolata", "Intel One", "JetBrains",
        "Lekton", "Liberation", "Libertinus", "Noto Sans", "Oxygen", "PT", "Roboto",
        "Share Tech", "Source Code Pro", "Space", "Syne", "Ubuntu", "VT323"
    )

    fun themeNames(context: Context): List<String> = context.assets.open("themes.json").bufferedReader().use { reader ->
        Json.parseToJsonElement(reader.readText()).jsonArray.mapNotNull {
            it.jsonObject["name"]?.jsonPrimitive?.content
        }
    }
}
