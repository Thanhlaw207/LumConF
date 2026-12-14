package com.example.quanlysanbong

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SanNhaBackendTest {
    private val customer="0909000002"
    private val owner="0909000001"
    private fun draft(day: LocalDate, court: String = "Sân 1") = SnBooking(user=customer,pitchId=1,court=court,
        date=day.toString(),start=1080,duration=90,total=1,deposit=1,name="Khách thử",phone=customer)

    @Test
    fun priceRolesStaleWritesPaymentsAndRefundsAreEnforced() = isolated { store, db, _, _ ->
        val day=LocalDate.now().plusDays(15)
        store.account=customer
        denied { store.service.createCustomer(draft(day).copy(pitchId=2)) }
        val booking=store.service.createCustomer(draft(day))
        assertEquals("PENDING",booking.status)
        assertEquals(0,booking.deposit)
        assertEquals(store.quote(1,booking.court,day,1080,90),booking.total)
        denied { store.service.confirm(booking) }
        denied { store.service.collect(booking) }
        denied { store.service.configureVenue("price:Sân 1:2","1") }
        store.account=owner
        denied { store.service.collect(booking) }
        val confirmed=store.service.confirm(booking)
        denied { store.service.confirm(booking) }
        store.service.collect(confirmed)
        denied { store.service.collect(confirmed) }
        val paid=store.bookings().single()
        assertEquals(paid.total,paid.deposit)
        assertEquals(paid.total.toLong() to 0L,store.service.cashSummary(LocalDate.now(),LocalDate.now()))
        store.account=customer
        store.service.cancel(paid,"Đội không đủ người")
        val cancelled=store.bookings().single()
        assertEquals(paid.total,store.service.refundStatus(paid.id)?.first)
        denied { store.service.refund(cancelled) }
        store.account=owner
        store.service.refund(cancelled)
        denied { store.service.refund(cancelled) }
        assertEquals("PAID",store.service.refundStatus(paid.id)?.second)
        assertEquals(paid.total.toLong() to paid.total.toLong(),store.service.cashSummary(LocalDate.now(),LocalDate.now()))
        db.read { sql ->
            sql.rawQuery("SELECT COUNT(*),SUM(CASE WHEN kind='RECEIPT' THEN amount ELSE -amount END) FROM SN_GiaoDich",null).use {
                assertTrue(it.moveToFirst()); assertEquals(2,it.getInt(0)); assertEquals(0,it.getInt(1))
            }
            sql.rawQuery("SELECT COUNT(*) FROM SN_NhatKy",null).use { assertTrue(it.moveToFirst()); assertEquals(5,it.getInt(0)) }
        }
        assertEquals(1,store.notifications(true).count { it.title=="Có yêu cầu đặt sân mới" })
    }

    @Test
    fun changeApprovalRechecksOccupancyAndKeepsReasonAndOldSlot() = isolated { store, _, context, name ->
        val day=LocalDate.now().plusDays(16)
        store.account=customer
        val original=store.service.createCustomer(draft(day))
        val request=store.service.requestChange(original,day.plusDays(1),1080,"Đội chuyển ngày thi đấu")
        assertEquals("Đội chuyển ngày thi đấu",request.changeReason)
        store.service.createCustomer(draft(day.plusDays(1)))
        store.account=owner
        denied { store.service.decideChange(request,true) }
        assertEquals(original.date,store.bookings().first { it.id==original.id }.date)
        assertEquals(1,store.notifications(true).count { it.title=="Yêu cầu đổi lịch mới" })
        val rejected=store.service.decideChange(request,false)
        assertTrue(rejected.changeDate.isEmpty())
        store.account=customer
        assertEquals(1,store.notifications(false).count { it.title=="Yêu cầu đổi lịch bị từ chối" })
        denied { store.service.requestChange(original,day.plusDays(2),1080,"stale") }
        // A different registered customer cannot modify the original customer's order.
        DatabaseHelper(context,name).use { assertTrue(it.dangKy(NguoiDung(taiKhoan="0909000003",matKhau="TestPass123",
            hoTen="Khách khác",soDienThoai="0909000003",vaiTro="KHACH_HANG"))) }
        store.account="0909000003"
        denied { store.service.requestChange(rejected,day.plusDays(2),1080,"not my booking") }
    }

    @Test
    fun manualBookingLinksToCustomersWhoRegisterLater() = isolated { store, _, context, name ->
        store.account=owner
        val walkin=store.service.createManual(draft(LocalDate.now().plusDays(20)).copy(phone="0909000004",total=500000,deposit=100000))
        assertEquals("walkin:0909000004",walkin.user)
        DatabaseHelper(context,name).use { assertTrue(it.dangKy(NguoiDung(taiKhoan="0909000004",matKhau="TestPass123",
            hoTen="Khách tại quầy",soDienThoai="0909000004",vaiTro="KHACH_HANG"))) }
        store.account="0909000004"
        assertNotNull(store.visibleBooking(walkin.id,false))
        assertEquals(1,store.notifications(false).size)
    }

    @Test
    fun concurrentRequestsCannotReserveTheSameSlot() = isolated { store, _, context, name ->
        store.account=customer
        val other=SanNhaStore(context,name)
        val ready=CountDownLatch(2)
        val go=CountDownLatch(1)
        val executor=Executors.newFixedThreadPool(2)
        try {
            val tasks=listOf(store,other).map { instance -> executor.submit(Callable {
                ready.countDown(); go.await(10,TimeUnit.SECONDS)
                try { instance.service.createCustomer(draft(LocalDate.now().plusDays(17))); true }
                catch(_: SnBusinessException) { false }
            }) }
            assertTrue(ready.await(10,TimeUnit.SECONDS)); go.countDown()
            assertEquals(1,tasks.count { it.get(20,TimeUnit.SECONDS) })
            assertEquals(1,store.bookings().size)
        } finally { executor.shutdownNow() }
    }

    @Test
    fun renamingCourtPreservesLocksPricesAndBookings() = isolated { store, _, _, _ ->
        store.account=customer
        val day=LocalDate.now().plusDays(18)
        store.service.createCustomer(draft(day))
        store.account=owner
        store.service.configureVenue("price:Sân 1:2","456000")
        store.service.lock(1,"Sân 1",day,600,660)
        store.service.editCourt("Sân 1","Sân A","Sân 7","Cỏ mới",true,setOf("Đèn chiếu sáng"))
        assertEquals("Sân A",store.bookings().single().court)
        assertEquals("456000",store.venue("price:Sân A:2"))
        assertTrue(store.blocked(1,"Sân A",day,600,60))
        assertEquals("Đèn chiếu sáng",store.venue("amenities:Sân A"))
        store.service.unlock(1,"Sân A",day,600,660)
        assertFalse(store.blocked(1,"Sân A",day,600,60))
        store.service.configureVenue("active:Sân A","false")
        store.account=customer
        denied { store.service.createCustomer(draft(day.plusDays(1),"Sân A")) }
    }

    @Test
    fun passwordsAreHashedMigratedAndChangedWithoutResettingAccounts() = isolated { _, db, context, name ->
        DatabaseHelper(context,name).use { helper ->
            db.read { sql -> sql.rawQuery("SELECT matKhau FROM NguoiDung WHERE taiKhoan=?",arrayOf(owner)).use {
                assertTrue(it.moveToFirst()); assertTrue(SanNhaPasswords.isHash(it.getString(0)))
                assertNotEquals("ChuSan123",it.getString(0))
            } }
            assertNotNull(helper.dangNhap(owner,"ChuSan123"))
            assertNull(helper.dangNhap(owner,"wrong"))
            assertFalse(helper.doiMatKhau(owner,"wrong","NewPassword123"))
            assertTrue(helper.doiMatKhau(owner,"ChuSan123","NewPassword123"))
            assertNull(helper.dangNhap(owner,"ChuSan123"))
            assertNotNull(helper.dangNhap(owner,"NewPassword123"))
            assertFalse(helper.dangKy(NguoiDung(taiKhoan="bad",matKhau="short",hoTen="",soDienThoai="bad",vaiTro="ADMIN")))
        }
        assertNotEquals(SanNhaPasswords.hash("SamePass123"),SanNhaPasswords.hash("SamePass123"))
    }

    private fun denied(action: () -> Unit) {
        try { action(); fail("Expected business rule rejection") } catch(_: SnBusinessException) { }
    }
    private fun isolated(test: (SanNhaStore,SanNhaDatabase,Context,String) -> Unit) {
        val base=InstrumentationRegistry.getInstrumentation().targetContext
        val id="backend-test-${UUID.randomUUID()}"
        val context=object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = base.getSharedPreferences(id,mode)
        }
        try { test(SanNhaStore(context,"$id.db"),SanNhaDatabase(context,"$id.db"),context,"$id.db") }
        finally { base.deleteDatabase("$id.db"); base.deleteSharedPreferences(id) }
    }
}
