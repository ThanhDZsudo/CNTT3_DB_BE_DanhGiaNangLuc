-- F2. Số phim và số vé theo thể loại (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;

SELECT genre, COUNT(DISTINCT m.id) AS so_phim, COALESCE(SUM(b.quantity), 0) AS so_ve
FROM movies m
LEFT JOIN bookings b ON m.id = b.movie_id AND b.status = 'CONFIRMED'
GROUP BY genre
ORDER BY so_ve DESC, genre ASC;