-- F1. Lệnh CREATE TABLE employees (xem đề). Chỉ tạo bảng employees, không sửa bảng có sẵn.

CREATE TABLE employees (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    role VARCHAR(20) NOT NULL CHECK (role IN ('CASHIER', 'MANAGER', 'TECHNICIAN')),
    room_id BIGINT,
    salary BIGINT NOT NULL CHECK (salary >= 4000000),
    hired_at DATE NOT NULL DEFAULT CURRENT_DATE,
    CONSTRAINT fk_room FOREIGN KEY (room_id) REFERENCES rooms(id)
);

