# Backend SQLite của Sân Nhà

Phạm vi triển khai: ứng dụng Android chạy độc lập, dùng SQLite trên thiết bị theo lựa chọn của người dùng. Database hiện là phiên bản **10**. Không cần chạy dịch vụ bên ngoài.

## Kết quả rà soát và xử lý

| Vấn đề trước đây | Cách xử lý hiện tại |
| --- | --- |
| Mật khẩu lưu dạng thường | Băm PBKDF2-HMAC-SHA256, 210.000 vòng, salt ngẫu nhiên riêng 16 byte. Chuyển mật khẩu cũ khi nâng cấp và hỗ trợ chuyển khi đăng nhập tài khoản cũ. Đổi mật khẩu kiểm tra mật khẩu hiện tại và ghi hash mới. |
| UI tự ghi trạng thái/tiền vào đơn | Các thao tác của giao diện mới đi qua `SanNhaBookingService`; vai trò được đọc từ `NguoiDung`, không dùng cờ giao diện để cấp quyền. |
| Kiểm tra trùng trước khi ghi có thể bị hai lượt đặt vượt qua | Kiểm tra sân, giờ hoạt động, khóa giờ và các đơn giao nhau ngay bên trong transaction ghi đơn. |
| Màn hình cũ có thể ghi đè thay đổi mới | Mỗi đơn có `revision`; lệnh sửa đối chiếu toàn bộ snapshot gồm revision, từ chối khi dữ liệu đã thay đổi. |
| Khách tự bấm thành công thanh toán | Khách thật gửi yêu cầu `PENDING`, tiền đã nhận bằng 0. Chủ sân xác nhận thành `CONFIRMED`, rồi chủ động ghi nhận tiền thực tế. Demo giữ trạng thái riêng. |
| Có thể truyền giá/cọc sai khi khách tạo đơn | Backend tính lại giá theo khung giờ, cuối tuần và điều kiện mã ưu đãi; bỏ giá, cọc và trạng thái do giao diện gửi lên. |
| Lý do đổi lịch bị bỏ mất | Lưu `changeReason`, đề xuất ngày/giờ và lịch sử yêu cầu; lịch cũ được giữ đến khi duyệt. Khi duyệt kiểm tra lại trùng lịch. |
| Không có lịch sử thu/hoàn | `SN_GiaoDich` ghi khoản đã nhận/đã hoàn; `SN_HoanTien` theo dõi khoản cần trả; transaction và kiểm tra trạng thái ngăn ghi nhận lặp. |
| Hủy chỉ đổi nhãn đơn | Hủy giải phóng lịch, xóa đề xuất đổi lịch, tạo khoản cần hoàn theo chính sách và gửi thông báo. |
| Đổi tên sân mất giá/giờ khóa | Đổi tên đồng thời cập nhật đơn, revision, khung khóa, các mức giá, cấu hình mặt sân và tiện ích trong một transaction. |
| Khóa giờ không mở lại được | Chủ sân có thể chạm khoảng khóa để mở khóa; xác nhận sẽ xóa các khoảng khóa giao với ô thời gian được chọn. |
| Đơn tại quầy gắn vào tài khoản chủ sân | Gắn theo số điện thoại khách đã đăng ký; nếu khách chưa có tài khoản, dùng mã khách tại quầy và liên kết lại khi họ đăng ký sau này. |

## Luồng vận hành

1. Khách `0909000002` / `Khach123` chọn Gia Định → chọn giờ → nhập thông tin → gửi yêu cầu. Đơn được lưu và giữ khung giờ, chủ sân nhận thông báo.
2. Đăng nhập chủ sân `0909000001` / `ChuSan123`, mở thông báo hoặc Lịch sân → chi tiết đơn → **Xác nhận lịch đặt**.
3. Khi đã nhận tiền thực tế, chủ sân chọn **Thu nốt…**. Thao tác chỉ ghi sổ, không gọi ngân hàng. Đơn tại quầy có thể ghi nhận cọc lúc tạo.
4. Khách gửi đề xuất đổi lịch kèm lý do. Chủ sân duyệt/từ chối; khách nhận kết quả. Đơn đã hủy/kết thúc không thể đổi và yêu cầu cũ không thể được duyệt lại.
5. Khách hủy trước ít nhất 24 giờ được lập khoản cần hoàn toàn bộ tiền đã nhận; dưới 24 giờ không tạo khoản hoàn. Nếu chủ sân hủy, lập khoản hoàn toàn bộ. Chủ sân mở đơn đã hủy để **Ghi nhận đã hoàn…** sau khi thực tế trả tiền.
6. Khách chỉ đánh giá đơn của mình sau khi kết thúc, mỗi đơn một lần. Ghi nhận đánh giá và trạng thái đã đánh giá đi cùng transaction.

Thời gian dựa vào đồng hồ thiết bị. Quy tắc giờ: 06:00–23:00, thời lượng tối thiểu 60 phút, theo bước 30 phút. Các khoảng đặt được tính dạng `[bắt đầu, kết thúc)`, nên hai lượt nối tiếp đúng giờ không bị xem là trùng.

## Kiến trúc và dữ liệu

- `SanNhaBookingService.kt`: lớp nghiệp vụ và kiểm tra quyền cho các thao tác của giao diện mới.
- `SanNhaDatabase.kt`: lược đồ, truy vấn có tham số và transaction SQLite.
- `DatabaseHelper.kt`: tài khoản, nâng cấp database, đăng nhập/đăng ký/đổi mật khẩu và tương thích Activity cũ.
- `SanNhaPasswords.kt`: tạo và xác minh hash mật khẩu.
- `SanNhaStore.kt`: các dữ liệu đọc/cấu hình và dữ liệu demo. Các hàm ghi mức thấp chỉ dùng cho dữ liệu demo/kiểm tra; không dùng để triển khai thao tác người dùng mới.
- `SN_NhatKy`: lưu tạo đơn, xác nhận, yêu cầu/duyệt/từ chối đổi lịch, sửa lịch, thu tiền, hủy, hoàn và đánh giá. Thông báo và thay đổi đơn được ghi cùng transaction.

Báo cáo **Doanh thu** tách tổng giá trị đơn đã xác nhận theo ngày đá và dòng tiền thu/hoàn theo ngày ghi nhận. Sổ thu chi mới bắt đầu từ lần nâng cấp này; các khoản cọc lịch sử vẫn còn trên đơn, không tự dựng giao dịch quá khứ.

Xem [DATABASE.md](DATABASE.md) để mở database trong Android Studio và truy vấn các bảng. Khi nâng cấp, giữ tài khoản và dữ liệu cũ; tên bảng mới có tiền tố `SN_` để tránh trùng cấu trúc của các bản thử nghiệm trước.

## Giới hạn còn lại

- Bản này vận hành **một cụm sân Gia Định**. Các tài khoản `CHU_SAN` là nhân sự quản lý chung cụm đó, chưa tách doanh nghiệp độc lập theo từng chủ sân. D3/Cầu Đỏ là danh mục giới thiệu/demo; tài khoản thật không tạo yêu cầu ở địa điểm chưa có màn quản lý.
- Mật khẩu và quyền ứng dụng được xử lý trong SQLite cục bộ; đây không phải cơ chế xác thực với máy chủ. Máy có quyền truy cập toàn bộ dữ liệu ứng dụng vẫn có thể sửa database.
- Không có đồng bộ giữa điện thoại, thông báo đẩy khi app đóng, xác minh số điện thoại/OTP, cổng thanh toán hoặc hoàn tiền qua ngân hàng. Các phần này cần hệ thống bên ngoài.
- Đơn `PENDING` giữ khung giờ đến khi chủ sân xử lý; chưa có tác vụ tự động hết hạn yêu cầu. Chủ sân nên xác nhận/hủy yêu cầu tồn đọng trong lịch vận hành.
- Ảnh, đánh giá minh họa và khoảng cách trong danh mục chưa kết nối dịch vụ ảnh/bản đồ/đánh giá trực tuyến.
- Các Activity cũ giữ lại để tương thích; luồng chính được kiểm tra là `SanNhaActivity`.

## Kiểm tra

`SanNhaBackendTest` bao phủ đặt cùng giờ từ hai luồng, tính lại giá, quyền khách/chủ sân, trạng thái cũ, duyệt lịch bị trùng, lý do đổi lịch, thu/hoàn lặp, sổ tiền, đổi tên giữ giá/khóa và liên kết khách tại quầy. `SanNhaDatabaseTest` kiểm tra nâng cấp không mất dữ liệu. Các bài kiểm tra giao diện kiểm tra đăng ký/đăng nhập, đặt sân, thông báo đổi lịch và chuyển tab.

Build và unit test:

```powershell
./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest
```

Để chạy trực tiếp trên máy giả lập đã cài hai APK debug và androidTest:

```text
adb shell am instrument -w com.example.quanlysanbong.test/androidx.test.runner.AndroidJUnitRunner
```
