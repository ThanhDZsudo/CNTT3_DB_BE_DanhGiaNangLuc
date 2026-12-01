package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Kiểm thử các tệp SQL trong sql/intern và sql/fresher trên H2 chế độ MySQL
 * (gồm dữ liệu mẫu và dữ liệu biên).
 */
class SqlQueriesTest {

    private static Connection openFreshH2MySqlDb() throws SQLException, IOException {
        String url = "jdbc:h2:mem:sql_verify_" + System.nanoTime() + ";MODE=MySQL";
        Connection conn = DriverManager.getConnection(url, "sa", "");
        executeScript(conn, Path.of("src/main/resources/schema.sql"));
        executeScript(conn, Path.of("src/main/resources/data.sql"));
        return conn;
    }

    private static void executeScript(Connection conn, Path path) throws IOException, SQLException {
        String sql = stripLineComments(Files.readString(path, StandardCharsets.UTF_8));
        try (Statement st = conn.createStatement()) {
            for (String stmt : sql.split(";")) {
                String trimmed = stmt.trim();
                if (!trimmed.isEmpty()) {
                    st.execute(trimmed);
                }
            }
        }
    }

    private static String loadSingleSqlStatement(Path path) throws IOException {
        String content = Files.readString(path, StandardCharsets.UTF_8);
        String withoutComments = stripLineComments(content).trim();
        assertTrue(withoutComments.endsWith(";"), "Tệp SQL phải kết thúc bằng dấu ; : " + path);
        String body = withoutComments.substring(0, withoutComments.length() - 1).trim();
        assertTrue(!body.contains(";"), "Tệp SQL chỉ được chứa đúng một câu lệnh: " + path);
        return body;
    }

    private static String stripLineComments(String sql) {
        StringBuilder sb = new StringBuilder();
        for (String line : sql.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("--")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static List<Map<String, Object>> queryRows(Connection conn, Path sqlFile) throws Exception {
        String sql = loadSingleSqlStatement(sqlFile);
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= cols; i++) {
                    row.put(meta.getColumnLabel(i).toLowerCase(), rs.getObject(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    private static List<String> columnLabels(Connection conn, Path sqlFile) throws Exception {
        String sql = loadSingleSqlStatement(sqlFile);
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            ResultSetMetaData meta = rs.getMetaData();
            List<String> labels = new ArrayList<>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                labels.add(meta.getColumnLabel(i).toLowerCase());
            }
            return labels;
        }
    }

    @Test
    void i1_phimThang11_dungCotVaBienNgay() throws Exception {
        try (Connection conn = openFreshH2MySqlDb()) {
            Path sqlFile = Path.of("sql/intern/i1_phim_thang_11.sql");
            assertEquals(List.of("title", "genre", "release_date"), columnLabels(conn, sqlFile));

            List<Map<String, Object>> rows = queryRows(conn, sqlFile);
            assertEquals(3, rows.size());
            assertEquals("Chú Mèo Phi Hành Gia", rows.get(0).get("title"));
            assertEquals("Biệt Đội Sấm Sét", rows.get(1).get("title"));
            assertEquals("Ngôi Nhà Trong Sương", rows.get(2).get("title"));

            try (Statement st = conn.createStatement()) {
                st.execute("INSERT INTO movies (title, genre, duration_min, age_rating, release_date) VALUES "
                        + "('Biên Đầu', 'ACTION', 100, 'P', '2026-11-01'), "
                        + "('Biên Cuối A', 'DRAMA', 100, 'P', '2026-11-30'), "
                        + "('Biên Cuối B', 'DRAMA', 100, 'P', '2026-11-30'), "
                        + "('Tháng 10 Cuối', 'ACTION', 100, 'P', '2026-10-31')");
            }
            List<Map<String, Object>> updated = queryRows(conn, sqlFile);
            assertEquals(6, updated.size());
            assertEquals("Biên Đầu", updated.get(0).get("title"));
            assertEquals("Biên Cuối A", updated.get(4).get("title"));
            assertEquals("Biên Cuối B", updated.get(5).get("title"));
        }
    }

    @Test
    void i2_suatBuoiToi_dungCotVaBienGio() throws Exception {
        try (Connection conn = openFreshH2MySqlDb()) {
            Path sqlFile = Path.of("sql/intern/i2_suat_buoi_toi.sql");
            assertEquals(List.of("title", "room_name", "start_time", "available_seats"),
                    columnLabels(conn, sqlFile));

            List<Map<String, Object>> rows = queryRows(conn, sqlFile);
            assertEquals(6, rows.size());
            assertEquals("Biệt Đội Sấm Sét", rows.get(0).get("title"));
            assertEquals("Phòng IMAX", rows.get(0).get("room_name"));
            assertEquals(35, ((Number) rows.get(0).get("available_seats")).intValue());

            try (Statement st = conn.createStatement()) {
                st.execute("INSERT INTO showtimes (movie_id, room_id, start_time, price, available_seats) VALUES "
                        + "(1, 2, '2026-12-07 18:00:00', 100000, 1), "
                        + "(1, 1, '2026-12-07 18:00:00', 100000, 5), "
                        + "(1, 3, '2026-12-07 17:59:59', 100000, 10), "
                        + "(1, 3, '2026-12-07 23:59:59', 100000, 2), "
                        + "(1, 4, '2026-12-07 20:00:00', 100000, 0)");
            }
            List<Map<String, Object>> updated = queryRows(conn, sqlFile);
            assertEquals(9, updated.size());
            // 18:00:00 Phòng 1 trước Phòng 2
            assertEquals("Phòng 1", updated.get(6).get("room_name"));
            assertEquals("Phòng 2", updated.get(7).get("room_name"));
            // 23:59:59 có mặt
            assertEquals("Phòng 3", updated.get(8).get("room_name"));
        }
    }

    @Test
    void i3_veKhachGold_dungCotVaSapXep() throws Exception {
        try (Connection conn = openFreshH2MySqlDb()) {
            Path sqlFile = Path.of("sql/intern/i3_ve_khach_gold.sql");
            assertEquals(List.of("booking_id", "full_name", "title", "total_amount"),
                    columnLabels(conn, sqlFile));

            List<Map<String, Object>> rows = queryRows(conn, sqlFile);
            assertEquals(6, rows.size());
            assertEquals(11L, ((Number) rows.get(0).get("booking_id")).longValue());
            assertEquals("Vũ Ngọc Hà", rows.get(0).get("full_name"));
            assertEquals(540000L, ((Number) rows.get(0).get("total_amount")).longValue());
            assertEquals(13L, ((Number) rows.get(5).get("booking_id")).longValue());
        }
    }

    @Test
    void f1_employees_dayDuRangBuoc() throws Exception {
        try (Connection conn = openFreshH2MySqlDb()) {
            Path sqlFile = Path.of("sql/fresher/f1_employees.sql");
            String ddl = loadSingleSqlStatement(sqlFile);
            try (Statement st = conn.createStatement()) {
                st.execute(ddl);
            }

            // Chèn hợp lệ không truyền id, hired_at, room_id = NULL
            try (Statement st = conn.createStatement()) {
                st.execute("INSERT INTO employees (full_name, email, role, room_id, salary) "
                        + "VALUES ('Nguyễn Văn A', 'a@cinema.vn', 'CASHIER', NULL, 4000000)");
                st.execute("INSERT INTO employees (full_name, email, role, room_id, salary) "
                        + "VALUES ('Trần Văn B', 'b@cinema.vn', 'MANAGER', 1, 8000000)");
                st.execute("INSERT INTO employees (full_name, email, role, room_id, salary) "
                        + "VALUES ('Lê Văn C', 'c@cinema.vn', 'TECHNICIAN', 4, 6500000)");
            }

            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT id, room_id, hired_at FROM employees ORDER BY id")) {
                assertTrue(rs.next());
                assertEquals(1L, rs.getLong("id"));
                assertEquals(null, rs.getObject("room_id"));
                Date hiredAt = rs.getDate("hired_at");
                assertNotNull(hiredAt);
                assertEquals(LocalDate.now(), hiredAt.toLocalDate());

                assertTrue(rs.next());
                assertEquals(2L, rs.getLong("id"));
                assertEquals(1L, ((Number) rs.getObject("room_id")).longValue());
            }

            // Chặn room_id không tồn tại (DB-F1b)
            assertThrows(SQLException.class, () -> {
                try (Statement st = conn.createStatement()) {
                    st.execute("INSERT INTO employees (full_name, email, role, room_id, salary) "
                            + "VALUES ('Sai Phòng', 'roomfail@cinema.vn', 'CASHIER', 9999, 5000000)");
                }
            });

            // Chặn role sai và salary < 4.000.000 (DB-F1c)
            assertThrows(SQLException.class, () -> {
                try (Statement st = conn.createStatement()) {
                    st.execute("INSERT INTO employees (full_name, email, role, room_id, salary) "
                            + "VALUES ('Sai Role', 'rolefail@cinema.vn', 'ADMIN', NULL, 5000000)");
                }
            });
            assertThrows(SQLException.class, () -> {
                try (Statement st = conn.createStatement()) {
                    st.execute("INSERT INTO employees (full_name, email, role, room_id, salary) "
                            + "VALUES ('Lương Thấp', 'low@cinema.vn', 'CASHIER', NULL, 3999999)");
                }
            });

            // Chặn email trùng (DB-F1d)
            assertThrows(SQLException.class, () -> {
                try (Statement st = conn.createStatement()) {
                    st.execute("INSERT INTO employees (full_name, email, role, room_id, salary) "
                            + "VALUES ('Trùng Email', 'a@cinema.vn', 'CASHIER', NULL, 5000000)");
                }
            });

            // Chặn NULL ở các cột bắt buộc (DB-F1e)
            String[] nullSqls = {
                    "INSERT INTO employees (full_name, email, role, salary) VALUES (NULL, 'n1@c.vn', 'CASHIER', 5000000)",
                    "INSERT INTO employees (full_name, email, role, salary) VALUES ('N2', NULL, 'CASHIER', 5000000)",
                    "INSERT INTO employees (full_name, email, role, salary) VALUES ('N3', 'n3@c.vn', NULL, 5000000)",
                    "INSERT INTO employees (full_name, email, role, salary) VALUES ('N4', 'n4@c.vn', 'CASHIER', NULL)",
                    "INSERT INTO employees (full_name, email, role, salary, hired_at) VALUES ('N5', 'n5@c.vn', 'CASHIER', 5000000, NULL)"
            };
            for (String bad : nullSqls) {
                assertThrows(SQLException.class, () -> {
                    try (Statement st = conn.createStatement()) {
                        st.execute(bad);
                    }
                }, "Phải chặn NULL: " + bad);
            }

            // Kiểm tra độ dài tối đa
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO employees (full_name, email, role, salary) VALUES (?, ?, 'CASHIER', 5000000)")) {
                ps.setString(1, "a".repeat(101));
                ps.setString(2, "len1@c.vn");
                assertThrows(SQLException.class, ps::executeUpdate);

                ps.setString(1, "Valid Name");
                ps.setString(2, "a".repeat(145) + "@c.vn"); // 150 OK
                assertEquals(1, ps.executeUpdate());

                ps.setString(1, "Valid Name");
                ps.setString(2, "a".repeat(146) + "@c.vn"); // 151 FAIL
                assertThrows(SQLException.class, ps::executeUpdate);
            }
        }
    }

    @Test
    void f2_veTheoTheLoai_dungSoPhimVaSoVeKeCaChuaBanDuoc() throws Exception {
        try (Connection conn = openFreshH2MySqlDb()) {
            Path sqlFile = Path.of("sql/fresher/f2_ve_theo_the_loai.sql");
            assertEquals(List.of("genre", "so_phim", "so_ve"), columnLabels(conn, sqlFile));

            List<Map<String, Object>> rows = queryRows(conn, sqlFile);
            assertEquals(5, rows.size());

            assertEquals("ACTION", rows.get(0).get("genre"));
            assertEquals(4L, ((Number) rows.get(0).get("so_phim")).longValue());
            assertEquals(23L, ((Number) rows.get(0).get("so_ve")).longValue());

            assertEquals("DRAMA", rows.get(1).get("genre"));
            assertEquals(2L, ((Number) rows.get(1).get("so_phim")).longValue());
            assertEquals(5L, ((Number) rows.get(1).get("so_ve")).longValue());

            // ANIMATION và HORROR cùng so_ve = 2 -> sắp xếp theo genre tăng dần
            assertEquals("ANIMATION", rows.get(2).get("genre"));
            assertEquals(2L, ((Number) rows.get(2).get("so_phim")).longValue());
            assertEquals(2L, ((Number) rows.get(2).get("so_ve")).longValue());

            assertEquals("HORROR", rows.get(3).get("genre"));
            assertEquals(1L, ((Number) rows.get(3).get("so_phim")).longValue());
            assertEquals(2L, ((Number) rows.get(3).get("so_ve")).longValue());

            assertEquals("COMEDY", rows.get(4).get("genre"));
            assertEquals(1L, ((Number) rows.get(4).get("so_phim")).longValue());
            assertEquals(1L, ((Number) rows.get(4).get("so_ve")).longValue());

            // Thêm thể loại chưa bán được vé nào (hoặc chỉ có suất chiếu chưa có vé)
            try (Statement st = conn.createStatement()) {
                st.execute("INSERT INTO movies (title, genre, duration_min, age_rating, release_date) "
                        + "VALUES ('Phim Tài Liệu', 'DOCUMENTARY', 90, 'P', '2026-12-01')");
            }
            List<Map<String, Object>> updated = queryRows(conn, sqlFile);
            assertEquals(6, updated.size());
            assertEquals("DOCUMENTARY", updated.get(5).get("genre"));
            assertEquals(1L, ((Number) updated.get(5).get("so_phim")).longValue());
            assertEquals(0L, ((Number) updated.get(5).get("so_ve")).longValue());
        }
    }

    @Test
    void f3_khachMuaNhieu_dungHavingVaSapXep() throws Exception {
        try (Connection conn = openFreshH2MySqlDb()) {
            Path sqlFile = Path.of("sql/fresher/f3_khach_mua_nhieu.sql");
            assertEquals(List.of("full_name", "email", "tong_ve"), columnLabels(conn, sqlFile));

            List<Map<String, Object>> rows = queryRows(conn, sqlFile);
            assertEquals(3, rows.size());

            assertEquals("binh.tran@example.com", rows.get(0).get("email"));
            assertEquals(8L, ((Number) rows.get(0).get("tong_ve")).longValue());

            // Cùng tong_ve = 6: duc.hoang trước ha.vu
            assertEquals("duc.hoang@example.com", rows.get(1).get("email"));
            assertEquals(6L, ((Number) rows.get(1).get("tong_ve")).longValue());

            assertEquals("ha.vu@example.com", rows.get(2).get("email"));
            assertEquals(6L, ((Number) rows.get(2).get("tong_ve")).longValue());
        }
    }
}
