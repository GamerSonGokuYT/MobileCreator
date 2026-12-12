package app.mcreatormobile.workspace.textures

import app.mcreatormobile.workspace.elements.ModElement
import java.io.File

/** One texture an element needs. [key] is also the file name (`<key>.png`) in the workspace's texture folder. */
data class TextureSlot(val key: String, val labelKey: String, val width: Int, val height: Int)

object TextureSlots {
    val SIZES = listOf(16, 32, 64)

    /** The textures an element uses, with the size MCreator's templates expect by default. */
    fun forElement(el: ModElement): List<TextureSlot> {
        val n = el.name
        return when (el.typeId) {
            "armor" -> buildList {
                if (el.values["enableHelmet"] != "false") add(TextureSlot("${n}_helmet", "tex_helmet", 16, 16))
                if (el.values["enableBody"] != "false") add(TextureSlot("${n}_chestplate", "tex_chestplate", 16, 16))
                if (el.values["enableLeggings"] != "false") add(TextureSlot("${n}_leggings_item", "tex_leggings", 16, 16))
                if (el.values["enableBoots"] != "false") add(TextureSlot("${n}_boots", "tex_boots", 16, 16))
                add(TextureSlot(n, "tex_armor_layer1", 64, 32))
                add(TextureSlot("${n}_leggings", "tex_armor_layer2", 64, 32))
            }
            "mob" -> listOf(TextureSlot(n, "tex_mob", 64, 64), TextureSlot("${n}_spawn_egg", "tex_spawn_egg", 16, 16))
            "painting" -> listOf(TextureSlot(n, "tex_main", el.values["width"]?.toIntOrNull()?.coerceIn(16, 256) ?: 16, el.values["height"]?.toIntOrNull()?.coerceIn(16, 256) ?: 16))
            "overlay" -> overlayImages(el).map { (file, w, h) -> TextureSlot("${n}_$file", "tex_main", w, h) }
            "projectile" -> emptyList()
            "villagerprofession" -> listOf(TextureSlot(n, "tex_main", 64, 64))
            "armortrim" -> listOf(TextureSlot(n, "tex_trim", 64, 32), TextureSlot("${n}_leggings", "tex_trim_leggings", 64, 32))
            "bannerpattern" -> listOf(TextureSlot(n, "tex_banner", 64, 64), TextureSlot("${n}_shield", "tex_shield_pattern", 64, 64))
            "specialentity" -> listOf(TextureSlot(n, "tex_main", 16, 16), TextureSlot("${n}_boat", "tex_boat", 128, if (el.values["entityType"].orEmpty().startsWith("Chest")) 128 else 64))
            "particle" -> {
                val frames = if (el.values["animate"] == "true") (el.values["frameCount"]?.toIntOrNull()?.coerceIn(2, 64) ?: 2) else 1
                if (frames > 1) (1..frames).map { TextureSlot("${n}_$it", "tex_frame", 16, 16) } else listOf(TextureSlot(n, "tex_main", 16, 16))
            }
            // data only, nothing to draw (a creative tab or an achievement shows an item of the mod, not a texture of its own)
            "recipe", "damagetype", "gamerule", "enchantment", "villagertrade", "code", "function", "loottable", "potion", "itemextension", "tab", "procedure",
            "keybind", "command", "achievement", "biome", "feature", "structure", "attribute", "sound", "tag", "javamodel", "javaanimation", "variable" -> emptyList()
            "dimension" -> (if (el.values["enablePortal"] == "true") listOf(TextureSlot("${n}_portal", "tex_portal", 16, 16 * (el.values["portalFrames"]?.toIntOrNull()?.coerceIn(1, 64) ?: 1))) else emptyList()) +
                (if (el.values["enablePortal"] == "true" && el.values["enableIgniter"] == "true") listOf(TextureSlot(n, "tex_igniter", 16, 16)) else emptyList())
            // the files the generator writes for these are not named after the element alone
            "fluid" -> listOf(TextureSlot("${n}_still", "tex_still", 16, 16), TextureSlot("${n}_flowing", "tex_flowing", 16, 16)) +
                (if (el.values["generateBucket"] != "false") listOf(TextureSlot("${n}_bucket", "tex_bucket", 16, 16)) else emptyList())
            "plant" -> listOf(TextureSlot(n, "tex_main", 16, 16)) + (if (el.values["plantType"] == "double") listOf(TextureSlot("${n}_bottom", "tex_bottom", 16, 16)) else emptyList())
            "gui" -> if (el.values["renderBgLayer"] != "false") listOf(TextureSlot("${n}_gui", "tex_gui", el.values["width"]?.toIntOrNull()?.coerceIn(1, 1024) ?: 176, el.values["height"]?.toIntOrNull()?.coerceIn(1, 1024) ?: 166)) else emptyList()
            "potioneffect" -> listOf(TextureSlot(n, "tex_effect", 16, 16))
            "block" -> listOf(TextureSlot(n, "tex_main", 16, 16)) +
                (if (el.values["faceTextures"] == "true") listOf("top", "left", "front", "right", "back").map { TextureSlot("${n}_$it", "tex_face_$it", 16, 16) } else emptyList()) +
                (1..(el.values["blockStates"].orEmpty().lines().count { it.isNotBlank() }.coerceAtMost(64))).map { TextureSlot("${n}_state$it", "tex_state", 16, 16) }
            else -> listOf(TextureSlot(n, "tex_main", 16, 16))
        }
    }

    /** Armor pieces are stored under `<name>_leggings_item` so they do not collide with the worn-armor layer `<name>_leggings`. */
    fun itemKey(armorName: String, piece: String) = when (piece) { "leggings" -> "${armorName}_leggings_item"; else -> "${armorName}_$piece" }
}

/** The textures the user drew or imported, as PNG files in `resources/textures` of the workspace. */
class TextureStore(private val dir: File) {
    private fun file(key: String): File {
        require(Regex("^[a-z][a-z0-9_]{0,95}$").matches(key)) { "Invalid texture name" }
        return File(dir, "$key.png")
    }

    fun has(key: String) = file(key).isFile
    fun bytes(key: String): ByteArray? = file(key).takeIf { it.isFile }?.readBytes()
    /** Width and height of a texture, read from the PNG header only (null when there is no texture or it is not a PNG). */
    fun size(key: String): Pair<Int, Int>? {
        val f = file(key).takeIf { it.isFile } ?: return null
        val h = ByteArray(24)
        val n = f.inputStream().use { it.read(h) }
        if (n < 24 || h[1] != 'P'.code.toByte() || h[2] != 'N'.code.toByte()) return null
        fun int(o: Int) = ((h[o].toInt() and 255) shl 24) or ((h[o + 1].toInt() and 255) shl 16) or ((h[o + 2].toInt() and 255) shl 8) or (h[o + 3].toInt() and 255)
        return int(16) to int(20)
    }
    fun load(key: String): Raster? = bytes(key)?.let(PngCodec::decode)

    fun save(key: String, raster: Raster) {
        dir.mkdirs()
        val tmp = File(dir, "$key.png.tmp")
        tmp.writeBytes(PngCodec.encode(raster))
        if (!tmp.renameTo(file(key))) { file(key).delete(); check(tmp.renameTo(file(key))) { "Could not save texture" } }
    }

    fun delete(key: String) { file(key).delete() }
    fun keys(): List<String> = dir.listFiles { f -> f.extension == "png" }.orEmpty().map { it.nameWithoutExtension }.sorted()
}

/** (file, width, height) of every image/sprite of an overlay, read from its component lines. */
internal fun overlayImages(el: ModElement): List<Triple<String, Int, Int>> =
    (el.values["components"] ?: "").lines().mapNotNull { line ->
        val f = line.split('|').map { it.trim() }
        val kind = f.firstOrNull()?.lowercase()
        val file = f.getOrNull(1)?.removeSuffix(".png")?.takeIf { it.matches(Regex("[a-z0-9_]+")) } ?: return@mapNotNull null
        when (kind) {
            "image" -> Triple(file, f.getOrNull(5)?.toIntOrNull() ?: 16, f.getOrNull(6)?.toIntOrNull() ?: 16)
            "sprite" -> Triple(file, f.getOrNull(7)?.toIntOrNull() ?: 16, f.getOrNull(8)?.toIntOrNull() ?: 16)
            else -> null
        }
    }.distinctBy { it.first }.map { Triple(it.first, it.second.coerceIn(1, 1024), it.third.coerceIn(1, 1024)) }
