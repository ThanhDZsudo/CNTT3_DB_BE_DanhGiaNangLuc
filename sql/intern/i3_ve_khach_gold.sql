-- I3. Vé đã xác nhận của khách GOLD (xem đề). Viết MỘT câu SELECT bên dưới, kết thúc bằng dấu ;

SELECT c.customer_id, c.first_name, c.last_name, t.ticket_id, t.purchase_date
FROM customers c
JOIN tickets t ON c.customer_id = t.customer_id
WHERE c.membership_level = 'GOLD' AND t.status = 'CONFIRMED'
ORDER BY t.purchase_date DESC;