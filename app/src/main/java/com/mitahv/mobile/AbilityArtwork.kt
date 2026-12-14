package com.mitahv.mobile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

// Cells are packed in HVUT's skill order. The lower half holds the game's locked variants.
private val skillIconIndex = listOf(
    "HP Tank",
    "MP Tank",
    "SP Tank",
    "Better Health Pots",
    "Better Mana Pots",
    "Better Spirit Pots",
    "1H Damage",
    "1H Accuracy",
    "1H Block",
    "2H Damage",
    "2H Accuracy",
    "2H Parry",
    "DW Damage",
    "DW Accuracy",
    "DW Crit",
    "Staff Spell Damage",
    "Staff Accuracy",
    "Staff Damage",
    "Cloth Spellacc",
    "Cloth Spellcrit",
    "Cloth Castspeed",
    "Cloth MP",
    "Light Acc",
    "Light Crit",
    "Light Speed",
    "Light HP/MP",
    "Heavy Crush",
    "Heavy Prcg",
    "Heavy Slsh",
    "Heavy HP",
    "Better Weaken",
    "Faster Weaken",
    "Better Imperil",
    "Faster Imperil",
    "Better Blind",
    "Faster Blind",
    "Mind Control",
    "Better Silence",
    "Better Immobilize",
    "Better Slow",
    "Better Drain",
    "Faster Drain",
    "Ether Theft",
    "Spirit Theft",
    "Better Haste",
    "Better Shadow Veil",
    "Better Absorb",
    "Stronger Spirit",
    "Better Heartseeker",
    "Better Arcane Focus",
    "Better Regen",
    "Better Cure",
    "Better Spark",
    "Better Protection",
    "Flame Spike Shield",
    "Frost Spike Shield",
    "Shock Spike Shield",
    "Storm Spike Shield",
    "Conflagration",
    "Cryomancy",
    "Havoc",
    "Tempest",
    "Sorcery",
    "Elementalism",
    "Archmage",
    "Better Corruption",
    "Better Disintegrate",
    "Better Ragnarok",
    "Ripened Soul",
    "Dark Imperil",
    "Better Smite",
    "Better Banish",
    "Better Paradise",
    "Soul Fire",
    "Holy Imperil",
).withIndex().associate { it.value to it.index }

@Composable
internal fun AbilityArtwork(name: String, size: Dp, acquired: Boolean = true) {
    val index = skillIconIndex[name] ?: return
    val atlas = ImageBitmap.imageResource(R.drawable.hv_skill_icons)
    val x = index % 10 * 30
    val y = index / 10 * 32 + if (acquired) 0 else atlas.height / 2
    Canvas(Modifier.size(width = size * (30f / 32f), height = size)) {
        drawImage(atlas, srcOffset = IntOffset(x, y), srcSize = IntSize(30, 32),
            dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()))
    }
}
