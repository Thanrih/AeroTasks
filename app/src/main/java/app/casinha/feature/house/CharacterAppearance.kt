package app.casinha.feature.house

import androidx.compose.ui.graphics.Color

enum class HeadAccessory(val label: String) {
    None("Sem acessório"), Cap("Boné"), Headphones("Fone"), Beanie("Gorro"), Crown("Coroa");

    companion object {
        fun fromSaved(value: String?): HeadAccessory = entries.firstOrNull { it.name == value } ?: None
    }
}

data class CharacterColor(val label: String, val color: Color)

val CharacterColors = listOf(
    CharacterColor("Aqua", Color(0xFF16CBE5)),
    CharacterColor("Lima", Color(0xFF68D82E)),
    CharacterColor("Rosa", Color(0xFFFF64A3)),
    CharacterColor("Manga", Color(0xFFFFAF2E)),
    CharacterColor("Azul", Color(0xFF3679FF)),
    CharacterColor("Lilás", Color(0xFF9D68FF)),
)
