package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.movie.Movie;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

/**
 * Kiểm thử API đặt vé, huỷ vé, ràng buộc DB, hoàn tác khi thanh toán lỗi
 * và xử lý đồng thời (Mục 4.3.1 – 4.3.4).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingApiAndConcurrencyTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Showtime createShowtime(long price, int availableSeats) {
        Movie movie = movieRepository.findById(1L).orElseThrow();
        Room room = roomRepository.findById(1L).orElseThrow();
        Showtime s = new Showtime();
        s.setMovie(movie);
        s.setRoom(room);
        s.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.saveAndFlush(s);
    }

    private Customer createCustomer(String email, String memberLevel) {
        Customer c = new Customer();
        c.setFullName("Khách Test");
        c.setEmail(email);
        c.setMemberLevel(memberLevel);
        return customerRepository.saveAndFlush(c);
    }

    private ResponseEntity<String> postBooking(Long customerId, Long showtimeId, Integer quantity) throws Exception {
        String json = objectMapper.writeValueAsString(Map.of(
                "customerId", customerId,
                "showtimeId", showtimeId,
                "quantity", quantity));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.postForEntity("/api/bookings", new HttpEntity<>(json, headers), String.class);
    }

    private ResponseEntity<String> postRawBooking(String rawJson) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.postForEntity("/api/bookings", new HttpEntity<>(rawJson, headers), String.class);
    }

    @Test
    void datVeHopLe_standardVaGoldGiam20PhanTramLamTronXuong() throws Exception {
        Customer standard = createCustomer("std_" + System.nanoTime() + "@test.vn", "STANDARD");
        Customer gold = createCustomer("gold_" + System.nanoTime() + "@test.vn", "GOLD");
        Showtime showtime = createShowtime(100_001L, 10);

        ResponseEntity<String> r1 = postBooking(standard.getId(), showtime.getId(), 2);
        assertEquals(HttpStatus.CREATED, r1.getStatusCode());
        JsonNode b1 = objectMapper.readTree(r1.getBody());
        assertEquals(200_002L, b1.get("totalAmount").asLong());
        assertEquals("CONFIRMED", b1.get("status").asText());
        assertTrue(b1.get("paymentRef").asText().startsWith("PAY-"));
        assertNotNull(b1.get("createdAt").asText());

        // GOLD giảm 20%: 100001 * 1 * 0.8 = 80000.8 -> làm tròn xuống 80000
        ResponseEntity<String> r2 = postBooking(gold.getId(), showtime.getId(), 1);
        assertEquals(HttpStatus.CREATED, r2.getStatusCode());
        JsonNode b2 = objectMapper.readTree(r2.getBody());
        assertEquals(80_000L, b2.get("totalAmount").asLong());
        assertEquals("CONFIRMED", b2.get("status").asText());

        Showtime reloaded = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(7, reloaded.getAvailableSeats());
    }

    @Test
    void datVeSaiDuLieu_khongTonTai_hetGhe() throws Exception {
        Customer standard = createCustomer("val_" + System.nanoTime() + "@test.vn", "STANDARD");
        Showtime showtime = createShowtime(80_000L, 2);

        // Thiếu trường hoặc quantity ngoài [1..6] -> 400 VALIDATION_FAILED
        ResponseEntity<String> badQty = postRawBooking("""
                { "customerId": %d, "showtimeId": %d, "quantity": 7 }
                """.formatted(standard.getId(), showtime.getId()));
        assertEquals(HttpStatus.BAD_REQUEST, badQty.getStatusCode());
        JsonNode badQtyJson = objectMapper.readTree(badQty.getBody());
        assertEquals("VALIDATION_FAILED", badQtyJson.get("error").asText());
        assertEquals("quantity", badQtyJson.get("details").get(0).get("field").asText());

        ResponseEntity<String> missingFields = postRawBooking("{}");
        assertEquals(HttpStatus.BAD_REQUEST, missingFields.getStatusCode());
        assertEquals("VALIDATION_FAILED", objectMapper.readTree(missingFields.getBody()).get("error").asText());

        // Khách hoặc suất không tồn tại -> 404 NOT_FOUND
        ResponseEntity<String> noCustomer = postBooking(999_999L, showtime.getId(), 1);
        assertEquals(HttpStatus.NOT_FOUND, noCustomer.getStatusCode());
        assertEquals("NOT_FOUND", objectMapper.readTree(noCustomer.getBody()).get("error").asText());

        ResponseEntity<String> noShowtime = postBooking(standard.getId(), 999_999L, 1);
        assertEquals(HttpStatus.NOT_FOUND, noShowtime.getStatusCode());
        assertEquals("NOT_FOUND", objectMapper.readTree(noShowtime.getBody()).get("error").asText());

        // Vượt số ghế -> 409 NOT_ENOUGH_SEATS, dữ liệu giữ nguyên
        ResponseEntity<String> overSeats = postBooking(standard.getId(), showtime.getId(), 3);
        assertEquals(HttpStatus.CONFLICT, overSeats.getStatusCode());
        assertEquals("NOT_ENOUGH_SEATS", objectMapper.readTree(overSeats.getBody()).get("error").asText());
        assertEquals(2, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        // Đặt đúng bằng số ghế còn lại -> 201 Created, còn 0 ghế
        ResponseEntity<String> exactSeats = postBooking(standard.getId(), showtime.getId(), 2);
        assertEquals(HttpStatus.CREATED, exactSeats.getStatusCode());
        assertEquals(0, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
    }

    @Test
    void thanhToanBiTuChoi_tra402VaHoanTacDuLieu() throws Exception {
        Customer standard = createCustomer("payfail_" + System.nanoTime() + "@test.vn", "STANDARD");
        Showtime showtime = createShowtime(300_000L, 10);
        long bookingsBefore = bookingRepository.count();

        // 4 * 300.000 = 1.200.000 > 1.000.000 -> FakePaymentGateway ném PaymentFailedException
        ResponseEntity<String> res = postBooking(standard.getId(), showtime.getId(), 4);
        assertEquals(HttpStatus.PAYMENT_REQUIRED, res.getStatusCode());
        JsonNode err = objectMapper.readTree(res.getBody());
        assertEquals(402, err.get("status").asInt());
        assertEquals("PAYMENT_FAILED", err.get("error").asText());

        // Chứng minh dữ liệu đã hoàn tác: ghế giữ nguyên và không có bản ghi booking nào được lưu
        assertEquals(10, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
        assertEquals(bookingsBefore, bookingRepository.count());
        Integer confirmedForShowtime = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtime.getId());
        assertEquals(0, confirmedForShowtime);
    }

    @Test
    void huyVe_traLaiGheVaChanHuyLai() throws Exception {
        Customer standard = createCustomer("cancel_" + System.nanoTime() + "@test.vn", "STANDARD");
        Showtime showtime = createShowtime(100_000L, 10);

        ResponseEntity<String> createdRes = postBooking(standard.getId(), showtime.getId(), 3);
        assertEquals(HttpStatus.CREATED, createdRes.getStatusCode());
        long bookingId = objectMapper.readTree(createdRes.getBody()).get("id").asLong();
        assertEquals(7, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        // Huỷ lần 1 -> 200 CANCELLED, hoàn 3 ghế
        ResponseEntity<String> cancel1 = rest.postForEntity("/api/bookings/" + bookingId + "/cancel", null, String.class);
        assertEquals(HttpStatus.OK, cancel1.getStatusCode());
        JsonNode cancelBody = objectMapper.readTree(cancel1.getBody());
        assertEquals(bookingId, cancelBody.get("id").asLong());
        assertEquals("CANCELLED", cancelBody.get("status").asText());
        assertEquals(3, cancelBody.get("quantity").asInt());
        assertEquals(10, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        // Huỷ lần 2 -> 409 INVALID_STATE, không hoàn ghế thêm
        ResponseEntity<String> cancel2 = rest.postForEntity("/api/bookings/" + bookingId + "/cancel", null, String.class);
        assertEquals(HttpStatus.CONFLICT, cancel2.getStatusCode());
        assertEquals("INVALID_STATE", objectMapper.readTree(cancel2.getBody()).get("error").asText());
        assertEquals(10, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        // Huỷ vé không tồn tại -> 404 NOT_FOUND
        ResponseEntity<String> notFound = rest.postForEntity("/api/bookings/999999/cancel", null, String.class);
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());
        assertEquals("NOT_FOUND", objectMapper.readTree(notFound.getBody()).get("error").asText());
    }

    @Test
    void coSoDuLieuTuChanSoGheAm() {
        Showtime showtime = createShowtime(100_000L, 5);
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtime.getId()));
        assertEquals(5, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
    }

    @Test
    void dongThoiMotSuatChieu_banDungSoGheKhongVuotKhongTuChoiNham() throws Exception {
        Customer customer = createCustomer("conc1_" + System.nanoTime() + "@test.vn", "STANDARD");
        int initialSeats = 10;
        Showtime showtime = createShowtime(100_000L, initialSeats);

        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return postBooking(customer.getId(), showtime.getId(), 1);
            }));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        int createdCount = 0;
        int notEnoughCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get(15, TimeUnit.SECONDS);
            if (res.getStatusCode() == HttpStatus.CREATED) {
                createdCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                assertEquals("NOT_ENOUGH_SEATS", objectMapper.readTree(res.getBody()).get("error").asText());
                notEnoughCount++;
            } else {
                throw new AssertionError("Mã trạng thái bất ngờ: " + res.getStatusCode() + " - " + res.getBody());
            }
        }
        pool.shutdown();

        assertEquals(10, createdCount);
        assertEquals(10, notEnoughCount);
        assertShowtimeInvariant(showtime.getId(), initialSeats);
    }

    @Test
    void dongThoiHaiSuatChieu_khongSuatNaoBanVuot() throws Exception {
        Customer customer = createCustomer("conc2_" + System.nanoTime() + "@test.vn", "STANDARD");
        Showtime s1 = createShowtime(90_000L, 7);
        Showtime s2 = createShowtime(90_000L, 5);

        int threads = 30;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> s1Statuses = new ArrayList<>();
        List<Future<Integer>> s2Statuses = new ArrayList<>();

        for (int i = 0; i < 15; i++) {
            s1Statuses.add(pool.submit(bookingTask(ready, start, customer.getId(), s1.getId(), 1)));
            s2Statuses.add(pool.submit(bookingTask(ready, start, customer.getId(), s2.getId(), 1)));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        int s1Created = countStatus(s1Statuses, 201);
        int s1Conflict = countStatus(s1Statuses, 409);
        int s2Created = countStatus(s2Statuses, 201);
        int s2Conflict = countStatus(s2Statuses, 409);
        pool.shutdown();

        assertEquals(7, s1Created);
        assertEquals(8, s1Conflict);
        assertEquals(5, s2Created);
        assertEquals(10, s2Conflict);
        assertShowtimeInvariant(s1.getId(), 7);
        assertShowtimeInvariant(s2.getId(), 5);
    }

    @Test
    void dongThoiLanThanhToanLoi_maTraVeVaDuLieuVanDung() throws Exception {
        Customer standard = createCustomer("mix_" + System.nanoTime() + "@test.vn", "STANDARD");
        int initialSeats = 10;
        // 250.000/vé: mua 1 vé -> 250.000 (thành công); mua 5 vé -> 1.250.000 (vượt 1.000.000 -> 402)
        // Tổng vé mua thành công tối đa là 5 nên luôn còn >= 5 ghế cho mọi request lỗi thanh toán.
        Showtime showtime = createShowtime(250_000L, initialSeats);

        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < 5; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return postBooking(standard.getId(), showtime.getId(), 1);
            }));
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return postBooking(standard.getId(), showtime.getId(), 5);
            }));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        int okCount = 0;
        int payFailCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get(15, TimeUnit.SECONDS);
            if (res.getStatusCode() == HttpStatus.CREATED) {
                okCount++;
            } else if (res.getStatusCode() == HttpStatus.PAYMENT_REQUIRED) {
                assertEquals("PAYMENT_FAILED", objectMapper.readTree(res.getBody()).get("error").asText());
                payFailCount++;
            } else {
                throw new AssertionError("Mã trạng thái bất ngờ: " + res.getStatusCode() + " - " + res.getBody());
            }
        }
        pool.shutdown();

        assertEquals(5, okCount);
        assertEquals(5, payFailCount);
        assertEquals(5, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
        assertShowtimeInvariant(showtime.getId(), initialSeats);
    }

    @Test
    void dongThoiHuyCungMotVe_chiMotLanThanhCong() throws Exception {
        Customer standard = createCustomer("concancel_" + System.nanoTime() + "@test.vn", "STANDARD");
        Showtime showtime = createShowtime(100_000L, 10);
        ResponseEntity<String> created = postBooking(standard.getId(), showtime.getId(), 3);
        long bookingId = objectMapper.readTree(created.getBody()).get("id").asLong();

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return rest.postForEntity("/api/bookings/" + bookingId + "/cancel", null, String.class);
            }));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        int okCount = 0;
        int invalidStateCount = 0;
        for (Future<ResponseEntity<String>> f : futures) {
            ResponseEntity<String> res = f.get(15, TimeUnit.SECONDS);
            if (res.getStatusCode() == HttpStatus.OK) {
                okCount++;
            } else if (res.getStatusCode() == HttpStatus.CONFLICT) {
                assertEquals("INVALID_STATE", objectMapper.readTree(res.getBody()).get("error").asText());
                invalidStateCount++;
            } else {
                throw new AssertionError("Mã trạng thái bất ngờ: " + res.getStatusCode());
            }
        }
        pool.shutdown();

        assertEquals(1, okCount);
        assertEquals(threads - 1, invalidStateCount);
        assertEquals(10, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());
    }

    private Callable<Integer> bookingTask(
            CountDownLatch ready, CountDownLatch start, Long customerId, Long showtimeId, int qty) {
        return () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            return postBooking(customerId, showtimeId, qty).getStatusCode().value();
        };
    }

    private int countStatus(List<Future<Integer>> futures, int targetStatus) throws Exception {
        int count = 0;
        for (Future<Integer> f : futures) {
            int code = f.get(15, TimeUnit.SECONDS);
            assertTrue(code == 201 || code == 409, "Mã trạng thái bất ngờ: " + code);
            if (code == targetStatus) {
                count++;
            }
        }
        return count;
    }

    private void assertShowtimeInvariant(Long showtimeId, int initialSeats) {
        int remaining = showtimeRepository.findById(showtimeId).orElseThrow().getAvailableSeats();
        Integer sold = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtimeId);
        Integer missingPaymentRef = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED' "
                        + "AND (payment_ref IS NULL OR TRIM(payment_ref) = '')",
                Integer.class, showtimeId);

        assertTrue(remaining >= 0, "available_seats không được âm");
        assertEquals(initialSeats, remaining + (sold == null ? 0 : sold));
        assertEquals(0, missingPaymentRef);
    }
}
