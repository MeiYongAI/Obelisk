package com.mitahv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.BattleEffect

/** 显示 [effect]（BattleEffect）对应的原图或药剂，[modifier] 为 Modifier 边界。返回 Unit。Callers: BattleEffectBadge。 */
@Composable
private fun BattleEffectImage(effect: BattleEffect, modifier: Modifier) {
    val potion = when (effect.iconKey) {
        "healthpot" -> "Health Draught"
        "manapot" -> "Mana Draught"
        "spiritpot" -> "Spirit Draught"
        else -> null
    }
    if (potion != null) {
        ItemArtwork(potion, "", modifier)
    } else {
        BattleIcon(effect.iconKey, gameText(effect.name), modifier, effect = true)
    }
}

/** [effect] 是 BattleEffect 状态，[compact] 为 Boolean 紧凑显示开关。返回 Unit。Callers: BattleEffectStrip、BattleEffectChips、BattleEffectsDialog。 */
@Composable
internal fun BattleEffectBadge(effect: BattleEffect, compact: Boolean = false) {
    val turns = effect.duration.toIntOrNull()
    val name = gameText(effect.name)
    val description = if (turns == null) name else name + " · " + pluralStringResource(R.plurals.game_ui_effect_duration, turns, turns)
    val size = if (compact) Modifier.size(width = 21.dp, height = 22.dp) else Modifier.size(width = 30.dp, height = 32.dp)
    Box(size.clipToBounds()
        .clearAndSetSemantics { contentDescription = description }) {
        BattleEffectImage(effect, Modifier.matchParentSize())
        if (turns != null) {
            Text(turns.toString(),
                Modifier.align(Alignment.BottomEnd).padding(bottom = 1.dp)
                    .background(Color.Black.copy(alpha = .87f), RoundedCornerShape(2.dp))
                    .padding(horizontal = 2.dp),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 12.sp,
                    letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White, maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = 1.sp))
        }
    }
}

/** 优先显示即将结束的 [effects]（List<BattleEffect>），[limit] 为 Int 最大数量。
 * [modifier] 是 Modifier 布局约束，[compact] 是 Boolean 紧凑模式。返回 Unit。Callers: BattlePlayerStatus、BattleEnemyCard。
 */
@Composable
internal fun BattleEffectStrip(effects: List<BattleEffect>, limit: Int, modifier: Modifier = Modifier, compact: Boolean = false) {
    // A short-lived effect is more useful in the preview than a permanent enchantment.
    val preview = remember(effects, limit) { effects.sortedBy { it.duration.toIntOrNull() ?: Int.MAX_VALUE }.take(limit) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (effect in preview) key(effect.name, effect.iconKey) { BattleEffectBadge(effect, compact) }
        if (effects.size > preview.size) Text("+${effects.size - preview.size}", style = MaterialTheme.typography.labelSmall,
            maxLines = 1, softWrap = false)
    }
}
