package com.mitahv.mobile.data

import org.junit.Assert.*
import org.junit.Test

class BattleTooltipParserTest {
    @Test fun decodesQuotedCommasEscapedApostrophesAndNumericDurations() {
        assertEquals(listOf("Mage's Blessing", "Magic, defense and focus.", "5"), BattleTooltipParser.arguments(
            "battle.set_infopane_effect('Mage\\'s Blessing','Magic, defense and focus.',5)", "set_infopane_effect"))
        assertEquals(listOf("Cure", "Heals", "0530", "64", "0", "2"), BattleTooltipParser.arguments(
            "battle.set_infopane_spell('Cure','Heals','0530',64,0,2)", "set_infopane_spell"))
    }

    /** Checks text around multiple escapes, empty literals and incomplete input.
     * No parameters. @return Unit. Callers: JUnit test runner.
     */
    @Test fun preservesLiteralRunsAndRejectsBrokenEscapes() {
        val call = "set_infopane_effect"
        assertEquals(listOf("", "First\nsecond\t'quoted'\\end", "-1.5"), BattleTooltipParser.arguments(
            """battle.set_infopane_effect('', 'First\nsecond\t\'quoted\'\\end', -1.5)""", call))
        assertNull(BattleTooltipParser.arguments("""battle.set_infopane_effect('bad\q')""", call))
        assertNull(BattleTooltipParser.arguments("battle.set_infopane_effect('bad\\", call))
        assertNull(BattleTooltipParser.arguments("battle.set_infopane_effect('unfinished)", call))
    }

    @Test fun doesNotEvaluateNonliteralTooltipArguments() {
        assertNull(BattleTooltipParser.arguments("battle.set_infopane_effect('Name',window.secret,3)", "set_infopane_effect"))
        assertNull(BattleTooltipParser.arguments("other.set_infopane_effect('Name','Description',3)", "set_infopane_effect"))
    }
}
