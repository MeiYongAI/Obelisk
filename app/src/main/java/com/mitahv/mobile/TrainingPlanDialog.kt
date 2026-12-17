package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.CharacterSectionRow
import com.mitahv.mobile.model.CharacterSectionsPage

internal val TrainingStop.message: Int get() = when (this) {
    TrainingStop.Funds -> R.string.plan_funds
    TrainingStop.Unavailable -> R.string.plan_unavailable
    TrainingStop.Budget -> R.string.plan_budget
    TrainingStop.Interrupted -> R.string.plan_interrupted
    TrainingStop.Unconfirmed -> R.string.plan_uncertain
    TrainingStop.ReadFailed -> R.string.plan_read_error
}

/** 展示本次预算与可用余额的差额。余额不足时仍可按级执行。
 * @param credits Long? 页面余额。@param amount Long 本次估算。@return Unit。
 * Callers: TrainingPlanDialog。
 */
@Composable
private fun TrainingBalance(credits: Long?, amount: Long) {
    if (credits == null) {
        Text(stringResource(R.string.game_ui_wallet_balance_unavailable), color = MaterialTheme.colorScheme.error)
        return
    }
    Text(stringResource(R.string.shop_balance, gameNumber(credits)), style = MaterialTheme.typography.bodyMedium)
    if (amount > credits) Text(stringResource(R.string.plan_shortfall, gameNumber(amount - credits)),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

/** 设定单项目标，输入和加减按钮共用服务器等级范围。
 * @param page CharacterSectionsPage 训练页。@param row CharacterSectionRow 所选课程。@param existing TrainingGoal? 已有目标。
 * @param busy Boolean 请求期间锁定确认。@param cancel () -> Unit 返回。@param save (TrainingPlan) -> Unit 确认续练授权。
 * @return Unit。Callers: TrainingScreen。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrainingPlanDialog(page: CharacterSectionsPage, row: CharacterSectionRow, existing: TrainingGoal?, busy: Boolean,
    cancel: () -> Unit, save: (TrainingPlan) -> Unit) {
    val info = requireNotNull(row.training)
    val range = page.trainingTargets(row)
    val min = range.first
    val max = range.last
    var text by rememberSaveable(row.title, existing, min) {
        mutableStateOf((existing?.level?.takeIf { it in range } ?: min).toString())
    }
    val target = text.toIntOrNull()?.takeIf { it in range }
    val goal = target?.let { TrainingGoal(row.title, it) }
    val estimate = goal?.let { page.trainingEstimate(it) }
    val active = page.trainingProgress != null
    val canStart = active || row.actions.singleOrNull() != null
    AlertDialog(onDismissRequest = cancel, title = { Text(gameText(row.title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(gameText(info.effect))
            Text(stringResource(R.string.training_ui_level, row.value), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { text = (requireNotNull(target) - 1).toString() }, enabled = target != null && target > min) {
                    Icon(Icons.Default.Remove, stringResource(R.string.game_ui_decrease_quantity))
                }
                OutlinedTextField(text, { if (it.all(Char::isDigit) && it.length <= max.toString().length) text = it },
                    Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.plan_target)) },
                    isError = target == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                IconButton(onClick = { text = (requireNotNull(target) + 1).toString() }, enabled = target != null && target < max) {
                    Icon(Icons.Default.Add, stringResource(R.string.game_ui_increase_quantity))
                }
            }
            Text(stringResource(R.string.plan_range, min, max), style = MaterialTheme.typography.bodySmall,
                color = if (target == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (max > min) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (count in listOf(1, 5, 10)) {
                    val level = min - 1 + count
                    if (level < max) FilterChip(selected = target == level, onClick = { text = level.toString() },
                        label = { Text("+$count") })
                }
                FilterChip(selected = target == max, onClick = { text = max.toString() },
                    label = { Text(stringResource(R.string.shop_max)) })
            }
            HorizontalDivider()
            if (estimate != null) {
                Text(stringResource(R.string.plan_limit, gameNumber(estimate)),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                TrainingBalance(page.trainingCredits, estimate)
                if (canStart) Text(stringResource(R.string.training_auto_note), style = MaterialTheme.typography.bodySmall)
                else Text(stringResource(R.string.training_ui_unavailable), color = MaterialTheme.colorScheme.error)
            } else if (goal != null) Text(stringResource(R.string.plan_unavailable), color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        Button(onClick = {
            val paid = if (active) min - 1 else null
            save(TrainingPlan(requireNotNull(goal), requireNotNull(estimate), paid))
        }, enabled = !busy && canStart && goal != null && estimate != null && page.trainingCredits != null) {
            Text(stringResource(if (active) R.string.training_continue else R.string.training_begin))
        }
    }, dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.game_ui_cancel)) } })
}
