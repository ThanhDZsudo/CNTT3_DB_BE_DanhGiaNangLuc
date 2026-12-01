# Bài làm CinemaBox – Database + Backend

Họ tên: Nguyễn Tiến Thành
Mã sinh viên: PTIT-HN-205
Lớp: K24-CNTT3

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [ ] I2  - [ ] I3  - [x] Endpoint GET /api/rooms/{id}
- [x] F1  - [ ] F2  - [x] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Ở Pha 1 đã tạo khung I1–I3, F1–F3 và `GET /api/rooms/{id}` (commit `P1`). Sang Pha 2 dùng AI để sửa lỗi I2, I3, F2, hoàn thiện `GlobalExceptionHandler` + `RoomService` (`@Transactional`), hoàn thiện API khách hàng và toàn bộ Mục 4.3 (kèm nâng cao).

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Kết hợp khoá công bằng `ReentrantLock(true)` theo từng `showtimeId` trong `BookingService` (bên ngoài `TransactionTemplate`) với khoá bi quan `PESSIMISTIC_WRITE` (`ShowtimeRepository.findByIdForUpdate`) trong transaction và ràng buộc mức CSDL `CONSTRAINT ck_showtimes_available_seats CHECK (available_seats >= 0)` trong `schema.sql`. Nhờ khoá theo từng `showtimeId` ở tầng ứng dụng trước khi mở transaction, nhiều request vào cùng suất chiếu không chiếm cạn connection pool HikariCP trong lúc chờ `FakePaymentGateway` (80 ms), trong khi các suất chiếu khác nhau vẫn xử lý song song và không xảy ra từ chối nhầm `409 NOT_ENOUGH_SEATS` khi có request thanh toán lỗi đồng thời. Đã kiểm chứng bằng các test đa luồng (`CountDownLatch` + `ExecutorService`) trong `BookingApiAndConcurrencyTest` qua lệnh `.\gradlew.bat test`.

### Cách bạn hoàn tác khi thanh toán lỗi

Toàn bộ bước kiểm tra ghế, tính tiền (giảm 20% làm tròn xuống cho hạng `GOLD`), gọi `paymentGateway.charge(...)`, trừ `available_seats` và lưu `Booking` được thực hiện bên trong một transaction của `TransactionTemplate` (`BookingService.createBookingInTx`). Do gọi `paymentGateway.charge(...)` trước khi ghi thay đổi xuống DB và `PaymentFailedException` là `RuntimeException`, khi cổng thanh toán từ chối thì `TransactionTemplate` tự động rollback toàn bộ transaction, giữ nguyên `available_seats` và không lưu bất kỳ bản ghi `Booking` nào; `GlobalExceptionHandler` bắt `PaymentFailedException` và trả về `402 PAYMENT_FAILED`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- `SqlQueriesTest`:
  - `i1_phimThang11_dungCotVaBienNgay`: kiểm tra tên cột, thứ tự và biên ngày `01/11/2026`–`30/11/2026` của `i1_phim_thang_11.sql`.
  - `i2_suatBuoiToi_dungCotVaBienGio`: kiểm tra JOIN 3 bảng, biên giờ `18:00:00`–`23:59:59`, `available_seats >= 1` của `i2_suat_buoi_toi.sql`.
  - `i3_veKhachGold_dungCotVaSapXep`: kiểm tra JOIN 4 bảng, khách `GOLD` có vé `CONFIRMED` và sắp xếp của `i3_ve_khach_gold.sql`.
  - `f1_employees_dayDuRangBuoc`: kiểm tra `CREATE TABLE employees` (`id` tự tăng, `hired_at` mặc định ngày hiện tại, `room_id` cho phép `NULL` và FK, `CHECK` role & salary >= 4.000.000, `UNIQUE` email, `NOT NULL`, độ dài chuỗi).
  - `f2_veTheoTheLoai_dungSoPhimVaSoVeKeCaChuaBanDuoc`: kiểm tra thống kê `so_phim`, `so_ve = 0` với thể loại chưa bán được vé của `f2_ve_theo_the_loai.sql`.
  - `f3_khachMuaNhieu_dungHavingVaSapXep`: kiểm tra lọc `HAVING SUM(quantity) >= 6` và sắp xếp của `f3_khach_mua_nhieu.sql`.
- `RoomAndCustomerApiTest`:
  - `roomById_thanhCongVaCoSuatChieu`, `roomById_phongChuaCoSuatChieuTraZero`, `roomById_khongTonTaiTra404VaSaiKieuTra400`: kiểm tra `GET /api/rooms/{id}` đầy đủ 4 trường, phòng chưa có suất = 0, lỗi 404/400.
  - `createCustomer_hopLeMacDinhStandardVaDocLaiDuoc`, `createCustomer_hopLeVoiGoldVaPhoneVaBien80KyTu`: kiểm tra `POST /api/customers` trả 201, trim `fullName`, mặc định `STANDARD`, đọc lại qua `GET /api/customers/{id}`.
  - `createCustomer_duLieuSaiTra400ValidationFailed`, `createCustomer_trungEmailTra409Conflict`, `createCustomer_jsonHongTra400BadRequest`: kiểm tra `VALIDATION_FAILED` (kể cả `fullName` < 2 ký tự sau trim, `memberLevel` lạ), trùng email `409 CONFLICT`, JSON sai `400 BAD_REQUEST`.
  - `getCustomerById_khongTonTaiTra404`, `listCustomers_phanTrangSapXepEmailVaLoiThamSo`: kiểm tra `GET /api/customers/{id}` và phân trang/sắp xếp theo `email`, trang vượt quá, tham số sai `400 BAD_REQUEST`.
- `BookingApiAndConcurrencyTest`:
  - `datVeHopLe_standardVaGoldGiam20PhanTramLamTronXuong`: kiểm tra `POST /api/bookings` trả 201, tính tiền thường và giảm 20% làm tròn xuống cho `GOLD`, trừ ghế đúng.
  - `datVeSaiDuLieu_khongTonTai_hetGhe`: kiểm tra validation `quantity` [1..6], 404 khi thiếu khách/suất, `409 NOT_ENOUGH_SEATS`, đặt đúng bằng số ghế còn lại.
  - `thanhToanBiTuChoi_tra402VaHoanTacDuLieu`: kiểm tra khi `totalAmount > 1.000.000` trả `402 PAYMENT_FAILED`, `available_seats` giữ nguyên và không có vé nào được lưu.
  - `huyVe_traLaiGheVaChanHuyLai`: kiểm tra `POST /api/bookings/{id}/cancel` trả `200` với `status = CANCELLED`, trả ghế, huỷ lại trả `409 INVALID_STATE`, không tồn tại trả `404`.
  - `coSoDuLieuTuChanSoGheAm`: kiểm tra ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql` chặn cập nhật số ghế âm.
  - `dongThoiMotSuatChieu_banDungSoGheKhongVuotKhongTuChoiNham`: 20 luồng đặt đồng thời vào suất có 10 ghế -> đúng 10 thành công, 10 `409 NOT_ENOUGH_SEATS`, tổng ghế khớp.
  - `dongThoiHaiSuatChieu_khongSuatNaoBanVuot`: 30 luồng đặt đồng thời vào 2 suất độc lập (7 và 5 ghế) -> đúng 7 và 5 vé thành công, không suất nào bán vượt.
  - `dongThoiLanThanhToanLoi_maTraVeVaDuLieuVanDung`: 10 luồng vừa đặt hợp lệ vừa vượt hạn mức thanh toán cùng lúc -> đúng 5 `201` và 5 `402 PAYMENT_FAILED`, ghế còn lại khớp.
  - `dongThoiHuyCungMotVe_chiMotLanThanhCong`: 8 luồng huỷ cùng một vé -> đúng 1 lần `200`, 7 lần `409 INVALID_STATE`, ghế chỉ được hoàn một lần.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Hoàn thiện và sửa các mục Pha 1 chưa dùng AI (SQL I1–I3, F1–F3, API `rooms`, API `customers`, xử lý lỗi chung) | Sửa I2 (`CAST(start_time AS TIME)`, `s.available_seats >= 1`), I3 (JOIN 4 bảng đúng tên cột), F2 (`LEFT JOIN showtimes` rồi `bookings`), thêm `GlobalExceptionHandler` cho validation/400/409 và hoàn thiện gói `customer` | Giữ giải pháp và viết `SqlQueriesTest`, `RoomAndCustomerApiTest`; khi chạy test phát hiện lỗi tách câu lệnh theo dấu `;` trong comment `schema.sql` của test helper nên sửa lại cách đọc script và xác nhận 18/18 test xanh |
| 2 | Triển khai nốt Mục 4.3 (đặt vé an toàn, đồng thời, huỷ vé, ràng buộc DB, test nâng cao) | Gợi ý dùng `ReentrantLock(true)` theo `showtimeId` kết hợp `PESSIMISTIC_WRITE` + `TransactionTemplate`, thêm `CHECK (available_seats >= 0)` vào `schema.sql`, triển khai `POST /api/bookings` và `POST /api/bookings/{id}/cancel` | Giữ `ReentrantLock` theo suất + `PESSIMISTIC_WRITE` thay vì chỉ khoá DB thuần để tránh nghẽn connection pool HikariCP khi nhiều luồng chờ `FakePaymentGateway` 80 ms và tránh từ chối nhầm `409` khi có request lỗi thanh toán; giữ `TransactionTemplate` thay cho `@Transactional` nội bộ để tránh lỗi self-invocation và đảm bảo rollback `PaymentFailedException` |
| 3 | Kiểm chứng toàn bộ hệ thống sau khi hoàn thiện cả Pha 1 và Pha 2 | Viết `BookingApiAndConcurrencyTest` test từng tình huống biên, rollback `402`, ràng buộc DB và các kịch bản đa luồng hỗn hợp | Giữ toàn bộ bộ test tự động trên `RANDOM_PORT` + `TestRestTemplate` và `CountDownLatch`; chạy `.\gradlew.bat test --rerun-tasks` và `.\gradlew.bat bootJar` xác nhận 27/27 test xanh và build jar thành công |
