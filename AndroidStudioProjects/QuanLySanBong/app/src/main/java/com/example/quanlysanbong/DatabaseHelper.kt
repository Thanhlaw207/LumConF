package com.example.quanlysanbong

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class DatabaseHelper(context: Context, databaseName: String = DATABASE_NAME) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "QuanLySanBong.db"
        private const val DATABASE_VERSION = 10

        // Bảng NguoiDung
        const val TABLE_NGUOI_DUNG = "NguoiDung"
        const val COLUMN_ID = "id"
        const val COLUMN_TAI_KHOAN = "taiKhoan"
        const val COLUMN_MAT_KHAU = "matKhau"
        const val COLUMN_HO_TEN = "hoTen"
        const val COLUMN_SO_DIEN_THOAI = "soDienThoai"
        const val COLUMN_VAI_TRO = "vaiTro" // "CHU_SAN" hoặc "KHACH_HANG"

        // Bảng SanBong
        const val TABLE_SAN_BONG = "SanBong"
        const val COLUMN_SAN_ID = "id"
        const val COLUMN_TEN_SAN = "tenSan"
        const val COLUMN_LOAI_SAN = "loaiSan" // "Sân 5", "Sân 7", v.v.
        const val COLUMN_GIA_THUE = "giaThue"
        const val COLUMN_TRANG_THAI = "trangThai" // "Trống", "Đang đá", "Bảo trì"
        const val COLUMN_CHU_SAN_ID = "chuSanId" // ID của chủ sân quản lý
    }

    override fun onCreate(db: SQLiteDatabase?) {
        val createTableNguoiDung = ("CREATE TABLE IF NOT EXISTS " + TABLE_NGUOI_DUNG + "("
                + COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT,"
                + COLUMN_TAI_KHOAN + " TEXT UNIQUE,"
                + COLUMN_MAT_KHAU + " TEXT,"
                + COLUMN_HO_TEN + " TEXT,"
                + COLUMN_SO_DIEN_THOAI + " TEXT,"
                + COLUMN_VAI_TRO + " TEXT" + ")")
        db?.execSQL(createTableNguoiDung)

        val createTableSanBong = ("CREATE TABLE IF NOT EXISTS " + TABLE_SAN_BONG + "("
                + COLUMN_SAN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT,"
                + COLUMN_TEN_SAN + " TEXT,"
                + COLUMN_LOAI_SAN + " TEXT,"
                + COLUMN_GIA_THUE + " REAL,"
                + COLUMN_TRANG_THAI + " TEXT,"
                + COLUMN_CHU_SAN_ID + " INTEGER" + ")")
        db?.execSQL(createTableSanBong)
        db?.let { SanNhaDatabase.createSchema(it) }
        db?.let { seedAccounts(it) }
    }

    private fun seedAccounts(db: SQLiteDatabase) {
        val columns=db.rawQuery("PRAGMA table_info(NguoiDung)",null).use { cursor ->
            buildSet { while(cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
        }
        // Very old installations can have a partial account table; preserve it.
        if(!columns.containsAll(listOf(COLUMN_TAI_KHOAN,COLUMN_MAT_KHAU,COLUMN_HO_TEN,COLUMN_SO_DIEN_THOAI,COLUMN_VAI_TRO))) return
        listOf(
            NguoiDung(taiKhoan="0909000001",matKhau="ChuSan123",hoTen="Chủ sân Gia Định",soDienThoai="0909000001",vaiTro="CHU_SAN"),
            NguoiDung(taiKhoan="0909000002",matKhau="Khach123",hoTen="Khách đặt sân",soDienThoai="0909000002",vaiTro="KHACH_HANG")
        ).forEach { user ->
            db.insertWithOnConflict(TABLE_NGUOI_DUNG,null,ContentValues().apply {
                put(COLUMN_TAI_KHOAN,user.taiKhoan); put(COLUMN_MAT_KHAU,SanNhaPasswords.hash(user.matKhau))
                put(COLUMN_HO_TEN,user.hoTen); put(COLUMN_SO_DIEN_THOAI,user.soDienThoai); put(COLUMN_VAI_TRO,user.vaiTro)
            },SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    override fun onUpgrade(db: SQLiteDatabase?, oldVersion: Int, newVersion: Int) {
        // Preserve accounts and pitches when upgrading existing installations.
        onCreate(db)
        db?.let { migratePasswords(it) }
    }

    // ================= QUẢN LÝ NGƯỜI DÙNG =================

    fun dangKy(user: NguoiDung): Boolean {
        if(!user.taiKhoan.matches(Regex("0[0-9]{9}")) || user.soDienThoai!=user.taiKhoan ||
            !SanNhaPasswords.valid(user.matKhau) || user.hoTen.trim().length !in 1..100 ||
            user.vaiTro !in listOf("CHU_SAN","KHACH_HANG")) return false
        val values = ContentValues().apply {
            put(COLUMN_TAI_KHOAN, user.taiKhoan)
            put(COLUMN_MAT_KHAU, SanNhaPasswords.hash(user.matKhau))
            put(COLUMN_HO_TEN, user.hoTen)
            put(COLUMN_SO_DIEN_THOAI, user.soDienThoai)
            put(COLUMN_VAI_TRO, user.vaiTro)
        }
        val db=writableDatabase
        db.beginTransaction()
        try {
            val inserted=db.insertWithOnConflict(TABLE_NGUOI_DUNG,null,values,SQLiteDatabase.CONFLICT_IGNORE)!=-1L
            if(inserted && user.vaiTro=="KHACH_HANG") {
                db.execSQL("UPDATE SN_DatSan SET user=?,revision=revision+1 WHERE user=?",
                    arrayOf(user.taiKhoan,"walkin:${user.soDienThoai}"))
                db.execSQL("UPDATE SN_ThongBao SET user=? WHERE user=?",arrayOf(user.taiKhoan,"walkin:${user.soDienThoai}"))
            }
            db.setTransactionSuccessful()
            return inserted
        } finally { db.endTransaction() }
    }

    fun kiemTraTaiKhoanTonTai(taiKhoan: String): Boolean {
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT * FROM $TABLE_NGUOI_DUNG WHERE $COLUMN_TAI_KHOAN = ?", arrayOf(taiKhoan))
        val exists = cursor.count > 0
        cursor.close()
        db.close()
        return exists
    }

    private fun migratePasswords(db: SQLiteDatabase) {
        val columns=db.rawQuery("PRAGMA table_info(NguoiDung)",null).use { c ->
            buildSet { while(c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }
        if(COLUMN_MAT_KHAU !in columns) return
        db.rawQuery("SELECT taiKhoan,matKhau FROM NguoiDung WHERE matKhau IS NOT NULL",null).use { c ->
            while(c.moveToNext()) if(!SanNhaPasswords.isHash(c.getString(1))) {
                db.update(TABLE_NGUOI_DUNG,ContentValues().apply { put(COLUMN_MAT_KHAU,SanNhaPasswords.hash(c.getString(1))) },
                    "taiKhoan=?",arrayOf(c.getString(0)))
            }
        }
    }

    fun dangNhap(taiKhoan: String, matKhau: String): NguoiDung? {
        val db=readableDatabase
        return db.rawQuery("SELECT * FROM NguoiDung WHERE taiKhoan=?",arrayOf(taiKhoan.trim())).use { c ->
            if(!c.moveToFirst()) return@use null
            val stored=c.getString(c.getColumnIndexOrThrow(COLUMN_MAT_KHAU)) ?: return@use null
            if(!SanNhaPasswords.verify(matKhau,stored)) return@use null
            if(!SanNhaPasswords.isHash(stored)) db.update(TABLE_NGUOI_DUNG,ContentValues().apply {
                put(COLUMN_MAT_KHAU,SanNhaPasswords.hash(matKhau))
            },"taiKhoan=?",arrayOf(taiKhoan.trim()))
            NguoiDung(c.getInt(c.getColumnIndexOrThrow(COLUMN_ID)),c.getString(c.getColumnIndexOrThrow(COLUMN_TAI_KHOAN)),
                "",c.getString(c.getColumnIndexOrThrow(COLUMN_HO_TEN)).orEmpty(),c.getString(c.getColumnIndexOrThrow(COLUMN_SO_DIEN_THOAI)).orEmpty(),
                c.getString(c.getColumnIndexOrThrow(COLUMN_VAI_TRO)))
        }
    }

    fun doiMatKhau(account: String, current: String, next: String): Boolean {
        if(!SanNhaPasswords.valid(next)) return false
        val db=writableDatabase
        db.beginTransaction()
        try {
            if(dangNhap(account,current)==null) return false
            val updated=db.update(TABLE_NGUOI_DUNG,ContentValues().apply { put(COLUMN_MAT_KHAU,SanNhaPasswords.hash(next)) },
                "taiKhoan=?",arrayOf(account))==1
            db.setTransactionSuccessful()
            return updated
        } finally { db.endTransaction() }
    }

    // ================= QUẢN LÝ SÂN BÓNG (DÀNH CHO CHỦ SÂN) =================

    // 1. Thêm sân bóng mới
    fun themSanBong(tenSan: String, loaiSan: String, giaThue: Double, trangThai: String, chuSanId: Int): Boolean {
        val db = this.writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_TEN_SAN, tenSan)
            put(COLUMN_LOAI_SAN, loaiSan)
            put(COLUMN_GIA_THUE, giaThue)
            put(COLUMN_TRANG_THAI, trangThai)
            put(COLUMN_CHU_SAN_ID, chuSanId)
        }
        val result = db.insert(TABLE_SAN_BONG, null, values)
        db.close()
        return result != -1L
    }

    // 2. Lấy danh sách sân bóng thuộc quyền quản lý của một Chủ sân cụ thể
    fun layDanhSachSanTheoChuSan(chuSanId: Int): List<SanBong> {
        val danhSachSan = mutableListOf<SanBong>()
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT * FROM $TABLE_SAN_BONG WHERE $COLUMN_CHU_SAN_ID = ?", arrayOf(chuSanId.toString()))

        if (cursor.moveToFirst()) {
            do {
                val id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_SAN_ID))
                val tenSan = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TEN_SAN))
                val loaiSan = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_LOAI_SAN))
                val giaThue = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_GIA_THUE))
                val trangThai = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TRANG_THAI))
                val idChuSan = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CHU_SAN_ID))

                val sanBong = SanBong(id, tenSan, loaiSan, giaThue, trangThai, idChuSan)
                danhSachSan.add(sanBong)
            } while (cursor.moveToNext())
        }
        cursor.close()
        db.close()
        return danhSachSan
    }

    // 3. Xóa sân bóng theo ID
    fun xoaSanBong(sanId: Int): Boolean {
        val db = this.writableDatabase
        val result = db.delete(TABLE_SAN_BONG, "$COLUMN_SAN_ID = ?", arrayOf(sanId.toString()))
        db.close()
        return result > 0
    }

    // 4. Lấy toàn bộ danh sách tất cả các sân bóng cho Khách hàng xem
    fun layTatCaSanBong(): List<SanBong> {
        val danhSachSan = mutableListOf<SanBong>()
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT * FROM $TABLE_SAN_BONG", null)

        if (cursor.moveToFirst()) {
            do {
                val id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_SAN_ID))
                val tenSan = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TEN_SAN))
                val loaiSan = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_LOAI_SAN))
                val giaThue = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_GIA_THUE))
                val trangThai = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TRANG_THAI))
                val idChuSan = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CHU_SAN_ID))

                val sanBong = SanBong(id, tenSan, loaiSan, giaThue, trangThai, idChuSan)
                danhSachSan.add(sanBong)
            } while (cursor.moveToNext())
        }
        cursor.close()
        db.close()
        return danhSachSan
    }

    // Lọc danh sách sân bóng theo loại sân (VD: "Sân 5 người", "Sân 7 người", ...)
    fun layDanhSachSanTheoLoai(loaiSan: String): List<SanBong> {
        val danhSachSan = mutableListOf<SanBong>()
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT * FROM $TABLE_SAN_BONG WHERE $COLUMN_LOAI_SAN = ?", arrayOf(loaiSan))

        if (cursor.moveToFirst()) {
            do {
                val id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_SAN_ID))
                val tenSan = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TEN_SAN))
                val loai = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_LOAI_SAN))
                val giaThue = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_GIA_THUE))
                val trangThai = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_TRANG_THAI))
                val idChuSan = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CHU_SAN_ID))

                val sanBong = SanBong(id, tenSan, loai, giaThue, trangThai, idChuSan)
                danhSachSan.add(sanBong)
            } while (cursor.moveToNext())
        }
        cursor.close()
        db.close()
        return danhSachSan
    }
}
