package com.mitahv.mobile.i18n

import android.content.res.AssetManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.mitahv.mobile.model.AppLanguage
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import com.google.gson.stream.JsonReader
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Presentation only: request values and editable user content never pass through this layer. */
internal class GameTranslator(
    private val catalog: HvTextTranslator?,
    private val pageUrl: String? = null,
    private val battle: Boolean = false,
    val chinese: Boolean = catalog != null,
    val region: Map<String, String> = emptyMap(),
) {
    private val translateGame = catalog?.translatorFor(pageUrl, battle) ?: { text: String -> text }
    private val translateLog by lazy { catalog?.battleLogTranslatorFor(pageUrl) ?: { text: String -> text } }
    private val battleTerms by lazy { catalog?.translatorFor(HvRoute.Battle.url(HvWorld.Persistent).toString(), battle = true) }
    private val itemTerms by lazy { catalog?.translatorFor(HvRoute.ItemInventory.url(HvWorld.Persistent).toString()) }
    private val equipmentTerms by lazy { catalog?.translatorFor(HvRoute.Equipment.url(HvWorld.Persistent).toString()) }

    /** Returns the battle-screen label for a known game [text]. Callers: gameActionText. */
    fun battleTerm(text: String): String = battleTerms?.invoke(text)?.trim() ?: text

    /** Returns the equipment-screen label for a known game [text]. Callers: equipmentTerm. */
    fun equipmentTerm(text: String): String = equipmentTerms?.invoke(text)?.trim() ?: text

    /** 按背包词条翻译原始道具名，不把数量、邮件正文或自定义装备名送入词典。
     * @param text String 道具原名。@return String 当前语言名称。Callers: MailAttachmentPicker、mailItemTitle。
     */
    fun itemTerm(text: String): String = region[text] ?: itemTerms?.invoke(text) ?: text

    fun translate(text: String): String = region[text] ?: translateGame(text)
    fun translateActionLabel(text: String): String = catalog?.translate(text) ?: text
    fun battleLog(text: String): String = translateLog(text)
    fun forPage(url: String, inBattle: Boolean) = GameTranslator(catalog, url, inBattle, chinese, region)
    fun messageTranslator() = AppMessageTranslator(chinese, ::translate, region, !chinese && catalog != null)
}

internal val LocalGameTranslator = staticCompositionLocalOf<GameTranslator> { error("Missing game translator") }
internal val LocalMessageTranslator = staticCompositionLocalOf<AppMessageTranslator> { error("Missing message translator") }

/** 按图库账户页选取服务端文本的显示词条。
 * @param pageUrl 图库页面的官方 URL。
 * @return 当前语言下的文本翻译函数。Callers: GalleryAccountScreen。
 */
@Composable
internal fun rememberGalleryText(pageUrl: String): (String) -> String {
    val context = LocalContext.current
    val game = LocalGameTranslator.current
    return remember(context, pageUrl, game) {
        if (game.chinese) context.assets.open("gallery_zh.json").bufferedReader().use {
            HvTextTranslator(it, game::translateActionLabel, game.region).translatorFor(pageUrl)
        } else game::translate
    }
}

/** Only the last used language stays resident. A UI cache hit never waits on a loader. */
internal class GameCatalogCache {
    private data class Entry(val language: AppLanguage, val translator: GameTranslator)
    @Volatile private var current: Entry? = null

    fun peek(language: AppLanguage): GameTranslator? = current?.takeIf { it.language == language }?.translator

    fun get(language: AppLanguage, load: () -> GameTranslator): GameTranslator = peek(language) ?: synchronized(this) {
        peek(language) ?: load().also { current = Entry(language, it) }
    }
}

private val catalogs = GameCatalogCache()
private val untranslated = GameTranslator(null)

/** Shared by the UI, training notifications and the English lottery search index. */
internal fun loadGameTranslator(assets: AssetManager, locale: Locale): GameTranslator {
    val language = AppLanguage.fromTag(locale.toLanguageTag())
    if (language == AppLanguage.English || language == AppLanguage.System) return untranslated
    return catalogs.get(language) {
        val regionCode = when (language) {
            AppLanguage.Taiwan -> "tw"
            AppLanguage.HongKong -> "hk"
            else -> null
        }
        val region = if (regionCode == null) emptyMap() else {
            JsonReader(assets.open("terms_$regionCode.json").bufferedReader()).use { reader ->
                buildMap<String, String> {
                    reader.beginObject()
                    while (reader.hasNext()) put(reader.nextName(), reader.nextString())
                    reader.endObject()
                }
            }
        }
        val catalog = assets.open("hv_${locale.language}.json").bufferedReader().use {
            HvTextTranslator(it, region = region)
        }
        GameTranslator(catalog, chinese = locale.language == "zh", region = region)
    }
}

/** Prepare the game's dictionary alongside the first page request. Only publish a fully built translator.
 * @param requireGameText Login uses Android resources and can render while the dictionary loads.
 * @param loading Shown only when the current page requires the unfinished dictionary.
 * @param content Composable content under the selected locale. @return Unit. Callers: ObeliskApp and UI tests.
 */
@Composable
internal fun ProvideLocalizedText(
    requireGameText: Boolean = true,
    loading: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val assets = LocalContext.current.assets
    val locale = LocalConfiguration.current.locales[0]
    val language = remember(locale) { AppLanguage.fromTag(locale.toLanguageTag()) }
    val catalog = if (language == AppLanguage.English || language == AppLanguage.System) untranslated
    else key(language) {
        produceState(catalogs.peek(language)) {
            if (value == null) value = withContext(Dispatchers.Default) { loadGameTranslator(assets, locale) }
        }.value
    }
    if (catalog == null && requireGameText) return loading()
    // Keep the same composition when the catalog arrives so input and focus survive.
    val game = catalog ?: remember(locale) { GameTranslator(null, chinese = locale.language == "zh") }
    val messages = remember(game) { game.messageTranslator() }
    CompositionLocalProvider(LocalGameTranslator provides game, LocalMessageTranslator provides messages, content = content)
}

/** Keeps source page rules scoped without changing the raw models or editable fields. */
@Composable
internal fun ProvideGameTextScope(pageUrl: String, battle: Boolean = false, content: @Composable () -> Unit) {
    val base = LocalGameTranslator.current
    val game = remember(base, pageUrl, battle) { base.forPage(pageUrl, battle) }
    val messages = remember(game) { game.messageTranslator() }
    CompositionLocalProvider(LocalGameTranslator provides game, LocalMessageTranslator provides messages, content = content)
}

@Composable
internal fun gameText(text: String): String {
    val translator = LocalGameTranslator.current
    return remember(translator, text) { translator.translate(text) }
}

/** Returns the battle dictionary label for [text]. Callers: battle controls, monster details and rule choices. */
@Composable
internal fun gameActionText(text: String): String {
    val translator = LocalGameTranslator.current
    return remember(translator, text) { translator.battleTerm(text) }
}

/** Returns the equipment dictionary label for [text]. Callers: rule parameters and binding settings. */
@Composable
internal fun equipmentTerm(text: String): String {
    val translator = LocalGameTranslator.current
    return remember(translator, text) { translator.equipmentTerm(text) }
}


@Composable
internal fun messageText(text: String): String {
    val translator = LocalMessageTranslator.current
    return remember(translator, text) { translator.translate(text) }
}
