package vn.rikkei.cinemabox.booking;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.rikkei.cinemabox.common.InvalidStateException;
import vn.rikkei.cinemabox.common.NotEnoughSeatsException;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

/**
 * Xử lý đặt vé và huỷ vé an toàn khi nhiều request chạy đồng thời:
 * - Khoá công bằng (fair ReentrantLock) theo từng showtimeId giúp các suất khác nhau chạy song song,
 *   tránh chiếm giữ hết connection pool khi cổng thanh toán mất 80 ms.
 * - Kết hợp khoá bi quan PESSIMISTIC_WRITE và transaction để đảm bảo hoàn tác khi thanh toán lỗi.
 */
@Service
public class BookingService {

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;
    private final TransactionTemplate transactionTemplate;
    private final ConcurrentHashMap<Long, ReentrantLock> showtimeLocks = new ConcurrentHashMap<>();

    public BookingService(
            BookingRepository bookingRepository,
            CustomerRepository customerRepository,
            ShowtimeRepository showtimeRepository,
            PaymentGateway paymentGateway,
            PlatformTransactionManager transactionManager) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public BookingResponse createBooking(CreateBookingRequest req) {
        if (!customerRepository.existsById(req.customerId())) {
            throw new ResourceNotFoundException("Không tìm thấy khách hàng id=" + req.customerId());
        }
        if (!showtimeRepository.existsById(req.showtimeId())) {
            throw new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + req.showtimeId());
        }

        ReentrantLock lock = showtimeLocks.computeIfAbsent(req.showtimeId(), id -> new ReentrantLock(true));
        lock.lock();
        try {
            return transactionTemplate.execute(status -> createBookingInTx(req));
        } finally {
            lock.unlock();
        }
    }

    private BookingResponse createBookingInTx(CreateBookingRequest req) {
        Customer customer = customerRepository.findById(req.customerId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + req.customerId()));
        Showtime showtime = showtimeRepository.findByIdForUpdate(req.showtimeId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy suất chiếu id=" + req.showtimeId()));

        if (showtime.getAvailableSeats() < req.quantity()) {
            throw new NotEnoughSeatsException(
                    "Suất chiếu id=" + req.showtimeId() + " chỉ còn " + showtime.getAvailableSeats() + " ghế");
        }

        long baseAmount = Math.multiplyExact(showtime.getPrice(), (long) req.quantity());
        long totalAmount = "GOLD".equals(customer.getMemberLevel())
                ? (baseAmount * 4L) / 5L
                : baseAmount;

        // Nếu thanh toán thất bại, PaymentFailedException (RuntimeException) làm transaction rollback hoàn toàn.
        String paymentRef = paymentGateway.charge(customer.getId(), totalAmount);

        showtime.setAvailableSeats(showtime.getAvailableSeats() - req.quantity());
        showtimeRepository.save(showtime);

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(req.quantity());
        booking.setTotalAmount(totalAmount);
        booking.setStatus("CONFIRMED");
        booking.setPaymentRef(paymentRef);

        Booking saved = bookingRepository.saveAndFlush(booking);
        return BookingResponse.from(saved);
    }

    public BookingResponse cancelBooking(Long id) {
        return transactionTemplate.execute(status -> {
            Booking booking = bookingRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));
            if (!"CONFIRMED".equals(booking.getStatus())) {
                throw new InvalidStateException(
                        "Vé id=" + id + " đang ở trạng thái " + booking.getStatus() + ", không thể huỷ");
            }

            Showtime showtime = showtimeRepository.findByIdForUpdate(booking.getShowtime().getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Không tìm thấy suất chiếu id=" + booking.getShowtime().getId()));

            showtime.setAvailableSeats(showtime.getAvailableSeats() + booking.getQuantity());
            booking.setStatus("CANCELLED");

            showtimeRepository.save(showtime);
            Booking saved = bookingRepository.saveAndFlush(booking);
            return BookingResponse.from(saved);
        });
    }
}
