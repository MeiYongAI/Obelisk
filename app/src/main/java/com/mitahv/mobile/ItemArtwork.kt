package com.mitahv.mobile

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource

/** Resolves a game item before localization. Collectibles without individual artwork share their family emblem.
 * @param name String original item name. @param category String inventory or action group.
 * @return Int drawable resource. Callers: ItemArtwork and ItemArtworkTest.
 */
internal fun itemDrawable(name: String, category: String): Int = itemSprites[name] ?: when {
    name.endsWith(" Figurine") || category == "Figurine" -> R.drawable.item_figurine
    name.endsWith(" Ticket") || name == "Golden Lottery Tickets" -> R.drawable.item_golden_lottery_ticket
    name.endsWith(" Coupon") -> R.drawable.item_festival_coupon
    name == "Token of Bloods" -> R.drawable.item_token_of_blood
    name == "Chaos Tokens" -> R.drawable.item_chaos_token
    name == "Soul Fragments" -> R.drawable.item_soul_fragment
    name == "World Seeds" -> R.drawable.item_world_seed
    name.endsWith(" Vase") -> R.drawable.item_flower_vase
    name.endsWith(" Artifact") || category == "Artifact" -> R.drawable.item_precursor_artifact
    name.endsWith(" Box") || name.endsWith(" Present") || name.endsWith(" Gift") -> R.drawable.item_gift
    category == "Trophy" || isTrophyName(name) -> R.drawable.item_trophy
    category == "Scrolls" -> R.drawable.item_scroll_of_the_gods
    category == "Infusions" -> R.drawable.item_infusion_of_gaia
    else -> R.drawable.item_satchel
}

/** Renders the item at the caller's slot size with its name announced by the enclosing control.
 * @param name String original game name. @param category String inventory or action group.
 * @param modifier Modifier for layout and accessibility. @return Unit.
 * Callers: InventoryCategoryTile, InventoryItemRow, InventoryItemDetails, InventorySlotTile,
 * InventorySlotEditor, ItemShopRow, ItemWorldMaterials, BattleLogRow, rewardRows,
 * MarketItemRow, MarketItemLabel, MailAttachmentName, BazaarDetailsDialog, ShrineScreen, ShrineOfferSheet, BattleActionArtwork, BattleEffectImage and ActionTile.
 */
@Composable
internal fun ItemArtwork(name: String, category: String, modifier: Modifier = Modifier) {
    Image(painterResource(itemDrawable(name, category)), contentDescription = null, modifier = modifier)
}
