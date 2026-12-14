# Video demo ứng dụng Sân Nhà

Video quay trực tiếp `SanNhaActivity` trên máy giả lập Android, không dùng ảnh thiết kế để giả lập màn hình. Phụ đề tiếng Việt nằm ngoài giao diện điện thoại. Bản xuất dọc 1080×1920, MP4 H.264, không giọng đọc.

## File bàn giao

- `SanNha-Demo-DayDu.mp4`: video hoàn chỉnh, có phụ đề gắn sẵn và chương trong MP4.
- `SanNha-Demo-DayDu.srt`: phụ đề rời.
- `NoiDung-Video.md`: mục lục các cảnh kèm mốc thời gian.
- `render-demo.ps1`: dựng lại video từ bản quay thô và các mốc cảnh.

Các video, công cụ FFmpeg và khung hình tạm được bỏ qua bởi Git để tránh đưa file nhị phân lớn vào lịch sử mã nguồn.

## Nội dung

Đăng ký, đăng nhập hai vai trò, hồ sơ và đổi mật khẩu; trang chủ, tìm kiếm, bộ lọc, chi tiết sân, yêu thích, ưu đãi; chọn lịch, kiểm tra giá, gửi yêu cầu; xác nhận đơn, gửi và duyệt/từ chối đổi lịch, thông báo; tạo đơn tại quầy, ghi nhận tiền đã nhận, hủy đơn và ghi nhận hoàn tiền; khóa/mở giờ, thêm và chỉnh sửa sân, bảng giá; báo cáo doanh thu/dòng tiền, lịch hoàn thành và đánh giá; tài khoản, trợ giúp và điều khoản.

Video nói rõ những chức năng chưa có dịch vụ bên ngoài: đồng bộ giữa điện thoại, OTP, thông báo đẩy và giao dịch ngân hàng. Các nút gọi/email chỉ được giới thiệu, không thực hiện liên hệ bên ngoài.

## Quay lại

Kịch bản `SanNhaVideoDemo.kt` chỉ chạy khi có tham số `recordDemo=true`; test thông thường bỏ qua kịch bản này. Kịch bản dùng một database và SharedPreferences tạm, tạo một tài khoản đăng ký tạm để minh họa đổi mật khẩu rồi xóa tài khoản đó khi kết thúc. Không thay đổi các lịch đặt hiện có trong database chính.

```powershell
./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.example.quanlysanbong.SanNhaVideoDemo -e recordDemo true com.example.quanlysanbong.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/sannha_demo_raw.mp4 demo-video/raw.mp4
adb pull /sdcard/Android/data/com.example.quanlysanbong/files/demo_video demo-video/capture
```

Đặt FFmpeg có hỗ trợ libass tại `demo-video/tools/package/ffmpeg.exe`, rồi chạy:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File demo-video/render-demo.ps1
```

Thiết bị phải hỗ trợ `screenrecord --time-limit 0`. Không sử dụng máy giả lập để làm việc khác trong lúc kịch bản đang quay.
