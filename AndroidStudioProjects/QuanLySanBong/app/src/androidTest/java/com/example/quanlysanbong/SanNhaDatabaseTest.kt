package com.example.quanlysanbong

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SanNhaDatabaseTest {
    @Test
    fun versionSixAndPreferencesMigrateOnceWithoutLosingData() = isolated { context, prefs, name ->
        context.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { db ->
            db.execSQL("CREATE TABLE NguoiDung (id INTEGER PRIMARY KEY, taiKhoan TEXT UNIQUE, matKhau TEXT, hoTen TEXT, soDienThoai TEXT, vaiTro TEXT)")
            db.execSQL("CREATE TABLE SanBong (id INTEGER PRIMARY KEY, tenSan TEXT, loaiSan TEXT, giaThue REAL, trangThai TEXT, chuSanId INTEGER)")
            db.execSQL("INSERT INTO NguoiDung VALUES (1,'0901234567','Password123','Khách cũ','0901234567','KHACH_HANG')")
            db.execSQL("INSERT INTO SanBong VALUES (1,'Sân cũ','7',350000,'Trống',1)")
            db.execSQL("CREATE TABLE DatSan (id INTEGER PRIMARY KEY, ghiChu TEXT)")
            db.execSQL("INSERT INTO DatSan VALUES (1,'Lịch từ bản cũ')")
            db.version=6
        }
        val day=LocalDate.now().plusDays(12)
        val booking=JSONObject().apply {
            put("id","OLD-BOOKING"); put("user","0901234567"); put("pitchId",1); put("court","Sân 1")
            put("date",day.toString()); put("start",1080); put("duration",90); put("total",525000)
            put("name","Khách cũ"); put("phone","0901234567"); put("deposit",150000); put("status","CONFIRMED")
            put("changeDate",day.plusDays(1).toString()); put("changeStart",1140)
        }
        val notification=JSONObject().apply {
            put("id","OLD-NOTICE"); put("bookingId","OLD-BOOKING"); put("user","0901234567")
            put("pitchId",1); put("forOwner",true); put("title","Yêu cầu đổi lịch mới"); put("message","Lịch mới")
        }
        val block=JSONObject().apply {
            put("pitch",1); put("court","Sân 2"); put("date",day.toString()); put("start",600); put("end",660)
        }
        prefs.edit().putString("account","0901234567").putString("bookings",JSONArray().put(booking).toString())
            .putString("bookingNotifications",JSONArray().put(notification).toString())
            .putString("local:blocks",JSONArray().put(block).toString())
            .putStringSet("0901234567:favorites",setOf("1","3"))
            .putString("0901234567:name","Khách cũ").putBoolean("0909000001:notificationRead:OLD-NOTICE",true)
            .putString("local:venue:price:Sân 1:0","280000").commit()
        val store=SanNhaStore(context,name)
        assertEquals(1,store.bookings().size)
        val migrated=store.bookings().single()
        assertEquals(150000,migrated.deposit)
        assertEquals(day.plusDays(1).toString(),migrated.changeDate)
        assertEquals("Khách cũ",store.profile("name"))
        assertTrue(store.favorite(3))
        assertTrue(store.blocked(1,"Sân 2",day,630,60))
        assertEquals("280000",store.venue("price:Sân 1:0"))
        assertEquals(3,store.pitches.size)
        DatabaseHelper(context,name).use { helper ->
            assertEquals(10,helper.readableDatabase.version)
            helper.readableDatabase.rawQuery("SELECT ghiChu FROM DatSan WHERE id=1",null).use {
                assertTrue(it.moveToFirst()); assertEquals("Lịch từ bản cũ",it.getString(0))
            }
            assertNotNull(helper.dangNhap("0901234567","Password123"))
            assertEquals("Sân cũ",helper.layTatCaSanBong().single().tenSan)
        }
        store.account="0909000001"
        assertTrue(store.notificationRead("OLD-NOTICE"))
        assertEquals(1,store.notifications(true).size)
        store.account="0901234567"
        store.save(migrated.copy(date=migrated.changeDate,start=migrated.changeStart,changeDate=""))
        store.markNotificationRead(store.notifications(false).single().id)
        store.setProfile("name","Tên mới")
        // Reopening must not import the stale preference copy over newer SQLite data.
        val reopened=SanNhaStore(context,name)
        assertEquals(day.plusDays(1).toString(),reopened.bookings().single().date)
        assertEquals("Tên mới",reopened.profile("name"))
        assertEquals(0,reopened.unreadNotifications(false))
        val db=SanNhaDatabase(context,name)
        val beforeRollback=reopened.bookings().single()
        try {
            db.transaction { sql ->
                db.putBooking(sql,beforeRollback.copy(name="Must roll back"))
                error("Simulated failed write")
            }
            fail("Expected rollback")
        } catch(_: IllegalStateException) { /* expected */ }
        assertEquals("Khách cũ",reopened.bookings().single().name)
    }

    @Test
    fun newDatabaseStartsWithoutMockBookingsAndPersistsVenueEdits() = isolated { context, _, name ->
        val store=SanNhaStore(context,name)
        DatabaseHelper(context,name).use { helper ->
            assertEquals("CHU_SAN",helper.dangNhap("0909000001","ChuSan123")?.vaiTro)
            assertEquals("KHACH_HANG",helper.dangNhap("0909000002","Khach123")?.vaiTro)
            helper.writableDatabase.execSQL("UPDATE NguoiDung SET matKhau='Changed123' WHERE taiKhoan='0909000001'")
            helper.writableDatabase.version=7
        }
        DatabaseHelper(context,name).use { helper ->
            assertNotNull(helper.dangNhap("0909000001","Changed123"))
            helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM NguoiDung",null).use {
                assertTrue(it.moveToFirst()); assertEquals(2,it.getInt(0))
            }
        }
        store.account="new-customer"
        assertTrue(store.bookings().isEmpty())
        store.setVenue("courts","Sân A,Sân B")
        store.setVenueSetting("active:Sân B",false)
        store.toggleFavorite(2)
        val reopened=SanNhaStore(context,name)
        assertEquals(listOf("Sân A","Sân B"),reopened.courts())
        assertFalse(reopened.venueSetting("active:Sân B",true))
        assertTrue(reopened.favorite(2))
        // Catalog values must come from SQLite, not a hard-coded list in the store.
        SanNhaDatabase(context,name).transaction { it.execSQL("UPDATE SN_CumSan SET name='Sân từ SQLite' WHERE id=1") }
        assertEquals("Sân từ SQLite",reopened.pitches.first().name)
        reopened.account="demo-owner"; reopened.seedDemo()
        assertTrue(reopened.bookings().isNotEmpty())
        assertTrue(reopened.bookings().all { it.user.startsWith("demo-") })
    }

    private fun isolated(test: (Context, SharedPreferences, String) -> Unit) {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val id="sqlite-test-${UUID.randomUUID()}"
        val context=object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = base.getSharedPreferences(id,mode)
        }
        try { test(context,base.getSharedPreferences(id,Context.MODE_PRIVATE),"$id.db") }
        finally { base.deleteDatabase("$id.db"); base.deleteSharedPreferences(id) }
    }
}
