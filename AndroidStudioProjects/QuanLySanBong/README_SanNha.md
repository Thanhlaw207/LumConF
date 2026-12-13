# Giao diện Sân Nhà

Giao diện Android native Kotlin/XML được triển khai từ bản thiết kế `Untitled.pdf` (30 trang). Ảnh các sân và hình minh họa đăng nhập lấy từ PDF, được lưu sẵn trong tài nguyên ứng dụng.

## Mở và chạy

Mở thư mục `AndroidStudioProjects/QuanLySanBong` bằng Android Studio, dùng Gradle JDK 21, Sync rồi Run. Activity khởi động mới là `SanNhaActivity`.

Ở màn hình đăng nhập, chọn vai trò **Người đặt sân** hoặc **Chủ sân**. Có thể đăng ký tài khoản SQLite hoặc chọn **Xem thử giao diện** để dùng dữ liệu mẫu. Chế độ xem thử được tách riêng với dữ liệu tài khoản thật.

## Các màn hình

| Trang PDF | Màn hình trong mã |
| --- | --- |
| 1–3 | Đăng nhập hai vai trò, đăng ký (`auth`) |
| 4, 9–10 | Trang chủ, tìm kiếm, bộ lọc (`home`, `filters`) |
| 5–8 | Lịch sân chủ sân, chi tiết đơn, tạo lịch thủ công, sân của tôi |
| 11–14 | Chỉnh sửa sân, bảng giá, doanh thu, tài khoản chủ sân |
| 15–19 | Chi tiết sân, chọn lịch, kiểm tra lịch đặt, thanh toán, thành công |
| 20–23 | Lịch đặt, chi tiết, yêu cầu đổi lịch, hủy lịch |
| 24–30 | Yêu thích, ưu đãi, thông báo, đánh giá, tài khoản, hồ sơ, trợ giúp |

`SanNhaUi.kt` chứa các thành phần dùng chung và icon nét; `activity_san_nha.xml` chứa khung màn hình, vùng cuộn, nút hành động và điều hướng đáy. `SanNhaCustomer.kt`, `SanNhaAccount.kt` và `SanNhaOwner.kt` chứa từng nhóm màn hình. Đăng nhập/đăng ký dùng `DatabaseHelper` hiện có; lịch và cấu hình mới được lưu bằng `SanNhaStore` trên thiết bị.

## Phạm vi hoạt động

- Tìm kiếm tên/khu vực, chọn loại sân, ngày, giờ, khoảng cách và mức giá; thêm/bỏ sân yêu thích.
- Chọn lịch, tính tiền theo thời lượng và từng khung giá, kiểm tra trùng lịch, tạo lịch thử, xem lịch, đổi/hủy và đánh giá.
- Chủ sân tạo lịch thủ công, ghi nhận khoản tiền đã nhận, khóa giờ, duyệt/từ chối đổi lịch, quản lý sân/giá và xem/chia sẻ doanh thu.
- Khách gửi yêu cầu đổi lịch sẽ tạo thông báo chưa đọc cho chủ cụm Gia Định. Khi chủ sân duyệt hoặc từ chối, khách của đơn nhận thông báo riêng; chạm thông báo để mở chi tiết đơn. Chuông hiển thị số thông báo đổi lịch chưa đọc, hỗ trợ đọc từng thông báo hoặc đọc tất cả. Lịch sử được lưu sau khi duyệt và tách giữa dữ liệu xem thử với tài khoản thật. Luồng này hiện dùng chung dữ liệu trên một thiết bị; chưa có thông báo đẩy hoặc đồng bộ giữa các máy.
- Hồ sơ, tùy chọn và dữ liệu mẫu được lưu trên thiết bị; ngày lịch dùng ngày hiện tại, không cố định theo ngày trong bản vẽ.

## Chưa kết nối dịch vụ bên ngoài

Ứng dụng dùng SQLite `QuanLySanBong.db` phiên bản 10 cho tài khoản, cụm sân, lịch đặt, thông báo, yêu thích, khóa giờ và cấu hình. Xem [DATABASE.md](DATABASE.md) để biết các bảng, cơ chế chuyển dữ liệu cũ và cách mở Database Inspector. Tài khoản thật không còn tự được thêm lịch mẫu; dữ liệu cũ được giữ nguyên. Chọn **Xem thử giao diện** để tạo dữ liệu demo. Khách và chủ sân trên cùng thiết bị xem chung lịch đã lưu.

MoMo, VNPAY, VietQR, xác thực OTP, thông báo đẩy, chat hỗ trợ, đồng bộ giữa các máy và tải ảnh chưa được tích hợp. Tài khoản khách gửi yêu cầu chờ chủ sân xác nhận; bước này không thu tiền. Chủ sân ghi nhận các khoản đã thực tế nhận/hoàn. Chế độ xem thử vẫn tách riêng dữ liệu demo. Xem [BACKEND.md](BACKEND.md) để biết các nghiệp vụ đã hoàn thiện và giới hạn vận hành. Thông tin hỗ trợ và chính sách trong PDF là dữ liệu thiết kế cần được xác nhận trước khi vận hành.

Các Activity cũ và bảng dữ liệu cũ được giữ tương thích. `DatabaseHelper` được nâng cấp để bổ sung các bảng cho giao diện mới. Có thể tiếp tục nối API/backend vào các màn hình hiện tại.
