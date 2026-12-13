package com.example.quanlysanbong

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Explicit opt-in recording: -e recordDemo true. Never runs during ordinary tests. */
@RunWith(AndroidJUnit4::class)
class SanNhaVideoDemo {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private lateinit var activity: SanNhaActivity
    private lateinit var folder: File
    private var epoch=0L
    private val scenes=JSONArray()
    private val customer="0909000002"
    private val owner="0909000001"
    private fun ui(action: () -> Unit) = instrumentation.runOnMainSync { action() }
    private fun views(root: View): List<View> = listOf(root)+if(root is ViewGroup)
        (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun input(hint: String, value: String) {
        val field=views(activity.window.decorView).filterIsInstance<TextInputEditText>().first { it.hint?.toString()==hint }
        field.setText(value)
    }
    private fun click(value: String) {
        val target=views(activity.window.decorView).filterIsInstance<TextView>().first { it.text.toString()==value && it is MaterialButton }
        target.performClick()
    }
    private fun dialogYes() {
        val root=instrumentation.uiAutomation.rootInActiveWindow
        fun find(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
            if(node==null) return false
            if(node.viewIdResourceName=="android:id/button1" || (node.isClickable && node.text?.toString()=="Xác nhận"))
                return node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            for(i in 0 until node.childCount) if(find(node.getChild(i))) return true
            return false
        }
        check(find(root)) { "No positive dialog button" }
        instrumentation.waitForIdleSync()
    }
    private fun route(name: String) = ui { activity.go(name,true) }
    private fun scroll(bottom: Boolean) = ui { activity.findViewById<ScrollView>(R.id.snScroll).smoothScrollTo(0,if(bottom) activity.content.height else 0) }
    private fun shot(chapter: String, title: String, caption: String, seconds: Int = 4) {
        instrumentation.waitForIdleSync(); SystemClock.sleep(250)
        val at=(SystemClock.elapsedRealtime()-epoch)/1000.0
        scenes.put(JSONObject().put("start",at).put("chapter",chapter).put("title",title).put("caption",caption))
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(folder,"frame-${scenes.length().toString().padStart(3,'0')}.jpg").outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG,80,it) }
            bitmap.recycle()
        }
        println("DEMO_SCENE ${scenes.length()}: $title")
        File(folder,"events.json").writeText(scenes.toString(2))
        SystemClock.sleep(seconds*1000L)
    }
    private fun login(asOwner: Boolean) {
        ui {
            activity.ownerRole=asOwner; activity.go("login",true)
            input("Nhập số điện thoại",if(asOwner) owner else customer)
            input("Nhập mật khẩu",if(asOwner) "ChuSan123" else "Khach123")
        }
        shot(if(asOwner) "CHỦ SÂN" else "KHÁCH HÀNG","Đăng nhập ${if(asOwner) "chủ sân" else "khách hàng"}","Chọn đúng vai trò. Mật khẩu được lưu dưới dạng băm trong SQLite.",3)
        ui { click("Đăng nhập  →") }
        instrumentation.waitForIdleSync()
        assertEquals(if(asOwner) "owner_home" else "home",activity.screen)
    }

    @Test
    fun recordAllFeatures() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("recordDemo")=="true")
        val context=instrumentation.targetContext
        val id="video-demo-${System.currentTimeMillis()}"
        val isolated=object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = context.getSharedPreferences(id,mode)
        }
        val store=SanNhaStore(isolated,"$id.db")
        val day=LocalDate.now().plusDays(2)
        val phone="098"+(System.currentTimeMillis()%10000000).toString().padStart(7,'0')
        val past=SnBooking(id="VIDEO-HISTORY",user=customer,pitchId=1,court="Sân 1",date=LocalDate.now().minusDays(2).toString(),
            start=1080,duration=60,total=350000,deposit=350000,name="Nguyễn Minh",phone=customer,status="CONFIRMED")
        store.save(past)
        store.account=owner
        store.service.createManual(SnBooking(user=customer,pitchId=1,court="Sân 3",date=LocalDate.now().toString(),
            start=1320,duration=60,total=350000,deposit=150000,name="Đội Thành Công",phone=customer))
        store.account=""
        folder=File(context.getExternalFilesDir(null),"demo_video").apply { mkdirs() }
        activity=instrumentation.startActivitySync(Intent(context,SanNhaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as SanNhaActivity
        ui { activity.store=store; activity.ownerRole=false; activity.go("login",true) }
        val record=instrumentation.uiAutomation.executeShellCommand("screenrecord --size 720x1600 --bit-rate 4000000 --time-limit 0 /sdcard/sannha_demo_raw.mp4")
        epoch=SystemClock.elapsedRealtime()
        SystemClock.sleep(1200)
        var registered=false
        try {
            shot("GIỚI THIỆU","Sân Nhà · Demo toàn bộ ứng dụng","Quay trực tiếp bản Android native. Dữ liệu trong video được tạo riêng để trình diễn.",6)
            route("register")
            shot("TÀI KHOẢN","Đăng ký tài khoản","Biểu mẫu họ tên, số điện thoại, mật khẩu và xác nhận điều khoản.")
            ui {
                input("Nhập họ và tên","Nguyễn Minh Demo"); input("Nhập số điện thoại",phone)
                input("Tạo mật khẩu","DemoPass123"); input("Nhập lại mật khẩu","DemoPass123")
                views(activity.content).filterIsInstance<CheckBox>().first { it.text.startsWith("Tôi ") }.isChecked=true
            }
            scroll(true); shot("TÀI KHOẢN","Kiểm tra thông tin đăng ký","Số điện thoại 10 chữ số; mật khẩu có chữ và số; xác nhận điều khoản.")
            ui { click("Đăng ký  →") }; assertEquals("login",activity.screen); registered=true
            DatabaseHelper(isolated,"$id.db").use { assertTrue(it.dangKy(NguoiDung(taiKhoan=phone,matKhau="DemoPass123",hoTen="Nguyễn Minh Demo",soDienThoai=phone,vaiTro="KHACH_HANG"))) }
            ui { input("Nhập số điện thoại",phone); input("Nhập mật khẩu","DemoPass123"); click("Đăng nhập  →") }
            route("profile"); shot("TÀI KHOẢN","Hồ sơ cá nhân","Cập nhật tên và email. Số điện thoại đăng nhập được bảo vệ.")
            ui { input("Nhập email","demo@sannha.example"); click("Lưu thay đổi") }
            route("security")
            ui { input("Nhập mật khẩu hiện tại","DemoPass123"); input("Tối thiểu 8 ký tự, gồm chữ và số","NewDemo123"); input("Nhập lại mật khẩu mới","NewDemo123") }
            shot("TÀI KHOẢN","Đổi mật khẩu","Xác minh mật khẩu hiện tại trước khi lưu mật khẩu mới.")
            ui { click("Đổi mật khẩu") }
            DatabaseHelper(context).use { assertNotNull(it.dangNhap(phone,"NewDemo123")) }

            login(false)
            shot("KHÁCH HÀNG","Trang chủ · Tìm sân bóng","Danh sách địa điểm, ảnh sân, giá tham khảo và tìm kiếm.",5)
            scroll(true); shot("KHÁCH HÀNG","Khám phá danh sách sân","Cuộn để xem các địa điểm. Gia Định đang tiếp nhận yêu cầu đặt sân.")
            ui { activity.query="Gia Định"; activity.go("search",true) }
            shot("KHÁCH HÀNG","Tìm kiếm sân","Tìm theo tên và khu vực, kết hợp ngày, giờ và khoảng giá.")
            route("filter"); shot("KHÁCH HÀNG","Bộ lọc tìm kiếm","Bộ lọc loại sân, khoảng cách, mức giá và sắp xếp.")
            scroll(true); shot("KHÁCH HÀNG","Tùy chọn bộ lọc","Điều chỉnh tiêu chí trước khi tìm sân trống.")
            ui { activity.query=""; activity.pitchId=1; activity.court="Sân 1"; activity.day=day; activity.start=1080; activity.duration=90; activity.go("pitch",true) }
            shot("KHÁCH HÀNG","Chi tiết sân bóng Gia Định","Ảnh sân, địa chỉ, giá, thông tin liên hệ và chính sách.")
            ui { store.toggleFavorite(1); activity.render() }
            scroll(true); shot("KHÁCH HÀNG","Tiện ích và chính sách","Xem tiện ích, chính sách đổi/hủy và lưu sân yêu thích.")
            ui { click("Chọn lịch ra sân") }
            shot("ĐẶT SÂN","Chọn ngày · sân · giờ","Các ô trống dựa trên dữ liệu SQLite; khoảng đã đặt hoặc khóa sẽ bị chặn.",5)
            ui { activity.pickDate(day) { activity.day=it; activity.render() } }
            shot("ĐẶT SÂN","Hộp chọn ngày","Có thể chọn ngày bằng lịch thay vì chỉ các ngày gợi ý.",3); pressBack()
            ui { activity.start=1170; activity.render() }
            shot("ĐẶT SÂN","Khung giờ 19:30 · 90 phút","Chọn thời lượng. Giá được tính theo các khung giờ và cuối tuần.")
            ui { activity.contactName="Nguyễn Minh"; activity.contactPhone=customer; click("Tiếp tục đặt sân  →") }
            shot("ĐẶT SÂN","Thông tin liên hệ","Tên khách, số điện thoại và ghi chú được lưu cùng đơn.")
            ui { input("Đội mình cần thuê 2 áo bib…","Chuẩn bị áo phân đội và bóng"); input("Nhập mã ưu đãi","RASAN20"); click("Áp dụng mã") }
            scroll(true); shot("ĐẶT SÂN","Áp dụng ưu đãi · Kiểm tra tổng tiền","Mã RASAN20 giảm 20.000đ khi đủ điều kiện; backend tính lại giá khi ghi đơn.")
            ui { views(activity.content).filterIsInstance<CheckBox>().first { it.text.startsWith("Tôi ") }.isChecked=true; click("Tiếp tục gửi yêu cầu") }
            shot("ĐẶT SÂN","Gửi yêu cầu đặt sân","Không thu tiền trực tuyến. Khách gửi yêu cầu để chủ sân kiểm tra và xác nhận.")
            ui { click("Gửi yêu cầu đặt sân") }; assertEquals("success",activity.screen)
            val bookingId=activity.selectedBooking
            shot("ĐẶT SÂN","Yêu cầu đã được lưu","Đơn ở trạng thái chờ xác nhận, tiền đã nhận bằng 0; chủ sân có thông báo.",5)
            route("bookings"); shot("ĐẶT SÂN","Lịch đặt của khách","Theo dõi lịch sắp tới, lịch đã hoàn thành và lịch đã hủy.")
            ui { activity.selectedBooking=bookingId; activity.go("booking",true) }
            shot("ĐỔI LỊCH","Chi tiết đơn đặt sân","Theo dõi trạng thái, tổng tiền, khoản đã nhận và chính sách áp dụng.")
            ui { activity.pendingDate=day.plusDays(1); activity.pendingStart=1080; activity.go("change",true); input("Nhập lý do đổi lịch","Đội mình chuyển sang ngày mai để đủ thành viên.") }
            shot("ĐỔI LỊCH","Gửi đề xuất đổi lịch","Lưu ngày giờ mới và lý do. Lịch cũ vẫn được giữ cho đến khi chủ sân duyệt.",5)
            ui { click("Gửi yêu cầu đổi lịch") }; assertTrue(activity.currentBooking!!.changeReason.isNotBlank())
            shot("ĐỔI LỊCH","Yêu cầu đang chờ duyệt","Thông tin đề xuất được giữ trên đơn, chủ sân nhận thông báo riêng.")

            login(true)
            shot("CHỦ SÂN","Trang chủ · Tổng quan vận hành","Xem lịch hôm nay, khoản đã nhận, yêu cầu đổi lịch và các thao tác nhanh.",5)
            route("notifications"); shot("CHỦ SÂN","Thông báo đặt sân và đổi lịch","Thông báo chưa đọc được đánh dấu riêng, gắn với đúng đơn đặt sân.",5)
            ui { activity.selectedBooking=bookingId; activity.go("owner_booking",true) }
            shot("CHỦ SÂN","Kiểm tra và xác nhận lịch đặt","Chủ sân kiểm tra khách, giờ đá, trạng thái và tiền đã nhận.")
            ui { click("Xác nhận lịch đặt") }; assertEquals("CONFIRMED",activity.currentBooking!!.status)
            scroll(true); shot("CHỦ SÂN","Duyệt đề xuất đổi lịch","Hiển thị lý do khách gửi. Khi duyệt, backend kiểm tra lại giờ trống.")
            ui { click("Duyệt yêu cầu đổi lịch") }; assertTrue(activity.currentBooking!!.changeDate.isBlank())
            shot("CHỦ SÂN","Đổi lịch được chấp thuận","Lịch chính thức được cập nhật, lịch cũ giải phóng và khách nhận kết quả.")
            ui { activity.ownerSelectedDate=day.plusDays(1); activity.court="Sân 1"; activity.go("owner_schedule",true) }
            shot("CHỦ SÂN","Lịch sân theo ngày","Chọn ngày và sân con để xem khoảng trống, đã đặt hoặc bị khóa.")
            ui { activity.pickTime(480) { } }; shot("CHỦ SÂN","Hộp chọn giờ","Thao tác chọn giờ dùng hộp thoại Android native.",3); pressBack()
            ui { store.service.lock(1,"Sân 1",day.plusDays(1),480,540); activity.render() }
            scroll(false); shot("CHỦ SÂN","Khóa giờ không nhận khách","Chủ sân khóa khung 08:00–09:00; khách không thể đặt giao với khoảng khóa.")
            ui { store.service.unlock(1,"Sân 1",day.plusDays(1),480,540); activity.render() }
            shot("CHỦ SÂN","Mở lại khung giờ","Mở khóa để tiếp tục nhận lịch ở khoảng thời gian đó.",3)
            ui { activity.day=day; activity.start=1080; activity.duration=90; activity.court="Sân 2"; activity.go("owner_manual",true)
                input("Nhập họ và tên","Đội Minh FC"); input("Nhập số điện thoại",customer); input("0","100000")
                input("Chuẩn bị áo phân đội, bóng…","Đặt tại quầy, nhận cọc bằng tiền mặt") }
            shot("CHỦ SÂN","Tạo đơn đặt sân tại quầy","Điền khách, sân và giờ đá; đơn được liên kết với tài khoản theo số điện thoại.")
            scroll(true); shot("CHỦ SÂN","Giá và khoản cọc đã nhận","Chủ sân nhập giá thuê và khoản tiền thực tế đã nhận; không tự chuyển tiền.")
            ui { click("Xác nhận tạo lịch") }; SystemClock.sleep(350)
            shot("CHỦ SÂN","Xác nhận đơn tại quầy","Hộp thoại kiểm tra lại ngày, giờ, tổng giá và cọc trước khi lưu.",3); dialogYes()
            assertEquals("owner_booking",activity.screen)
            shot("CHỦ SÂN","Đơn tại quầy đã được tạo","Lịch và khoản cọc được ghi cùng transaction, có lịch sử thao tác.")
            ui { activity.selectedBooking=bookingId; activity.go("owner_booking",true) }
            ui { val button=views(activity.footer).filterIsInstance<MaterialButton>().first { it.text.startsWith("Thu nốt") }; button.performClick() }
            SystemClock.sleep(250); shot("THU TIỀN","Ghi nhận khoản đã nhận","Chỉ xác nhận khi chủ sân thực tế đã nhận tiền; không phải cổng thanh toán.",4); dialogYes()
            shot("THU TIỀN","Đơn đã thanh toán đủ","Số tiền còn phải thu về 0. Ghi nhận lặp bị lớp nghiệp vụ từ chối.")

            login(false); route("notifications")
            shot("KHÁCH HÀNG","Nhận kết quả đổi lịch và thanh toán","Khách nhận thông báo xác nhận, duyệt lịch mới và khoản chủ sân ghi nhận.",5)
            ui { activity.selectedBooking=bookingId; activity.go("booking",true) }
            shot("KHÁCH HÀNG","Lịch mới trong chi tiết đơn","Ngày giờ đã được cập nhật sau khi chủ sân duyệt.")
            ui { activity.pendingDate=day.plusDays(2); activity.pendingStart=1080; activity.go("change",true); input("Nhập lý do đổi lịch","Xin đổi thêm một ngày vì đội bận đột xuất."); click("Gửi yêu cầu đổi lịch") }
            shot("ĐỔI LỊCH","Đề xuất khác để minh họa từ chối","Chủ sân có thể từ chối; lịch đã được chốt trước đó vẫn giữ nguyên.",3)
            login(true)
            ui { activity.selectedBooking=bookingId; activity.go("owner_booking",true) }
            scroll(true); shot("ĐỔI LỊCH","Từ chối yêu cầu đổi lịch","Cùng một màn hình hỗ trợ duyệt hoặc từ chối đề xuất của khách.")
            ui { click("Từ chối đổi lịch") }
            login(false); route("notifications"); shot("ĐỔI LỊCH","Khách nhận thông báo từ chối","Lịch chính thức không bị thay đổi; lịch sử thông báo vẫn được giữ.")
            ui { activity.selectedBooking=bookingId; activity.go("cancel",true) }
            shot("HỦY & HOÀN TIỀN","Hủy đơn · Kiểm tra chính sách","Đơn trong video còn hơn 24 giờ nên đủ điều kiện lập khoản hoàn tiền đã nhận.",5)
            scroll(true); shot("HỦY & HOÀN TIỀN","Kiểm tra khoản cần hoàn","Ứng dụng ghi nhận khoản phải trả; chưa thực hiện hoàn tiền qua ngân hàng.")
            ui { click("Xác nhận hủy đặt sân") }; SystemClock.sleep(250); dialogYes()
            ui { activity.bookingTab="Đã hủy"; activity.go("bookings",true) }
            shot("HỦY & HOÀN TIỀN","Đơn đã hủy và giải phóng giờ","Khách theo dõi đơn trong tab Đã hủy. Khoản cần hoàn được lưu riêng.")
            login(true)
            ui { activity.selectedBooking=bookingId; activity.go("owner_booking",true) }
            shot("HỦY & HOÀN TIỀN","Chủ sân xử lý khoản cần hoàn","Mở đơn đã hủy để xem khoản tiền cần trả lại cho khách.")
            ui { views(activity.content).filterIsInstance<MaterialButton>().first { it.text.startsWith("Ghi nhận đã hoàn") }.performClick() }
            SystemClock.sleep(250); shot("HỦY & HOÀN TIỀN","Xác nhận đã trả tiền thực tế","Sau khi hoàn tiền ngoài ứng dụng, chủ sân ghi nhận để đóng khoản phải hoàn.",3); dialogYes()
            shot("HỦY & HOÀN TIỀN","Hoàn tiền đã được ghi nhận","Có giao dịch hoàn và thông báo cho khách; thao tác lặp sẽ bị chặn.")

            ui { activity.go("owner_pitches",true) }; shot("QUẢN LÝ SÂN","Danh sách sân của tôi","Xem sân đang hoạt động, số lượt hôm nay và liên kết đến lịch sân.")
            scroll(true); shot("QUẢN LÝ SÂN","Quản lý các sân con","Từ danh sách có thể mở lịch, chỉnh sửa hoặc thêm sân con.")
            ui { store.service.configureVenue("courts",(store.courts()+"Sân 4").joinToString(",")); activity.render() }
            scroll(true); shot("QUẢN LÝ SÂN","Thêm sân con","Sân mới được lưu vào SQLite, tên trùng hoặc không hợp lệ bị từ chối.")
            ui { activity.court="Sân 2"; activity.go("owner_edit",true) }
            shot("QUẢN LÝ SÂN","Chỉnh sửa thông tin sân","Tên sân, loại sân, mặt sân và các tiện ích.")
            ui { input("Nhập tên sân","Sân B"); input("Cỏ nhân tạo","Cỏ nhân tạo mới") }
            scroll(true); shot("QUẢN LÝ SÂN","Bật/tắt nhận lịch và lưu thay đổi","Đổi tên vẫn giữ lịch đặt, tiền đã nhận, bảng giá và khóa giờ.")
            ui { click("Lưu thay đổi") }
            ui { activity.court="Sân B"; activity.go("owner_prices",true) }
            shot("QUẢN LÝ SÂN","Bảng giá theo khung giờ","Giá sáng, chiều, cao điểm và phụ thu cuối tuần; đơn đã chốt giữ giá cũ.",5)
            ui { store.service.configureVenue("price:Sân B:0","280000"); activity.render() }
            shot("QUẢN LÝ SÂN","Lưu bảng giá mới","Giá mới có hiệu lực với đơn tạo tiếp theo, không sửa tổng tiền các đơn trước.")
            route("owner_revenue"); shot("DOANH THU","Tổng quan doanh thu","Tổng giá trị đơn đã xác nhận theo ngày đá, khoản đã nhận và còn phải thu.",5)
            scroll(true); shot("DOANH THU","Dòng tiền thu · hoàn · thu ròng","Sổ tiền theo ngày ghi nhận; biểu đồ theo giờ, thống kê theo sân và giao dịch gần đây.",6)
            route("owner_account"); shot("CHỦ SÂN","Tài khoản và cài đặt vận hành","Thông tin chủ sân, ngân hàng, tùy chọn thông báo và hỗ trợ.")
            scroll(true); shot("CHỦ SÂN","Thông báo và hỗ trợ chủ sân","Các tùy chọn được lưu trên thiết bị; chưa có thông báo đẩy giữa điện thoại.")

            login(false); route("notifications"); shot("KHÁCH HÀNG","Thông báo hoàn tiền","Khách xem lịch sử trạng thái của đơn và khoản chủ sân đã ghi nhận hoàn.")
            ui { views(activity.content).filterIsInstance<TextView>().first { it.text.toString()=="Đọc tất cả" }.performClick() }
            shot("KHÁCH HÀNG","Đánh dấu đã đọc","Số chưa đọc và dấu trên chuông được cập nhật theo tài khoản.",3)
            route("favorites"); shot("KHÁCH HÀNG","Sân yêu thích","Các sân đã lưu giúp khách tìm lại nhanh khi đặt lần tiếp theo.")
            route("offers"); shot("KHÁCH HÀNG","Ưu đãi và mã giảm giá","Xem điều kiện mã SAN50, RASAN20 và kiểm tra mã trước khi áp dụng.")
            ui { activity.bookingTab="Hoàn thành"; activity.go("bookings",true) }
            shot("KHÁCH HÀNG","Lịch đã hoàn thành","Video có một đơn lịch sử riêng để minh họa chức năng đánh giá.")
            ui { activity.selectedBooking=past.id; activity.go("review",true) }
            shot("KHÁCH HÀNG","Đánh giá sau trận đấu","Chỉ khách của đơn đã kết thúc mới được gửi đánh giá, mỗi đơn một lần.")
            ui { input("Chia sẻ trải nghiệm của bạn","Sân đẹp, đèn sáng và chủ sân hỗ trợ đội rất nhiệt tình.") }
            scroll(true); ui { click("Gửi đánh giá") }
            shot("KHÁCH HÀNG","Đánh giá được lưu","Điểm đánh giá, nhận xét và trạng thái đã đánh giá được ghi cùng transaction.")
            route("account"); shot("KHÁCH HÀNG","Tài khoản khách hàng","Hồ sơ, lịch đặt, yêu thích, ưu đãi, thông báo và bảo mật.")
            route("help"); shot("HỖ TRỢ","Trung tâm trợ giúp","Tìm câu hỏi thường gặp về đặt sân, đổi/hủy lịch và thanh toán.")
            scroll(true); shot("HỖ TRỢ","Câu hỏi thường gặp và liên hệ","Các thao tác gọi/email dùng ứng dụng trên máy; video không thực hiện liên hệ bên ngoài.")
            ui { activity.terms() }; shot("HỖ TRỢ","Điều khoản và quyền riêng tư","Nêu rõ dữ liệu lưu trên thiết bị và những dịch vụ chưa kết nối."); pressBack()
            route("login")
            shot("KẾT THÚC","Demo hoàn tất · Sân Nhà","Đầy đủ luồng khách/chủ sân trên SQLite. Chưa có đồng bộ nhiều máy, OTP hoặc thanh toán trực tuyến.",7)
        } finally {
            val duration=(SystemClock.elapsedRealtime()-epoch)/1000.0
            File(folder,"duration.txt").writeText(duration.toString())
            File(folder,"events.json").writeText(scenes.toString(2))
            instrumentation.uiAutomation.executeShellCommand("pkill -2 screenrecord").close()
            SystemClock.sleep(1500); record.close()
            ui { activity.finish() }
            if(registered) DatabaseHelper(context).use { it.writableDatabase.delete("NguoiDung","taiKhoan=?",arrayOf(phone)) }
            context.deleteDatabase("$id.db"); context.deleteSharedPreferences(id)
        }
    }
}
