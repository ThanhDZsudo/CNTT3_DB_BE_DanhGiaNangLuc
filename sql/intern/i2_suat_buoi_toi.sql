-- I2. Suất chiếu buổi tối còn ghế (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;

SELECT m.name AS movie_name, r.name AS room_name, s.start_time,
       (r.total_seats - COALESCE(SUM(b.quantity), 0)) AS available_seats
FROM showtimes s
JOIN movies m ON s.movie_id = m.id
JOIN rooms r ON s.room_id = r.id
LEFT JOIN bookings b ON s.id = b.showtime_id AND b.status = 'CONFIRMED'
WHERE s.start_time >= '2026-11-01 18:00:00' AND s.start_time <= '2026-11-30 23:59:59'
GROUP BY m.name, r.name, s.start_time, r.total_seats
ORDER BY s.start_time ASC, r.name ASC;
