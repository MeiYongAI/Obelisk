package com.mitahv.mobile.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mitahv.mobile.model.LotteryDraw
import okhttp3.HttpUrl
import org.json.JSONArray
import java.io.File

/** Only public, completed drawing results are cached. Account balances and form fields never enter this table. */
internal class LotteryArchive(context: Context) : SQLiteOpenHelper(context,
    File(context.cacheDir, "lottery-history.db").absolutePath, null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE draws (base TEXT, period INTEGER, previous INTEGER, prize TEXT, winners TEXT,
            PRIMARY KEY(base, period))""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun read(base: HttpUrl): List<LotteryDraw> = readableDatabase.rawQuery(
        "SELECT period, previous, prize, winners FROM draws WHERE base=? ORDER BY period DESC", arrayOf(base.toString())
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) {
            val names = JSONArray(cursor.getString(3))
            add(LotteryDraw(base, cursor.getInt(0), if (cursor.isNull(1)) null else cursor.getInt(1),
                true, cursor.getString(2), List(names.length()) { names.getString(it) }))
        }
    } }

    fun store(draw: LotteryDraw) {
        if (!draw.historic || draw.winners.isEmpty()) return
        writableDatabase.insertWithOnConflict("draws", null, ContentValues().apply {
            put("base", draw.base.toString())
            put("period", draw.number)
            put("previous", draw.previous)
            put("prize", draw.prize)
            put("winners", JSONArray(draw.winners).toString())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
}
