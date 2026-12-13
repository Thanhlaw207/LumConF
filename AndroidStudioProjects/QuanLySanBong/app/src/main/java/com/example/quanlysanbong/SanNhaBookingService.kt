package com.example.quanlysanbong

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class SnBusinessException(message: String): RuntimeException(message)

/** All user-facing booking writes pass through this transactional boundary. */
class SanNhaBookingService(private val database: SanNhaDatabase, private val account: () -> String) {
    private fun check(value: Boolean, message: String) { if(!value) throw SnBusinessException(message) }
    private val demo get() = account().startsWith("demo-")
    private val scope get() = if(demo) "demo" else "local"
    private fun role(db: SQLiteDatabase): String {
        if(account()=="demo-owner") return "CHU_SAN"
        if(account()=="demo-customer") return "KHACH_HANG"
        return db.rawQuery("SELECT vaiTro FROM NguoiDung WHERE taiKhoan=?",arrayOf(account())).use {
            if(it.moveToFirst()) it.getString(0) else ""
        }
    }
    private fun owner(db: SQLiteDatabase, pitchId: Int) = check(role(db)=="CHU_SAN" && pitchId==1,
        "Bạn không có quyền quản lý cụm sân này.")
    private fun customer(db: SQLiteDatabase) = check(role(db)=="KHACH_HANG","Vui lòng đăng nhập tài khoản khách hàng.")
    private fun current(db: SQLiteDatabase, expected: SnBooking): SnBooking {
        val actual=database.bookings(db).find { it.id==expected.id }
        check(actual!=null,"Không tìm thấy đơn đặt sân.")
        check(actual==expected,"Đơn đã thay đổi. Vui lòng mở lại chi tiết để cập nhật.")
        check(actual!!.user.startsWith("demo-")==demo,"Không thể sửa dữ liệu của chế độ khác.")
        return actual
    }
    private fun active(b: SnBooking) = check(b.status!="CANCELLED" && !b.isPast,"Đơn đã hủy hoặc đã kết thúc.")
    private fun config(db: SQLiteDatabase, key: String, default: String) = database.config(db,"$scope:venue:$key",default)
    private fun validate(db: SQLiteDatabase, b: SnBooking) {
        check(b.name.trim().length in 1..100,"Tên khách phải có từ 1 đến 100 ký tự.")
        check(b.phone.matches(Regex("0[0-9]{9}")),"Số điện thoại không hợp lệ.")
        check(b.note.length<=2000,"Ghi chú tối đa 2.000 ký tự.")
        check(b.total in 1000..100000000 && b.deposit in 0..b.total,"Giá hoặc tiền đã nhận không hợp lệ.")
        val exists=db.rawQuery("SELECT 1 FROM SN_CumSan WHERE id=?",arrayOf(b.pitchId.toString())).use { it.moveToFirst() }
        check(exists,"Cụm sân không tồn tại.")
    }
    private fun available(db: SQLiteDatabase, b: SnBooking, except: String = "") {
        val day=try { LocalDate.parse(b.date) } catch(_: Exception) { throw SnBusinessException("Ngày đặt không hợp lệ.") }
        check(b.duration in 60..1020 && b.duration%30==0 && b.start in 360..1320 && b.start+b.duration<=1380,
            "Giờ đặt phải trong 06:00–23:00, tối thiểu 60 phút và theo bước 30 phút.")
        check(day.atStartOfDay().plusMinutes(b.start.toLong())>LocalDateTime.now(),"Không thể đặt giờ đã qua.")
        val courts=if(b.pitchId==1) config(db,"courts","Sân 1,Sân 2,Sân 3").split(',').map { it.trim() }
            else listOf("Sân 1","Sân 2","Sân 3")
        check(b.court in courts,"Sân con không tồn tại.")
        check(b.pitchId!=1 || config(db,"active:${b.court}","true").toBoolean(),"Sân đang tạm ngừng nhận lịch.")
        check(database.bookings(db).none {
            it.id!=except && it.user.startsWith("demo-")==demo && it.status!="CANCELLED" &&
                it.pitchId==b.pitchId && it.court==b.court && it.date==b.date && SanNhaRules.overlaps(b.start,b.end,it.start,it.end)
        },"Khung giờ đã có lịch đặt. Vui lòng chọn giờ khác.")
        check(!database.blocked(db,scope,b.pitchId,b.court,b.date,b.start,b.duration),"Khung giờ đã bị chủ sân khóa.")
    }
    private fun audit(db: SQLiteDatabase, action: String, b: SnBooking, detail: String = "") {
        db.insertOrThrow("SN_NhatKy",null,ContentValues().apply {
            put("actor",account()); put("action",action); put("bookingId",b.id)
            put("detail",detail.ifBlank { "${b.date} ${b.timeLabel}; total=${b.total}; deposit=${b.deposit}; status=${b.status}" })
            put("createdAt",LocalDateTime.now().toString())
        })
    }
    private fun notify(db: SQLiteDatabase, b: SnBooking, toOwner: Boolean, title: String, message: String) {
        database.putNotification(db,SnNotification(UUID.randomUUID().toString(),b.id,b.user,b.pitchId,toOwner,title,message))
    }
    private fun receipt(db: SQLiteDatabase, b: SnBooking, amount: Int, kind: String) {
        if(amount<=0) return
        db.insertOrThrow("SN_GiaoDich",null,ContentValues().apply {
            put("id",UUID.randomUUID().toString()); put("bookingId",b.id); put("actor",account())
            put("amount",amount); put("kind",kind); put("createdAt",LocalDateTime.now().toString())
        })
    }

    fun createCustomer(draft: SnBooking, discount: String = ""): SnBooking = database.transaction { db ->
        customer(db)
        check(demo || draft.pitchId==1,"Hiện chỉ cụm Gia Định tiếp nhận yêu cầu. Các địa điểm khác đang ở chế độ giới thiệu.")
        check(draft.user==account(),"Không thể đặt sân thay tài khoản khác.")
        available(db,draft)
        val rate=db.rawQuery("SELECT rate FROM SN_CumSan WHERE id=?",arrayOf(draft.pitchId.toString())).use {
            check(it.moveToFirst(),"Cụm sân không tồn tại."); it.getInt(0)
        }
        val extra=if(LocalDate.parse(draft.date).dayOfWeek.value>=6) 50000 else 0
        val defaults=if(draft.pitchId==1) listOf(250000,300000,rate) else listOf(rate,rate,rate)
        val prices=defaults.mapIndexed { i,value ->
            (if(draft.pitchId==1) config(db,"price:${draft.court}:$i",value.toString()).toIntOrNull() ?: value else value)+extra
        }
        val subtotal=SanNhaRules.quote(draft.start,draft.duration,prices[0],prices[1],prices[2])
        val reduction=when(discount) { "" -> 0; "SAN50" -> if(subtotal>=500000) 50000 else -1
            "RASAN20" -> if(subtotal>=300000) 20000 else -1; else -> -1 }
        check(reduction>=0,"Mã ưu đãi không hợp lệ với đơn này.")
        val b=draft.copy(id="SN"+UUID.randomUUID().toString().uppercase(),total=subtotal-reduction,deposit=0,
            status=if(demo) "DEMO" else "PENDING",changeDate="",changeStart=0,changeReason="",reviewed=false,revision=0)
        validate(db,b); database.putBooking(db,b); audit(db,"CREATE_CUSTOMER",b)
        notify(db,b,true,"Có yêu cầu đặt sân mới","${b.name} · ${b.court} · ${b.date} · ${b.timeLabel}. Chưa thu tiền.")
        b
    }
    fun createManual(draft: SnBooking): SnBooking = database.transaction { db ->
        owner(db,draft.pitchId); validate(db,draft); available(db,draft)
        val user=if(demo) "demo-customer" else db.rawQuery("SELECT taiKhoan FROM NguoiDung WHERE soDienThoai=? AND vaiTro='KHACH_HANG'",
            arrayOf(draft.phone)).use { if(it.moveToFirst()) it.getString(0) else "walkin:${draft.phone}" }
        val b=draft.copy(id="SN"+UUID.randomUUID().toString().uppercase(),user=user,status=if(demo) "DEMO" else "CONFIRMED",
            changeDate="",changeStart=0,changeReason="",reviewed=false,revision=0)
        database.putBooking(db,b); receipt(db,b,b.deposit,"RECEIPT"); audit(db,"CREATE_MANUAL",b)
        notify(db,b,false,"Lịch đặt tại quầy đã được xác nhận","${b.court} · ${b.date} · ${b.timeLabel}. Đã nhận ${SanNhaStore.money(b.deposit)}.")
        b
    }
    fun confirm(expected: SnBooking): SnBooking = database.transaction { db ->
        val b=current(db,expected); owner(db,b.pitchId); active(b)
        check(b.status=="PENDING","Đơn không còn chờ xác nhận.")
        val updated=b.copy(revision=b.revision+1,status="CONFIRMED")
        database.putBooking(db,updated); audit(db,"CONFIRM",updated)
        notify(db,updated,false,"Lịch đặt đã được chủ sân xác nhận","${b.court} · ${b.date} · ${b.timeLabel}. Chưa thu tiền tự động.")
        updated
    }
    fun requestChange(expected: SnBooking, day: LocalDate, start: Int, reason: String): SnBooking = database.transaction { db ->
        customer(db); val b=current(db,expected); check(b.user==account(),"Bạn không được sửa đơn của khách khác."); active(b)
        check(reason.trim().length in 1..500,"Lý do đổi lịch cần từ 1 đến 500 ký tự.")
        check(day.toString()!=b.date || start!=b.start,"Hãy chọn lịch mới khác lịch hiện tại.")
        available(db,b.copy(date=day.toString(),start=start),b.id)
        val updated=b.copy(revision=b.revision+1,changeDate=day.toString(),changeStart=start,changeReason=reason.trim())
        database.putBooking(db,updated); audit(db,"REQUEST_CHANGE",updated,"${day} ${SnBooking.clock(start)}; ${reason.trim()}")
        notify(db,b,true,"Yêu cầu đổi lịch mới","${b.name} đề nghị đổi đơn ${b.id} sang ${b.court} · $day · ${SnBooking.clock(start)}. Lý do: ${reason.trim()}")
        updated
    }
    fun decideChange(expected: SnBooking, approve: Boolean): SnBooking = database.transaction { db ->
        val b=current(db,expected); owner(db,b.pitchId); active(b)
        check(b.changeDate.isNotBlank(),"Không có yêu cầu đổi lịch đang chờ.")
        val updated=if(approve) b.copy(revision=b.revision+1,date=b.changeDate,start=b.changeStart,changeDate="",changeStart=0,changeReason="")
            else b.copy(revision=b.revision+1,changeDate="",changeStart=0,changeReason="")
        if(approve) available(db,updated,b.id)
        database.putBooking(db,updated); audit(db,if(approve) "APPROVE_CHANGE" else "REJECT_CHANGE",updated,
            "${b.date} ${b.timeLabel} -> ${b.changeDate} ${SnBooking.clock(b.changeStart)}; ${b.changeReason}")
        notify(db,updated,false,if(approve) "Yêu cầu đổi lịch đã được duyệt" else "Yêu cầu đổi lịch bị từ chối",
            "Đơn ${b.id} · ${b.court}: ${updated.date} · ${updated.timeLabel}.")
        updated
    }
    fun reschedule(expected: SnBooking, day: LocalDate, start: Int) = database.transaction { db ->
        val b=current(db,expected); owner(db,b.pitchId); active(b)
        check(b.changeDate.isBlank(),"Hãy duyệt hoặc từ chối yêu cầu đang chờ trước khi sửa lịch.")
        val updated=b.copy(revision=b.revision+1,date=day.toString(),start=start)
        available(db,updated,b.id); database.putBooking(db,updated); audit(db,"RESCHEDULE",updated)
        notify(db,b,false,"Chủ sân cập nhật lịch đặt","${b.court} · ${b.date} ${b.timeLabel} → $day ${updated.timeLabel}.")
    }
    fun collect(expected: SnBooking) = database.transaction { db ->
        val b=current(db,expected); owner(db,b.pitchId)
        check(b.status in listOf("CONFIRMED","DEMO"),"Chỉ ghi nhận tiền cho đơn đã xác nhận.")
        check(b.deposit<b.total,"Đơn đã được ghi nhận đủ tiền.")
        val updated=b.copy(revision=b.revision+1,deposit=b.total)
        database.putBooking(db,updated); receipt(db,b,b.total-b.deposit,"RECEIPT"); audit(db,"COLLECT",updated)
        notify(db,b,false,"Chủ sân đã ghi nhận thanh toán","Đơn ${b.id}: đã nhận đủ ${SanNhaStore.money(b.total)}.")
    }
    fun cancel(expected: SnBooking, reason: String) = database.transaction { db ->
        val b=current(db,expected)
        val byOwner=role(db)=="CHU_SAN"
        if(byOwner) owner(db,b.pitchId) else { customer(db); check(b.user==account(),"Bạn không được hủy đơn của khách khác.") }
        active(b); check(reason.trim().length in 1..500,"Vui lòng nhập lý do hủy, tối đa 500 ký tự.")
        val refundable=byOwner || LocalDate.parse(b.date).atStartOfDay().plusMinutes(b.start.toLong()).minusHours(24)>=LocalDateTime.now()
        if(refundable && b.deposit>0) db.insertOrThrow("SN_HoanTien",null,ContentValues().apply {
            put("bookingId",b.id); put("amount",b.deposit); put("status","PENDING")
        })
        val updated=b.copy(revision=b.revision+1,status="CANCELLED",changeDate="",changeStart=0,changeReason="")
        database.putBooking(db,updated); audit(db,"CANCEL",updated,reason.trim())
        notify(db,b,!byOwner,"Lịch đặt đã hủy","Đơn ${b.id} · ${b.court} · ${b.date}. Lý do: ${reason.trim()}"+
            if(refundable && b.deposit>0) ". Cần hoàn ${SanNhaStore.money(b.deposit)}." else ". Không phát sinh khoản hoàn.")
    }
    fun refundStatus(bookingId: String): Pair<Int,String>? = database.read { db ->
        val b=database.bookings(db).find { it.id==bookingId } ?: return@read null
        check(b.user.startsWith("demo-")==demo,"Không thể đọc dữ liệu của chế độ khác.")
        if(b.user!=account()) owner(db,b.pitchId)
        db.rawQuery("SELECT amount,status FROM SN_HoanTien WHERE bookingId=?",arrayOf(bookingId)).use {
            if(it.moveToFirst()) it.getInt(0) to it.getString(1) else null
        }
    }
    fun refund(expected: SnBooking) = database.transaction { db ->
        val b=current(db,expected); owner(db,b.pitchId)
        val amount=db.rawQuery("SELECT amount FROM SN_HoanTien WHERE bookingId=? AND status='PENDING'",arrayOf(b.id)).use {
            check(it.moveToFirst(),"Không có khoản hoàn chờ xử lý."); it.getInt(0)
        }
        db.execSQL("UPDATE SN_HoanTien SET status='PAID' WHERE bookingId=?",arrayOf(b.id))
        receipt(db,b,amount,"REFUND"); audit(db,"REFUND",b,"amount=$amount")
        notify(db,b,false,"Chủ sân đã ghi nhận hoàn tiền","Đơn ${b.id}: đã hoàn ${SanNhaStore.money(amount)}. Đây là khoản chủ sân xác nhận đã trả thực tế.")
    }
    fun lock(pitchId: Int, court: String, day: LocalDate, start: Int, end: Int) = database.transaction { db ->
        owner(db,pitchId)
        val draft=SnBooking(user=account(),pitchId=pitchId,court=court,date=day.toString(),start=start,duration=end-start,
            total=1000,name="Khóa lịch",phone="0900000000")
        available(db,draft); database.putBlock(db,scope,pitchId,court,day.toString(),start,end)
        audit(db,"LOCK",draft)
    }
    fun unlock(pitchId: Int, court: String, day: LocalDate, start: Int, end: Int) = database.transaction { db ->
        owner(db,pitchId)
        db.delete("SN_KhoaGio","scope=? AND pitchId=? AND court=? AND date=? AND start<? AND end>?",
            arrayOf(scope,pitchId.toString(),court,day.toString(),end.toString(),start.toString()))
    }
    fun review(expected: SnBooking, rating: Int, comment: String) = database.transaction { db ->
        customer(db); val b=current(db,expected)
        check(b.user==account() && b.isPast && b.status!="CANCELLED" && !b.reviewed,"Đơn chưa thể đánh giá hoặc đã được đánh giá.")
        check(rating in 1..5 && comment.trim().length in 10..500,"Chọn 1–5 sao và nhận xét từ 10 đến 500 ký tự.")
        database.putConfig(db,"${account()}:review:${b.id}","$rating|${comment.trim()}")
        database.putBooking(db,b.copy(reviewed=true,revision=b.revision+1)); audit(db,"REVIEW",b,"$rating|${comment.trim()}")
    }
    fun configureVenue(key: String, value: String) = database.transaction { db ->
        owner(db,1)
        when {
            key=="courts" -> {
                val courts=value.split(',').map { it.trim() }
                check(courts.size in 1..20 && courts.distinct().size==courts.size && courts.all { it.length in 1..50 && ':' !in it },
                    "Tên sân phải khác nhau, dài 1–50 ký tự và không chứa dấu hai chấm.")
                val old=config(db,"courts","Sân 1,Sân 2,Sân 3").split(',').map { it.trim() }
                check(old.all { it in courts },"Dùng chức năng chỉnh sửa để đổi tên sân; không được xóa sân đang có dữ liệu.")
            }
            key.startsWith("price:") || key.startsWith("rate:") -> check(value.toIntOrNull() in 1000..10000000,"Giá thuê không hợp lệ.")
            key.startsWith("active:") -> check(value in listOf("true","false"),"Trạng thái sân không hợp lệ.")
            else -> throw SnBusinessException("Cấu hình sân không được hỗ trợ.")
        }
        database.putConfig(db,"$scope:venue:$key",value)
    }
    fun cashSummary(from: LocalDate, through: LocalDate): Pair<Long,Long> = database.read { db ->
        owner(db,1)
        db.rawQuery("""SELECT COALESCE(SUM(CASE WHEN g.kind='RECEIPT' THEN g.amount ELSE 0 END),0),
            COALESCE(SUM(CASE WHEN g.kind='REFUND' THEN g.amount ELSE 0 END),0)
            FROM SN_GiaoDich g JOIN SN_DatSan b ON b.id=g.bookingId
            WHERE b.pitchId=1 AND (b.user LIKE 'demo-%')=CAST(? AS INTEGER) AND g.createdAt>=? AND g.createdAt<?""",
            arrayOf(if(demo) "1" else "0",from.toString(),through.plusDays(1).toString())).use {
            it.moveToFirst(); it.getLong(0) to it.getLong(1)
        }
    }
    fun editCourt(old: String, name: String, type: String, surface: String, enabled: Boolean, amenities: Set<String>) = database.transaction { db ->
        owner(db,1)
        val courts=config(db,"courts","Sân 1,Sân 2,Sân 3").split(',').map { it.trim() }
        check(old in courts,"Sân không còn tồn tại.")
        check(name.length in 1..50 && ',' !in name && ':' !in name && (name==old || name !in courts),"Tên sân không hợp lệ hoặc đã tồn tại.")
        check(type.trim().length in 1..100 && surface.trim().length in 1..100,"Vui lòng nhập loại sân và mặt sân, tối đa 100 ký tự.")
        val prefix="$scope:venue:"
        if(name!=old) {
            val entries=db.rawQuery("SELECT key,value FROM SN_CauHinh",null).use { c -> buildList {
                while(c.moveToNext()) add(c.getString(0) to c.getString(1))
            } }
            val names=listOf("type:","surface:","active:","rate:","amenities:").map { "$prefix$it$old" }
            entries.filter { it.first in names || it.first.startsWith("${prefix}price:$old:") }.forEach { (key,value) ->
                val newKey=if(key.startsWith("${prefix}price:")) "${prefix}price:$name:"+key.substringAfter("${prefix}price:$old:")
                    else key.removeSuffix(old)+name
                database.putConfig(db,newKey,value); db.delete("SN_CauHinh","key=?",arrayOf(key))
            }
            db.execSQL("UPDATE SN_DatSan SET court=?,revision=revision+1 WHERE pitchId=1 AND court=? AND (user LIKE 'demo-%')=?",arrayOf(name,old,if(demo) 1 else 0))
            db.execSQL("UPDATE SN_KhoaGio SET court=? WHERE pitchId=1 AND court=? AND scope=?",arrayOf(name,old,scope))
            database.putConfig(db,"${prefix}courts",courts.map { if(it==old) name else it }.joinToString(","))
        }
        database.putConfig(db,"${prefix}type:$name",type.trim())
        database.putConfig(db,"${prefix}surface:$name",surface.trim())
        database.putConfig(db,"${prefix}active:$name",enabled.toString())
        database.putConfig(db,"${prefix}amenities:$name",amenities.sorted().joinToString("|"))
    }
}
