package com.mitahv.mobile

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.Move
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ItemArtworkTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Checks the launcher entry and the layers selected for this device's API level.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun adaptiveLauncher() {
        val icon = context.packageManager.getApplicationIcon(context.applicationInfo) as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        if (Build.VERSION.SDK_INT >= 33) assertNotNull(icon.monochrome)
        val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, 192, 192)
        icon.draw(Canvas(bitmap))
        assertTrue(bitmap.getPixel(96, 96) != bitmap.getPixel(24, 96))
        bitmap.recycle()
    }

    /** Check every named figurine in the item dictionary against the inventory and loot icon lookup.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun figurinePortraits() {
        val catalog = context.assets.open("hv_zh.json").bufferedReader().use { it.readText() }
        val groups = JSONObject(catalog).getJSONArray("groups")
        val names = mutableSetOf<String>()
        for (i in 0 until groups.length()) {
            val rules = groups.getJSONObject(i).getJSONArray("rules")
            for (j in 0 until rules.length()) {
                val name = rules.getJSONObject(j).optString("text")
                if (name.endsWith(" Figurine")) names.add(name)
            }
        }
        assertTrue(names.isNotEmpty())
        assertEquals(names, itemSprites.keys.filter { it.endsWith(" Figurine") }.toSet())
        for (name in names) {
            val portrait = itemSprites.getValue(name)
            assertEquals(name, portrait, itemDrawable(name, "Figurine"))
            assertEquals(name, portrait, itemDrawable(name, ""))
        }
        assertEquals(R.drawable.item_figurine, itemDrawable("Unknown Figurine", ""))
    }

    /** Checks market names without inventory categories against the shared artwork.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun marketItemArtworkUsesOriginalNames() {
        assertEquals(R.drawable.item_precursor_artifact, itemDrawable("Precursor Artifact", ""))
        assertEquals(R.drawable.item_trophy, itemDrawable("Broken Glasses", ""))
        assertEquals(R.drawable.item_health_potion, itemDrawable("Health Potion", ""))
        assertEquals(R.drawable.item_satchel, itemDrawable("Unknown Item", ""))
    }

    /** Verifies all combat items resolve consistently and the small exported illustrations are distinct.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun uniqueItemImagesAtSlotSize() {
        for (name in Move.Item.choices) {
            val expected = itemSprites.getValue(name)
            for (category in listOf("", "Items", "Scrolls", "Infusions", "Consumable")) {
                assertEquals(name, expected, itemDrawable(name, category))
            }
        }
        val bitmap = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rendered = mutableSetOf<Int>()
        for ((name, resource) in itemSprites) {
            bitmap.eraseColor(0)
            val drawable = requireNotNull(context.getDrawable(resource))
            drawable.setBounds(0, 0, 24, 24)
            drawable.draw(canvas)
            val pixels = IntArray(24 * 24)
            bitmap.getPixels(pixels, 0, 24, 0, 0, 24, 24)
            assertTrue("Empty image for $name", pixels.any { it != 0 })
            assertTrue("Duplicate image for $name", rendered.add(pixels.contentHashCode()))
        }
        bitmap.recycle()
    }
}
