# VIGO OS

## VIGO Theme (`vigo-theme/`)
Ứng dụng Android cài theme `.mtz` cho Xiaomi HyperOS (kể cả ROM Global không có nút Nhập). Gói sẵn theme **VIGO iOS17** tối ưu cho Xiaomi 13 (1080×2400).

- Cài theme: chép file vào `Download/VIGOTheme/` rồi mở màn hình áp dụng của ứng dụng Giao diện (`com.android.thememanager.ApplyThemeForScreenshot`).
- Cách khác: cùng màn hình đó, gọi theo kiểu `VIEW`.
- Chỉ đặt hình nền: lấy hình nền trong theme và đặt bằng `WallpaperManager`.
- Mở được file `.mtz` từ trình quản lý file hoặc chia sẻ vào app.

Màn hình áp dụng là màn hình ẩn của Xiaomi, có thể bị gỡ trong bản cập nhật ứng dụng Giao diện.

### Build APK
GitHub Actions → workflow **Build VIGO Theme APK** → tải artifact `VIGO-Theme-apk`.

## Theme gốc (`theme-src/`)
`gen.py` vẽ lại toàn bộ icon, hình nền, màn hình khoá và đóng gói file `.mtz`.
