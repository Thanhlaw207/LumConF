package com.example.quanlysanbong

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.textfield.TextInputEditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SanNhaChangeNotificationTest {
    @Test
    fun requestNotifiesOwnerAndApprovalNotifiesOnlyBookingCustomer() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val prefsName="change-notification-test-${UUID.randomUUID()}"
        val isolated=object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                context.getSharedPreferences(prefsName,mode)
        }
        val store=SanNhaStore(isolated,prefsName+".db")
        store.account="0909000002"
        val original=SnBooking(user=store.account,pitchId=1,court="Sân 1",
            date=LocalDate.now().plusDays(10).toString(),start=1080,duration=60,
            total=350000,name="Khách đổi lịch",phone="0901234567")
        store.save(original)
        val newDay=LocalDate.parse(original.date).plusDays(1)
        val activity=instrumentation.startActivitySync(Intent(context,SanNhaActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as SanNhaActivity
        try {
            instrumentation.runOnMainSync {
                activity.store=store; activity.ownerRole=false; activity.selectedBooking=original.id
                activity.pendingDate=newDay; activity.pendingStart=1140
                activity.go("change",true)
                descendants(activity.content).filterIsInstance<TextInputEditText>().single()
                    .setText("Đội thay đổi kế hoạch")
                findText(activity.footer,"Gửi yêu cầu đổi lịch").performClick()
                assertEquals("booking",activity.screen)
                assertEquals(original.date,store.bookings().first { it.id==original.id }.date)
                assertTrue(store.notifications(false).isEmpty())

                store.account="0909000001"; activity.ownerRole=true
                activity.go("owner_home",true)
                assertEquals(1,store.unreadNotifications(true))
                assertTrue(descendants(activity.findViewById(R.id.snHeader)).any {
                    it.contentDescription?.toString()=="Thông báo, 1 chưa đọc"
                })
                activity.go("notifications")
                val request=store.notifications(true).single()
                clickRow(findText(activity.content,"● "+request.title))
                assertEquals("owner_booking",activity.screen)
                assertEquals(0,store.unreadNotifications(true))
                findText(activity.content,"Duyệt yêu cầu đổi lịch").performClick()
                val updated=store.bookings().first { it.id==original.id }
                assertEquals(newDay.toString(),updated.date)
                assertEquals(1140,updated.start)
                assertEquals("",updated.changeDate)
                assertTrue(store.notifications(false).isEmpty())

                store.account=original.user; activity.ownerRole=false
                val reloaded=SanNhaStore(isolated,prefsName+".db")
                val approval=reloaded.notifications(false).single()
                assertEquals("Yêu cầu đổi lịch đã được duyệt",approval.title)
                assertTrue(approval.message.contains(newDay.toString()))
                assertEquals(1,reloaded.unreadNotifications(false))
                activity.go("notifications",true)
                clickRow(findText(activity.content,"● "+approval.title))
                assertEquals("booking",activity.screen)
                assertEquals(original.id,activity.selectedBooking)
                assertEquals(0,store.unreadNotifications(false))
                store.save(updated.copy(deposit=100000))
                assertEquals(1,store.notifications(false).size)

                store.account="another-customer"
                assertTrue(store.notifications(false).isEmpty())
                store.account="demo-owner"
                assertTrue(store.notifications(true).isEmpty())
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            context.deleteSharedPreferences(prefsName)
            context.deleteDatabase(prefsName+".db")
        }
    }

    private fun descendants(view: View): List<View> = listOf(view)+
        if(view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    private fun findText(root: View, value: String): TextView = descendants(root)
        .filterIsInstance<TextView>().first { it.text.toString()==value }

    private fun clickRow(label: View) {
        var target=label
        while(!target.isClickable) target=target.parent as View
        assertTrue(target.performClick())
    }
}
