package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
 * @param credits Long? 页面余额。@param amount Long? 本次估算。@return Unit。
 * Callers: TrainingPlanDialog。
 */
@Composable
private fun TrainingBalance(credits: Long?, amount: Long?) {
    if (credits == null) {
        Text(stringResource(R.string.game_ui_wallet_balance_unavailable), color = MaterialTheme.colorScheme.error)
        return
    }
    Text(stringResource(R.string.shop_balance, gameNumber(credits)), style = MaterialTheme.typography.bodyMedium)
    if (amount != null && amount > credits) Text(stringResource(R.string.plan_shortfall, gameNumber(amount - credits)),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

/** 直接输入最终等级，预览剩余预算。
 * @param page CharacterSectionsPage 训练页。@param row CharacterSectionRow 所选课程。@param existing TrainingGoal? 已有目标。
 * @param busy Boolean 请求期间锁定确认。@param cancel () -> Unit 返回。@param save (TrainingPlan) -> Unit 确认续练授权。
 * @return Unit。Callers: TrainingScreen。
 */
@Composable
internal fun TrainingPlanDialog(page: CharacterSectionsPage, row: CharacterSectionRow, existing: TrainingGoal?, busy: Boolean,
    cancel: () -> Unit, save: (TrainingPlan) -> Unit) {
    val info = requireNotNull(row.training)
    val range = page.trainingTargets(row)
    val min = range.first
    val max = range.last
    var text by rememberSaveable(row.title, existing?.level) {
        mutableStateOf(existing?.level?.takeIf { it in range }?.toString().orEmpty())
    }
    val target = text.toIntOrNull()?.takeIf { it in range }
    val plan = target?.let { page.trainingPlanForTarget(row, it) }
    val invalid = text.isNotEmpty() && target == null
    val active = page.trainingProgress != null
    val canStart = active || row.actions.singleOrNull() != null
    AlertDialog(onDismissRequest = cancel, title = { Text(gameText(row.title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(gameText(info.effect))
            Text(stringResource(R.string.training_ui_level, row.value), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.all(Char::isDigit)) text = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.plan_target)) },
                placeholder = { Text(if (min == max) "$min" else "$min–$max") },
                trailingIcon = {
                    Row {
                        if (min != max) TextButton(onClick = { text = min.toString() },
                            contentPadding = PaddingValues(horizontal = 8.dp)) { Text(min.toString()) }
                        TextButton(onClick = { text = max.toString() },
                            contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.shop_max)) }
                    }
                },
                isError = invalid,
                supportingText = if (invalid) ({ Text(stringResource(R.string.plan_range, min, max)) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            HorizontalDivider()
            val estimate = plan?.budget
            if (estimate != null) {
                Text(stringResource(R.string.plan_limit, gameNumber(estimate)),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                if (!canStart) Text(stringResource(R.string.training_ui_unavailable), color = MaterialTheme.colorScheme.error)
            } else if (target != null) Text(stringResource(R.string.plan_unavailable), color = MaterialTheme.colorScheme.error)
            TrainingBalance(page.trainingCredits, estimate)
        }
    }, confirmButton = {
        Button(onClick = { plan?.let(save) },
            enabled = !busy && canStart && plan != null && page.trainingCredits != null) {
            Text(stringResource(if (active) R.string.training_continue else R.string.training_begin))
        }
    }, dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.game_ui_cancel)) } })
}
