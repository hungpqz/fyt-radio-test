# RadioCheck: chẩn đoán radio FM/AM trên màn Android FYT (Hyundai Grand i10 2014, không hộp CAN)

Người dùng viết tiếng Việt: trả lời và viết chú thích bằng tiếng Việt.
App riêng, KHÔNG dính tới DoorAlert (repo hungpqz/fyt-door-alert).

## Luật bắt buộc
- CHỈ ĐỌC com.syu.ms: chỉ getRemoteModule, register, unregister, get. Không bao giờ gọi IRemoteModule.cmd
  (đổi đài, quét, đổi vùng). Số transaction chỉ nằm trong bridge/SyuIpcSpec.kt.
  Muốn thêm nút quét tự động (cần cmd) thì phải hỏi người dùng trước.
- FYT-Launcher-Mod, FytRadio, FYTCanbusMonitor chỉ là nguồn thông tin, KHÔNG chép mã.
- Logic thuần đặt trong :core và có unit test.

## Dữ kiện đã kiểm từ nguồn
- Module radio = 1; mã update xem core/RadioCodes.kt. Module main mã 0 = app id (1 hoặc 11 = radio).
- FM: firmware UNISOC gửi theo 10 kHz (9100 = 91.0 MHz), PX gửi kHz. AM luôn kHz.
- Mã 16 = [min, max, bước, số bước] của băng đang chọn.
- KHÔNG có cường độ sóng: đo gián tiếp bằng số đài khi quét + stereo.
- Mã 25 AIR_LINE (ăng-ten) chưa rõ ý nghĩa: chỉ hiện giá trị thô.

## Cấu trúc
- core/  RadioCodes, Freq/BandPlan/VietnamPlan, RadioState + ScanSession, Diagnosis + Checklist (có test)
- app/ bridge/   SyuIpcSpec, ReadOnlySyuModule, ModuleCallbackBinder
- app/ data/     RadioRepository (kết nối + trạng thái + log CSV + xuất báo cáo), Report, StockRadio
- app/ service/  WatchService (giữ kết nối + bảng nổi khi đang ở radio gốc)
- app/ update/   Updater (release "latest" của chính repo công khai này)
- app/ ui/       MainActivity (5 tab), Screens

## Build
- Cloud không tới được Google Maven: APK build trên GitHub Actions mỗi lần push main,
  đăng ở release "latest" (RadioCheck-debug.apk + version.json). versionCode = 1000 + run_number.
- Test logic: ./gradlew :core:test
