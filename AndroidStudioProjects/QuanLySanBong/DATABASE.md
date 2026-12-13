# Cơ sở dữ liệu Quản lý sân bóng

Ứng dụng dùng SQLite cục bộ, tên `QuanLySanBong.db`, phiên bản **10**. Không cần cài MySQL hoặc chạy máy chủ. Khi mở ứng dụng, `DatabaseHelper` tự tạo hoặc nâng cấp database.

## Tài khoản có sẵn

| Vai trò | Số điện thoại đăng nhập | Mật khẩu |
| --- | --- | --- |
| Chủ sân | `0909000001` | `ChuSan123` |
| Người đặt sân | `0909000002` | `Khach123` |

Hai tài khoản được thêm khi cài mới hoặc nâng cấp database lên phiên bản 8. Khi đăng nhập cần chọn đúng vai trò. Nếu số điện thoại đã tồn tại, ứng dụng giữ nguyên tài khoản và mật khẩu cũ.

## Các bảng

| Bảng | Nội dung |
| --- | --- |
| `NguoiDung` | Tài khoản đăng ký, họ tên, số điện thoại, vai trò; dùng cho đăng nhập/đăng ký. |
| `SanBong` | Dữ liệu sân của các Activity cũ, được giữ để tương thích. |
| `SN_CumSan` | Danh mục cụm sân mà giao diện mới đọc: tên, địa chỉ, giá cơ bản, loại sân, ảnh. Khởi tạo 3 địa điểm từ danh mục sẵn có; thông tin đánh giá/khoảng cách vẫn là dữ liệu minh họa. |
| `SN_DatSan` | Đơn đặt sân: khách, cụm sân, sân con, ngày/giờ/thời lượng, giá, cọc đã nhận, trạng thái, đề xuất đổi lịch và trạng thái đánh giá. |
| `SN_ThongBao` | Lịch sử thông báo đổi lịch: mã đơn, khách nhận hoặc vai trò chủ sân, tiêu đề, nội dung, thứ tự tạo. |
| `SN_KhoaGio` | Khung giờ chủ sân khóa theo cụm sân, sân con và ngày; tách dữ liệu demo và dữ liệu cục bộ. |
| `SN_YeuThich` | Danh sách yêu thích theo tài khoản và mã cụm sân; khóa chính kết hợp ngăn trùng. |
| `SN_NhatKy` | Nhật ký nghiệp vụ: người thao tác, hành động, mã đơn, nội dung và thời gian. |
| `SN_GiaoDich` | Các khoản thu/hoàn đã được chủ sân ghi nhận; không tự chuyển tiền. |
| `SN_HoanTien` | Khoản cần hoàn của đơn đã hủy và trạng thái `PENDING`/`PAID`. |
| `SN_CauHinh` | Hồ sơ, danh sách sân con, bảng giá theo giờ, bật/tắt sân, đánh giá, tùy chọn và trạng thái đọc từng thông báo theo tài khoản. |

`SN_DatSan.pitchId`, `SN_ThongBao.pitchId`, `SN_KhoaGio.pitchId`, `SN_YeuThich.pitchId` là mã `SN_CumSan.id`. `SN_ThongBao.bookingId` là mã `SN_DatSan.id`. Các liên kết hiện do ứng dụng quản lý, chưa áp dụng ràng buộc khóa ngoại để tương thích dữ liệu cũ và tài khoản xem thử.

`SanNhaDatabase.kt` chứa lược đồ, truy vấn và chuyển dữ liệu; `SanNhaStore.kt` là lớp giao tiếp với màn hình. Ghi đơn và thông báo đi cùng một transaction: nếu ghi lỗi thì cả hai được hoàn tác. Các chỉ mục hỗ trợ truy vấn lịch theo sân/ngày và theo khách.

## Chuyển dữ liệu cũ

- Nâng cấp phiên bản 6 lên 7 bằng cách thêm bảng, không xóa tài khoản hoặc sân cũ.
- Khi khởi tạo `SanNhaStore`, nhập một lần các đơn, thông báo, khóa giờ, yêu thích, hồ sơ và cấu hình từ SharedPreferences vào SQLite trong một transaction.
- Giữ bản SharedPreferences cũ để dự phòng. Cờ `migration:sharedPreferences` trong bảng `SN_CauHinh` ngăn việc nhập lại ghi đè dữ liệu mới.
- SharedPreferences chỉ còn được dùng trực tiếp cho phiên đăng nhập: `account`, `owner`, `remember`.
- Cài mới không tự sinh lịch đặt cho tài khoản thật. Nút **Xem thử giao diện** vẫn tạo dữ liệu demo. Lịch mẫu đã tồn tại trước nâng cấp được giữ nguyên để tránh mất dữ liệu.

## Nghiệp vụ phiên bản 10

Mật khẩu được băm PBKDF2-HMAC-SHA256 với salt riêng. Mật khẩu thường của tài khoản cũ được chuyển khi nâng cấp; thông tin đăng nhập không đổi. Đơn có thêm `changeReason` và `revision` để lưu lý do và ngăn thao tác từ màn hình cũ. `SanNhaBookingService` kiểm tra vai trò, trạng thái, giá, trùng lịch và ghi đơn/thông báo/thu chi trong cùng transaction. Xem [BACKEND.md](BACKEND.md) để biết các luồng và giới hạn.

## Xem và truy vấn trong Android Studio

1. Chạy ứng dụng bản debug trên máy giả lập hoặc điện thoại.
2. Mở **View → Tool Windows → App Inspection → Database Inspector**.
3. Chọn tiến trình `com.example.quanlysanbong`, mở `QuanLySanBong.db`.
4. Chọn bảng để xem dữ liệu hoặc mở cửa sổ truy vấn SQL.

Vị trí trên thiết bị: `/data/user/0/com.example.quanlysanbong/databases/QuanLySanBong.db`.

```sql
SELECT taiKhoan, hoTen, vaiTro FROM NguoiDung;
SELECT * FROM SN_CumSan;
SELECT b.id, v.name, b.court, b.date, b.start, b.duration, b.status
FROM SN_DatSan b JOIN SN_CumSan v ON v.id = b.pitchId
ORDER BY b.date, b.start;
SELECT * FROM SN_ThongBao ORDER BY sequence DESC;
SELECT * FROM SN_KhoaGio ORDER BY date, start;
```

SQLite này lưu trên từng thiết bị. Muốn khách và chủ sân ở hai điện thoại dùng chung dữ liệu, cần bổ sung API và database máy chủ. Thanh toán hiện vẫn là luồng thử nghiệm, chưa kết nối cổng thanh toán.
