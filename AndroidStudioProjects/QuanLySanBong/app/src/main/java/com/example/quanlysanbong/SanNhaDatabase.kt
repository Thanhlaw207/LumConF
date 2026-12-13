package com.example.quanlysanbong

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray

/** SQLite persistence for the current UI, sharing the existing account database. */
class SanNhaDatabase(private val context: Context, private val name: String) {
    fun <T> read(action: (SQLiteDatabase) -> T): T = DatabaseHelper(context,name).use { action(it.readableDatabase) }
    fun <T> transaction(action: (SQLiteDatabase) -> T): T = DatabaseHelper(context,name).use { helper ->
        val db=helper.writableDatabase
        db.beginTransaction()
        try { action(db).also { db.setTransactionSuccessful() } } finally { db.endTransaction() }
    }

    fun config(key: String, default: String = ""): String = read { db -> config(db,key,default) }
    fun config(db: SQLiteDatabase, key: String, default: String = ""): String =
        db.rawQuery("SELECT value FROM SN_CauHinh WHERE key=?",arrayOf(key)).use { if(it.moveToFirst()) it.getString(0) else default }
    fun putConfig(db: SQLiteDatabase, key: String, value: String) {
        db.insertWithOnConflict("SN_CauHinh",null,ContentValues().apply { put("key",key); put("value",value) },SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun putConfig(key: String, value: String) = transaction { putConfig(it,key,value) }

    fun pitches(): List<SnPitch> = read { db ->
        db.rawQuery("SELECT * FROM SN_CumSan ORDER BY id",null).use { c -> buildList {
            while(c.moveToNext()) add(SnPitch(c.getInt(0),c.getString(1),c.getString(2),c.getInt(3),
                c.getString(4),c.getDouble(5),when(c.getString(6)) {
                    "pitch_d3" -> R.drawable.pitch_d3
                    "pitch_caudo" -> R.drawable.pitch_caudo
                    else -> R.drawable.pitch_giadinh
                },c.getInt(7)))
        } }
    }
    fun bookings(): List<SnBooking> = read { bookings(it) }
    fun bookings(db: SQLiteDatabase): List<SnBooking> = db.rawQuery("SELECT * FROM SN_DatSan ORDER BY date,start",null).use { c ->
        buildList { while(c.moveToNext()) add(SnBooking(
            c.getString(0),c.getString(1),c.getInt(2),c.getString(3),c.getString(4),c.getInt(5),c.getInt(6),
            c.getInt(7),c.getString(8),c.getString(9),c.getString(10),c.getInt(11),c.getString(12),
            c.getString(13),c.getInt(14),c.getInt(15)!=0,c.getString(16),c.getInt(17))) }
    }
    fun putBooking(db: SQLiteDatabase, b: SnBooking) {
        val values=ContentValues().apply {
            put("id",b.id); put("user",b.user); put("pitchId",b.pitchId); put("court",b.court)
            put("date",b.date); put("start",b.start); put("duration",b.duration); put("total",b.total)
            put("name",b.name); put("phone",b.phone); put("note",b.note); put("deposit",b.deposit)
            put("status",b.status); put("changeDate",b.changeDate); put("changeStart",b.changeStart); put("reviewed",b.reviewed)
            put("changeReason",b.changeReason)
            put("revision",b.revision)
        }
        if(db.update("SN_DatSan",values,"id=?",arrayOf(b.id))==0) db.insertOrThrow("SN_DatSan",null,values)
    }
    fun putNotification(db: SQLiteDatabase, n: SnNotification) {
        db.insertOrThrow("SN_ThongBao",null,ContentValues().apply {
            put("id",n.id); put("bookingId",n.bookingId); put("user",n.user); put("pitchId",n.pitchId)
            put("forOwner",n.forOwner); put("title",n.title); put("message",n.message)
        })
    }
    fun notifications(): List<SnNotification> = read { db ->
        db.rawQuery("SELECT id,bookingId,user,pitchId,forOwner,title,message FROM SN_ThongBao ORDER BY sequence DESC",null).use { c ->
            buildList { while(c.moveToNext()) add(SnNotification(c.getString(0),c.getString(1),c.getString(2),
                c.getInt(3),c.getInt(4)!=0,c.getString(5),c.getString(6))) }
        }
    }
    fun favorite(user: String, pitch: Int) = read { db ->
        db.rawQuery("SELECT 1 FROM SN_YeuThich WHERE user=? AND pitchId=?",arrayOf(user,pitch.toString())).use { it.moveToFirst() }
    }
    fun toggleFavorite(user: String, pitch: Int) = transaction { db ->
        if(db.delete("SN_YeuThich","user=? AND pitchId=?",arrayOf(user,pitch.toString()))==0) putFavorite(db,user,pitch)
    }
    private fun putFavorite(db: SQLiteDatabase, user: String, pitch: Int) {
        db.insertWithOnConflict("SN_YeuThich",null,ContentValues().apply { put("user",user); put("pitchId",pitch) },SQLiteDatabase.CONFLICT_IGNORE)
    }
    fun blocked(scope: String, pitch: Int, court: String, day: String, start: Int, duration: Int) = read { db ->
        blocked(db,scope,pitch,court,day,start,duration)
    }
    fun blocked(db: SQLiteDatabase, scope: String, pitch: Int, court: String, day: String, start: Int, duration: Int): Boolean =
        db.rawQuery("SELECT 1 FROM SN_KhoaGio WHERE scope=? AND pitchId=? AND court=? AND date=? AND start<? AND end>?",
            arrayOf(scope,pitch.toString(),court,day,(start+duration).toString(),start.toString())).use { it.moveToFirst() }
    fun block(scope: String, pitch: Int, court: String, day: String, start: Int, end: Int) = transaction { db ->
        putBlock(db,scope,pitch,court,day,start,end)
    }
    fun putBlock(db: SQLiteDatabase, scope: String, pitch: Int, court: String, day: String, start: Int, end: Int) {
        db.insertOrThrow("SN_KhoaGio",null,ContentValues().apply {
            put("scope",scope); put("pitchId",pitch); put("court",court); put("date",day); put("start",start); put("end",end)
        })
    }

    /** Import once, atomically; keep the original preferences as a recovery copy. */
    fun migrate(prefs: SharedPreferences) = transaction { db ->
        if(config(db,"migration:sharedPreferences")=="done") return@transaction
        val oldBookings=JSONArray(prefs.getString("bookings","[]"))
        for(i in 0 until oldBookings.length()) oldBookings.getJSONObject(i).let { j ->
            putBooking(db,SnBooking(j.getString("id"),j.getString("user"),j.getInt("pitchId"),j.getString("court"),
                j.getString("date"),j.getInt("start"),j.getInt("duration"),j.getInt("total"),j.getString("name"),
                j.getString("phone"),j.optString("note"),j.optInt("deposit"),j.getString("status"),
                j.optString("changeDate"),j.optInt("changeStart"),j.optBoolean("reviewed")))
        }
        val notices=JSONArray(prefs.getString("bookingNotifications","[]"))
        for(i in 0 until notices.length()) notices.getJSONObject(i).let { j ->
            putNotification(db,SnNotification(j.getString("id"),j.getString("bookingId"),j.getString("user"),
                j.getInt("pitchId"),j.getBoolean("forOwner"),j.getString("title"),j.getString("message")))
        }
        for(scope in listOf("demo","local")) {
            val blocks=JSONArray(prefs.getString("$scope:blocks","[]"))
            for(i in 0 until blocks.length()) blocks.getJSONObject(i).let { j ->
                putBlock(db,scope,j.getInt("pitch"),j.getString("court"),j.getString("date"),j.getInt("start"),j.getInt("end"))
            }
        }
        val excluded=setOf("account","owner","remember","bookings","bookingNotifications","demo:blocks","local:blocks")
        prefs.all.forEach { (key,value) ->
            if(key.endsWith(":favorites") && value is Set<*>) {
                value.forEach { it.toString().toIntOrNull()?.let { pitch -> putFavorite(db,key.removeSuffix(":favorites"),pitch) } }
            } else if(key !in excluded && value!=null) putConfig(db,key,value.toString())
        }
        putConfig(db,"migration:sharedPreferences","done")
    }

    companion object {
        fun createSchema(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS SN_CumSan (
                id INTEGER PRIMARY KEY, name TEXT NOT NULL, address TEXT NOT NULL, rate INTEGER NOT NULL,
                rating TEXT NOT NULL, distance REAL NOT NULL, image TEXT NOT NULL, players INTEGER NOT NULL)""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS SN_DatSan (
                id TEXT PRIMARY KEY, user TEXT NOT NULL, pitchId INTEGER NOT NULL, court TEXT NOT NULL,
                date TEXT NOT NULL, start INTEGER NOT NULL, duration INTEGER NOT NULL, total INTEGER NOT NULL,
                name TEXT NOT NULL, phone TEXT NOT NULL, note TEXT NOT NULL, deposit INTEGER NOT NULL,
                status TEXT NOT NULL, changeDate TEXT NOT NULL, changeStart INTEGER NOT NULL, reviewed INTEGER NOT NULL)""")
            val columns=db.rawQuery("PRAGMA table_info(SN_DatSan)",null).use { c ->
                buildSet { while(c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
            }
            if("changeReason" !in columns) db.execSQL("ALTER TABLE SN_DatSan ADD COLUMN changeReason TEXT NOT NULL DEFAULT ''")
            if("revision" !in columns) db.execSQL("ALTER TABLE SN_DatSan ADD COLUMN revision INTEGER NOT NULL DEFAULT 0")
            db.execSQL("""CREATE TABLE IF NOT EXISTS SN_NhatKy (
                sequence INTEGER PRIMARY KEY AUTOINCREMENT, actor TEXT NOT NULL, action TEXT NOT NULL,
                bookingId TEXT NOT NULL, detail TEXT NOT NULL, createdAt TEXT NOT NULL)""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS SN_GiaoDich (
                id TEXT PRIMARY KEY, bookingId TEXT NOT NULL, actor TEXT NOT NULL, amount INTEGER NOT NULL CHECK(amount>0),
                kind TEXT NOT NULL CHECK(kind IN ('RECEIPT','REFUND')), createdAt TEXT NOT NULL)""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS SN_HoanTien (
                bookingId TEXT PRIMARY KEY, amount INTEGER NOT NULL CHECK(amount>0), status TEXT NOT NULL CHECK(status IN ('PENDING','PAID')))""")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_SN_DatSan_schedule ON SN_DatSan(pitchId,court,date,start)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_SN_DatSan_user ON SN_DatSan(user,date)")
            db.execSQL("""CREATE TABLE IF NOT EXISTS SN_ThongBao (
                sequence INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT NOT NULL UNIQUE, bookingId TEXT NOT NULL,
                user TEXT NOT NULL, pitchId INTEGER NOT NULL, forOwner INTEGER NOT NULL,
                title TEXT NOT NULL, message TEXT NOT NULL)""")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_SN_ThongBao_recipient ON SN_ThongBao(user,forOwner)")
            db.execSQL("CREATE TABLE IF NOT EXISTS SN_CauHinh (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS SN_YeuThich (user TEXT NOT NULL, pitchId INTEGER NOT NULL, PRIMARY KEY(user,pitchId))")
            db.execSQL("""CREATE TABLE IF NOT EXISTS SN_KhoaGio (
                id INTEGER PRIMARY KEY AUTOINCREMENT, scope TEXT NOT NULL, pitchId INTEGER NOT NULL,
                court TEXT NOT NULL, date TEXT NOT NULL, start INTEGER NOT NULL, end INTEGER NOT NULL)""")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_SN_KhoaGio_schedule ON SN_KhoaGio(scope,pitchId,court,date)")
            // Initial venue catalog, not fabricated customer bookings or accounts.
            listOf(
                arrayOf(1,"Sân bóng Gia Định","2A Phan Chu Trinh, Bình Thạnh",350000,"4,9 (128)",1.2,"pitch_giadinh",7),
                arrayOf(2,"Sân bóng D3","Đường D3, Bình Thạnh",380000,"4,8 (96)",2.4,"pitch_d3",7),
                arrayOf(3,"Sân bóng Cầu Đỏ","12 Nguyễn Xí, Bình Thạnh",320000,"4,7 (84)",3.1,"pitch_caudo",7)
            ).forEach { db.execSQL("INSERT OR IGNORE INTO SN_CumSan VALUES (?,?,?,?,?,?,?,?)",it) }
        }
    }
}
