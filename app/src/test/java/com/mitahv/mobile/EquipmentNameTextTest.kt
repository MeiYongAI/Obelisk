package com.mitahv.mobile

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.mitahv.mobile.i18n.HvTextTranslator
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class EquipmentNameTextTest {
    private val translate by lazy {
        val file = sequenceOf(File("src/main/assets/hv_zh.json"), File("app/src/main/assets/hv_zh.json"))
            .first { it.isFile }
        HvTextTranslator(file.readText()).translatorFor("https://hentaiverse.org/?s=Character&ss=eq")
    }

    /** 验证翻译前后的品质和词缀语义。无参数。@return Unit。Callers: JUnit。 */
    @Test fun qualityAndAffixesKeepTheirMeaningInBothLanguages() {
        val name = "Legendary Ethereal Rapier of Slaughter"
        val english = equipmentNameText(name, translate = { it })
        assertEquals(name, english.text)
        val chinese = equipmentNameText(name, translate = translate)
        assertEquals("传奇 虚空 西洋剑 杀戮", chinese.text)
        val coloredWords = chinese.parts.filter { it.tone != null }.map { it.text }
        assertTrue(coloredWords.containsAll(listOf("传奇", "虚空", "杀戮")))
        assertEquals(EquipmentNameTone.Wind, equipmentNameParts("Average Chain Helmet of the Wind-waker")!!.last().tone)
        assertEquals(EquipmentNameTone.Peerless, equipmentNameParts("Peerless Radiant Phase Robe of Surtr")!!.first().tone)
        assertNotNull(equipmentNameParts("Magnificent Arctic Katalox Staff of Niflheim"))
    }

    /** 验证自定义名称及非装备文本按原样显示。无参数。@return Unit。Callers: JUnit。 */
    @Test fun customNamesAndUnrecognizedTextAreNeverFragmentTranslated() {
        val original = "Peerless Fiery Rapier of Slaughter"
        listOf("Fire A N/A 🔥", "Legendary Leather Boots of the Wind-waker").forEach { custom ->
            val result = equipmentNameText(custom, originalName = original, translate = { error("Custom name translated") })
            assertEquals(custom, result.text)
            assertEquals(EquipmentNameTone.Peerless.color(false), result.parts.single().tone?.color(false))
        }
        listOf("Legendary player", "Average N/A", "Peerless Rapier of My Own Name", "Gift: Legendary Rapier of Slaughter").forEach { text ->
            assertNull(equipmentNameParts(text))
            assertEquals(text, equipmentNameText(text, translate = { error("Unknown text translated") }).text)
        }
    }

    /** 核对法杖的装备词典与玩家原文。无参数。@return Unit。Callers: JUnit。 */
    @Test fun staffNamesUseTheSameTermsAsTheCatalog() {
        val name = "Peerless Arctic Ebony Staff of Destruction"
        assertEquals("无双 极寒 乌木法杖 毁灭",
            equipmentNameText(name, translate = translate).text)
        assertEquals(name, equipmentNameText(name, translate = { it }).text)
        val alias = "冰杖（自用）"
        assertEquals(alias, equipmentNameText(alias, name, translate = translate).text)
    }

    /** 核对装备本体、品质铭牌和词缀的边界，缺少前后缀时不生成多余标记。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun namePartsKeepTheirRolesAcrossTranslations() {
        val name = "Legendary Ethereal Rapier of Slaughter"
        val parts = equipmentNameText(name, translate = translate).parts
        assertEquals(listOf(EquipmentNameTone.Legendary, EquipmentNameTone.Ethereal, EquipmentNameTone.Blade, EquipmentNameTone.Slaughter),
            parts.map { it.tone })
        assertEquals("杀戮", parts.single { it.role == NameRole.Suffix }.text)
        assertEquals("传奇", parts.single { it.tone?.seal != null }.text)
        assertEquals(parts.map { it.tone }, equipmentNameText(name, translate = { it }).parts.map { it.tone })
        val plain = equipmentNameText("Average Rapier", translate = { it })
        assertEquals(2, plain.parts.size)
        assertFalse(plain.parts.any { it.role == NameRole.Suffix })
        val suffixes = listOf("Balance", "Protection", "Warding", "Deflection", "Slaughter", "Destruction")
        val tones = suffixes.map { requireNotNull(equipmentNameParts("Legendary Power Armor of $it")!!.last().tone) }
        assertEquals(suffixes.size, tones.distinct().size)
    }

    /** 验证防具系列和部位之间只留一个空格，法杖和盾牌保留原有译文。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun armorSeparatesMaterialAndSlot() {
        val samples = listOf(
            Triple("Power Armor", "动力 盔甲", "动力"), Triple("Power Helmet", "动力 头盔", "动力"),
            Triple("Phase Robe", "相位 长袍", "相位"), Triple("Shade Breastplate", "暗影 护胸", "暗影"),
            Triple("Reactive Greaves", "反应装甲 护胫", "反应装甲"), Triple("Ebony Staff", "乌木法杖", "乌木"),
            Triple("Cotton Gloves", "棉布 手套", "棉布"), Triple("Leather Boots", "皮革 靴子", "皮革"),
            Triple("Plate Cuirass", "板甲 胸甲", "板甲"), Triple("Force Shield", "力场盾", "力场盾"),
        )
        for ((base, label, material) in samples) {
            val item = equipmentNameText("Legendary $base", translate = translate)
            val part = item.parts.single { it.role == NameRole.Base }
            assertEquals(label, part.text)
            assertEquals(material, part.text.take(part.tintLength))
            assertNotNull(part.tone)
            val english = equipmentNameText("Legendary $base", translate = { it }).parts.last()
            assertEquals(base, english.text)
            assertEquals(base.substringBeforeLast(' '), english.text.take(english.tintLength))
            assertEquals(english.tone, part.tone)
        }
        val korean = mapOf("Power" to "힘", "Power Armor" to "파워 방어구", "Armor" to "방어구")
        val part = equipmentNameText("Legendary Power Armor", translate = { korean[it] ?: it }).parts.last()
        assertEquals("파워", part.text.take(part.tintLength))
        assertEquals("파워 방어구", part.text)
        val spaced = equipmentNameText("Legendary Power Armor", translate = { if (it == "Power Armor") "动力 盔甲" else translate(it) })
        assertEquals("传奇 动力 盔甲", spaced.text)
    }

    /** 核对特殊系列与虚空在两种明暗主题下的区分度和底色对比度。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun specialFamiliesAndEtherealAreDistinct() {
        val families = listOf("Power Armor", "Phase Robe", "Shade Boots", "Reactive Greaves").map {
            requireNotNull(equipmentNameText("Legendary $it", translate = translate).parts.last().tone)
        }
        val ethereal = equipmentNameText("Legendary Ethereal Estoc", translate = translate).parts[1]
        assertEquals("虚空", ethereal.text)
        assertEquals(EquipmentNameTone.Ethereal, ethereal.tone)
        for (dark in listOf(false, true)) {
            val ink = EquipmentNameTone.Ethereal.color(dark)
            assertEquals(5, (families.map { it.color(dark) } + ink).distinct().size)
            for (tone in listOf(EquipmentNameTone.Phase, EquipmentNameTone.Shade)) {
                assertContrast(ink, affixTint(tone.color(dark), dark))
            }
        }
    }

    /** 每个游戏品质都有专属配色，展示顺序与原始文本一致。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun everyGradeHasItsOwnSeal() {
        val grades = listOf("Flimsy", "Crude", "Fair", "Average", "Superior", "Fine", "Exquisite",
            "Magnificent", "Legendary", "Peerless", "Ultimate")
        val seals = grades.map { grade ->
            val label = equipmentNameText("$grade Rapier", translate = { it })
            assertEquals("$grade Rapier", label.text)
            requireNotNull(label.parts.first().tone?.seal)
        }
        assertEquals(grades.size, seals.map { it.edge to it.light }.distinct().size)
        assertTrue(seals.last().iridescent)
    }

    /** 核对品质渐变的两个端点和词缀底纹的对比度。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun letteringStaysReadableOnSealsAndTints() {
        for (tone in EquipmentNameTone.entries) {
            val seal = tone.seal
            if (seal != null) {
                for (shade in listOf(seal.edge, seal.light)) assertContrast(seal.ink, shade)
            } else for (dark in listOf(false, true)) {
                val ink = tone.color(dark)
                assertContrast(ink, affixTint(ink, dark))
            }
        }
    }

    /** 检查名称在各个装备页面背景上的明暗对比度。无参数。@return Unit。Callers: JUnit。 */
    @Test fun colorsRemainReadableOnLightAndDarkEquipmentSurfaces() {
        listOf(false to lightColorScheme(), true to darkColorScheme()).forEach { (dark, scheme) ->
            val backgrounds = listOf(scheme.surface, scheme.surfaceContainerLow, scheme.surfaceContainerHigh, scheme.secondaryContainer)
            EquipmentNameTone.entries.forEach { tone -> backgrounds.forEach { background ->
                assertContrast(tone.color(dark), background)
            } }
        }
    }

    /** 检查小字号文字对比度。
     * @param ink Color，文字颜色。@param background Color，实际背景颜色。
     * @return Unit。Callers: letteringStaysReadableOnSealsAndTints、colorsRemainReadableOnLightAndDarkEquipmentSurfaces、specialFamiliesAndEtherealAreDistinct。
     */
    private fun assertContrast(ink: Color, background: Color) {
        val a = ink.luminance() + .05f
        val b = background.luminance() + .05f
        val ratio = maxOf(a, b) / minOf(a, b)
        assertTrue("$ink on $background contrast=$ratio", ratio >= 4.5f)
    }
}
