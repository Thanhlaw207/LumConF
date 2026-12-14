package com.example.quanlysanbong

import android.content.Context
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class SnPitch(val id: Int, val name: String, val address: String, val rate: Int,
                   val rating: String, val distance: Double, val image: Int, val players: Int = 7)

data class SnNotification(
    val id: String, val bookingId: String, val user: String, val pitchId: Int,
    val forOwner: Boolean, val title: String, val message: String
)

data class SnBooking(
    val id: String = "SN" + UUID.randomUUID().toString().take(8).uppercase(),
    val user: String, val pitchId: Int, val court: String, val date: String,
    val start: Int, val duration: Int, val total: Int, val name: String, val phone: String,
    val note: String = "", val deposit: Int = 0, val status: String = "CONFIRMED",
    val changeDate: String = "", val changeStart: Int = 0, val reviewed: Boolean = false,
    val changeReason: String = "", val revision: Int = 0
) {
    val end get() = start + duration
    val timeLabel get() = "${clock(start)} – ${clock(end)}"
    val isPast get() = LocalDate.parse(date).atTime(LocalTime.MIDNIGHT).plusMinutes(end.toLong()) < java.time.LocalDateTime.now()
    companion object {
        fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
    }
}

class SanNhaStore(context: Context, databaseName: String = DatabaseHelper.DATABASE_NAME) {
    private val prefs = context.getSharedPreferences("san_nha_ui", Context.MODE_PRIVATE)
    private val database = SanNhaDatabase(context,databaseName)
    init { database.migrate(prefs) }
    val service = SanNhaBookingService(database) { account }
    fun role() = database.read { db -> db.rawQuery("SELECT vaiTro FROM NguoiDung WHERE taiKhoan=?",arrayOf(account)).use {
        if(it.moveToFirst()) it.getString(0) else if(account=="demo-owner") "CHU_SAN" else if(account=="demo-customer") "KHACH_HANG" else ""
    } }
    fun visibleBooking(id: String, asOwner: Boolean): SnBooking? = bookings().find {
        it.id==id && if(asOwner) role()=="CHU_SAN" && it.pitchId==1 && it.user.startsWith("demo-")==account.startsWith("demo-") else it.user==account
    }
    val pitches get() = database.pitches()
    var account: String
        get() = prefs.getString("account", "")!!
        set(value) { prefs.edit().putString("account", value).apply() }
    var owner: Boolean
        get() = prefs.getBoolean("owner", false)
        set(value) { prefs.edit().putBoolean("owner", value).apply() }
    var remember: Boolean
        get() = prefs.getBoolean("remember", true)
        set(value) { prefs.edit().putBoolean("remember", value).apply() }
    fun profile(key: String, default: String = "") = database.config("$account:$key",default)
    fun setProfile(key: String, value: String) = database.putConfig("$account:$key",value)
    fun favorite(id: Int) = database.favorite(account,id)
    fun toggleFavorite(id: Int) = database.toggleFavorite(account,id)
    fun bookings(): List<SnBooking> = database.bookings()
    // Low-level fixtures and legacy import; UI writes must use service commands.
    internal fun save(booking: SnBooking) = database.transaction { db ->
        val previous=database.bookings(db).find { it.id==booking.id }
        database.putBooking(db,booking.copy(revision=previous?.revision?.plus(1) ?: 0))
        fun notify(forOwner: Boolean, title: String, message: String) {
            database.putNotification(db,SnNotification(UUID.randomUUID().toString(),booking.id,
                booking.user,booking.pitchId,forOwner,title,message))
        }
        if(previous!=null && booking.status!="CANCELLED") {
            val proposed="${booking.court} · ${booking.changeDate} · ${SnBooking.clock(booking.changeStart)} – ${SnBooking.clock(booking.changeStart+booking.duration)}"
            if(booking.changeDate.isNotBlank() &&
                (booking.changeDate!=previous.changeDate || booking.changeStart!=previous.changeStart)) {
                notify(true,"Yêu cầu đổi lịch mới","${booking.name} đề nghị đổi đơn ${booking.id} sang $proposed. Lịch cũ vẫn được giữ.")
            } else if(previous.changeDate.isNotBlank() && booking.changeDate.isBlank()) {
                val approved=booking.date==previous.changeDate && booking.start==previous.changeStart
                if(approved) notify(false,"Yêu cầu đổi lịch đã được duyệt",
                    "Đơn ${booking.id} · ${booking.court}: ${previous.date} · ${previous.timeLabel} → ${booking.date} · ${booking.timeLabel}.")
                else notify(false,"Yêu cầu đổi lịch bị từ chối",
                    "Đơn ${booking.id} giữ lịch cũ: ${booking.court} · ${booking.date} · ${booking.timeLabel}.")
            }
        }
    }
    fun notifications(forOwner: Boolean): List<SnNotification> {
        if(account.isBlank() || (forOwner && role()!="CHU_SAN")) return emptyList()
        return database.notifications().filter {
            it.forOwner==forOwner && it.user.startsWith("demo-")==account.startsWith("demo-") &&
                (if(forOwner) it.pitchId==1 else it.user==account)
        }
    }
    fun notificationRead(id: String) = setting("notificationRead:$id")
    fun markNotificationRead(id: String) = setSetting("notificationRead:$id",true)
    fun unreadNotifications(forOwner: Boolean) = notifications(forOwner).count { !notificationRead(it.id) }
    fun available(pitch: Int, court: String, day: LocalDate, start: Int, duration: Int, except: String = ""): Boolean {
        if (start < 360 || start + duration > 1380 || duration < 60) return false
        if (day.atStartOfDay().plusMinutes(start.toLong()) <= java.time.LocalDateTime.now()) return false
        if(court !in courts(pitch) || (pitch==1 && !venueSetting("active:$court",true))) return false
        return bookings().none { it.user.startsWith("demo-") == account.startsWith("demo-") && it.id != except && it.pitchId == pitch && it.court == court &&
            it.date == day.toString() && it.status != "CANCELLED" && SanNhaRules.overlaps(start,start+duration,it.start,it.end) }
            && !blocked(pitch,court,day,start,duration)
    }
    fun blocked(pitch: Int, court: String, date: LocalDate, start: Int, duration: Int) =
        database.blocked(namespace,pitch,court,date.toString(),start,duration)
    fun block(pitch: Int, court: String, day: LocalDate, start: Int, end: Int) =
        database.block(namespace,pitch,court,day.toString(),start,end)
    private val namespace get() = if(account.startsWith("demo-")) "demo" else "local"
    fun courts(pitchId: Int = 1): List<String> =
        (if(pitchId==1) venue("courts","Sân 1,Sân 2,Sân 3") else "Sân 1,Sân 2,Sân 3")
            .split(',').map { it.trim() }.filter { it.isNotBlank() }

    /** Shared sample occupancy for signed-in customers and owners on this device. */
    internal fun seedMockSchedule(today: LocalDate = LocalDate.now()) {
        if(account.isBlank() || account.startsWith("demo-")) return
        if(database.config("mockScheduleDate")==today.toString()) return
        val existingIds=bookings().map { it.id }.toSet()
        for(offset in 0L..7L) {
            val date=today.plusDays(offset)
            courts().take(3).forEachIndexed { index,court ->
                val time=listOf(1020,1080,1200)[index]
                val id="MOCK-GD-${date}-$index"
                if(id !in existingIds && available(1,court,date,time,60)) {
                    save(SnBooking(id=id,user="mock-customer",pitchId=1,court=court,
                        date=date.toString(),start=time,duration=60,total=quote(1,court,date,time,60),
                        name="Đội mẫu ${index+1}",phone="0900000000",
                        note="Dữ liệu mẫu để thử lịch trống và đặt sân trên thiết bị.",status="DEMO"))
                }
            }
        }
        database.putConfig("mockScheduleDate",today.toString())
    }
    fun venue(key: String, default: String = "") = database.config("$namespace:venue:$key",default)
    internal fun setVenue(key: String, value: String) { database.putConfig("$namespace:venue:$key",value) }
    fun venueSetting(key: String, default: Boolean) = database.config("$namespace:venue:$key",default.toString()).toBoolean()
    internal fun setVenueSetting(key: String, value: Boolean) { database.putConfig("$namespace:venue:$key",value.toString()) }
    fun quote(pitchId: Int, court: String, day: LocalDate, start: Int, duration: Int): Int {
        val p=pitches.first { it.id==pitchId }
        val extra=if(day.dayOfWeek.value>=6) 50000 else 0
        val defaults=if(pitchId==1) listOf(250000,300000,p.rate) else listOf(p.rate,p.rate,p.rate)
        val rates=defaults.mapIndexed { index,v -> (if(pitchId==1) venue("price:$court:$index",v.toString()).toIntOrNull() ?: v else v)+extra }
        return SanNhaRules.quote(start,duration,rates[0],rates[1],rates[2])
    }
    fun seedDemo() {
        if(database.config("demoSeeded","false").toBoolean()) return
        val today=LocalDate.now()
        val samples=listOf(
            SnBooking(id="DEMO-GD-01",user="demo-customer",pitchId=1,court="Sân 1",date=today.plusDays(2).toString(),start=1080,duration=90,total=475000,name="Nguyễn Minh",phone="0901234567",note="Đội mình cần thuê 2 áo bib.",status="DEMO"),
            SnBooking(id="DEMO-D3-02",user="demo-customer",pitchId=2,court="Sân 1",date=today.plusDays(4).toString(),start=1080,duration=90,total=570000,name="Nguyễn Minh",phone="0901234567",status="DEMO",changeDate=today.plusDays(5).toString(),changeStart=1080),
            SnBooking(id="DEMO-GD-03",user="demo-customer",pitchId=1,court="Sân 1",date=today.minusDays(7).toString(),start=1080,duration=60,total=350000,name="Nguyễn Minh",phone="0901234567",status="DEMO"),
            SnBooking(id="DEMO-GD-04",user="demo-customer",pitchId=1,court="Sân 1",date=today.minusDays(3).toString(),start=1080,duration=60,total=350000,name="Nguyễn Minh",phone="0901234567",status="CANCELLED"),
            SnBooking(id="DEMO-OWNER-01",user="demo-customer",pitchId=1,court="Sân 2",date=today.toString(),start=1020,duration=60,total=350000,name="Trần Huy",phone="0903456789",note="Đội Huy FC. Chuẩn bị 2 áo phân đội và 1 bóng.",status="DEMO"),
            SnBooking(id="DEMO-OWNER-02",user="demo-customer",pitchId=1,court="Sân 1",date=today.toString(),start=1200,duration=90,total=525000,name="Đội Thanh Bình",phone="0903456789",status="DEMO")
        )
        samples.forEach { save(it) }
        listOf(1,2,3).forEach { if(!database.favorite("demo-customer",it)) database.toggleFavorite("demo-customer",it) }
        database.putConfig("demoSeeded","true")
    }
    fun setting(key: String, default: Boolean = false) = database.config("$account:$key",default.toString()).toBoolean()
    fun setSetting(key: String, value: Boolean) { database.putConfig("$account:$key",value.toString()) }
    fun logout() { prefs.edit().remove("account").putBoolean("owner",false).apply() }
    companion object {
        val vi = Locale.forLanguageTag("vi-VN")
        fun money(value: Int) = java.text.NumberFormat.getIntegerInstance(vi).format(value) + "đ"
        fun date(day: LocalDate) = day.format(DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", vi)).replaceFirstChar { it.uppercase() }
    }
}
