package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp

/** Displays the consent checkbox and an independent link to the full document.
 * @param checked Boolean consent state. @param enabled Boolean allowing consent changes.
 * @param onRead () -> Unit opening the document. @param onCheckedChange (Boolean) -> Unit updating consent.
 * @return Unit. Callers: LoginScreen.
 */
@Composable
internal fun LoginConsent(checked: Boolean, enabled: Boolean, onRead: () -> Unit, onCheckedChange: (Boolean) -> Unit) {
    val focus = LocalFocusManager.current
    val title = stringResource(R.string.disclaimer_title)
    val label = stringResource(R.string.disclaimer_read, title)
    val start = label.indexOf(title)
    val color = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label })
        Text(buildAnnotatedString {
            append(label.substring(0, start))
            withLink(LinkAnnotation.Clickable("disclaimer", TextLinkStyles(style = SpanStyle(
                color = color, textDecoration = TextDecoration.Underline))) {
                focus.clearFocus()
                onRead()
            }) { append(title) }
            append(label.substring(start + title.length))
        }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp))
    }
}

/** Shows the localized disclaimer with a fixed back button and scrollable sections.
 * @param onBack () -> Unit returning to the calling screen without changing consent.
 * @return Unit. Callers: AppSettingsScreen, LoginScreen.
 */
@Composable
internal fun DisclaimerScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(pageFrameInsets), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageBackButton(onBack)
            Text(stringResource(R.string.disclaimer_title), style = MaterialTheme.typography.titleLarge)
        }
        DisclaimerBody(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp).padding(top = 12.dp, bottom = pageBottom + 24.dp))
    }
}

/** Render the localized paragraphs and section headings.
 * @param modifier Modifier defining the reading area. @return Unit. Callers: DisclaimerScreen.
 */
@Composable
private fun DisclaimerBody(modifier: Modifier) {
    val sections = stringArrayResource(R.array.disclaimer_sections)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        sections.forEachIndexed { index, section ->
            section.lines().forEachIndexed { paragraph, text ->
                if (index > 0 && paragraph == 0) {
                    Text(text, Modifier.padding(top = 6.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                } else Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
