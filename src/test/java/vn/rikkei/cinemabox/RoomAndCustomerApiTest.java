package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;

/**
 * Kiểm thử API phòng chiếu (Mục 4.1.4) và API khách hàng (Mục 4.2.4).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomAndCustomerApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RoomRepository roomRepository;

    @Test
    void roomById_thanhCongVaCoSuatChieu() throws Exception {
        mvc.perform(get("/api/rooms/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(4))
                .andExpect(jsonPath("$.name").value("Phòng IMAX"))
                .andExpect(jsonPath("$.totalSeats").value(150))
                .andExpect(jsonPath("$.showtimeCount").value(4))
                .andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    void roomById_phongChuaCoSuatChieuTraZero() throws Exception {
        Room emptyRoom = new Room();
        emptyRoom.setName("Phòng VIP Test");
        emptyRoom.setTotalSeats(40);
        Room saved = roomRepository.save(emptyRoom);

        mvc.perform(get("/api/rooms/" + saved.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(saved.getId()))
                .andExpect(jsonPath("$.name").value("Phòng VIP Test"))
                .andExpect(jsonPath("$.totalSeats").value(40))
                .andExpect(jsonPath("$.showtimeCount").value(0));
    }

    @Test
    void roomById_khongTonTaiTra404VaSaiKieuTra400() throws Exception {
        mvc.perform(get("/api/rooms/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/rooms/9999"))
                .andExpect(jsonPath("$.details").isArray());

        mvc.perform(get("/api/rooms/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void createCustomer_hopLeMacDinhStandardVaDocLaiDuoc() throws Exception {
        String body = """
                {
                  "fullName": "  Trần Thị Thu  ",
                  "email": "thu.tran@example.com"
                }
                """;

        String response = mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.fullName").value("Trần Thị Thu"))
                .andExpect(jsonPath("$.email").value("thu.tran@example.com"))
                .andExpect(jsonPath("$.phone").value(nullValue()))
                .andExpect(jsonPath("$.memberLevel").value("STANDARD"))
                .andExpect(jsonPath("$.createdAt").isString())
                .andReturn().getResponse().getContentAsString();

        long createdId = com.jayway.jsonpath.JsonPath.parse(response).read("$.id", Long.class);

        mvc.perform(get("/api/customers/" + createdId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdId))
                .andExpect(jsonPath("$.fullName").value("Trần Thị Thu"))
                .andExpect(jsonPath("$.memberLevel").value("STANDARD"));
    }

    @Test
    void createCustomer_hopLeVoiGoldVaPhoneVaBien80KyTu() throws Exception {
        String name80 = "A".repeat(80);
        String body = """
                {
                  "fullName": "  %s  ",
                  "email": "gold.user@example.com",
                  "phone": "0912345678",
                  "memberLevel": "GOLD"
                }
                """.formatted(name80);

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fullName").value(name80))
                .andExpect(jsonPath("$.phone").value("0912345678"))
                .andExpect(jsonPath("$.memberLevel").value("GOLD"));
    }

    @Test
    void createCustomer_duLieuSaiTra400ValidationFailed() throws Exception {
        // fullName chỉ còn 1 ký tự sau khi trim
        String shortTrimmedBody = """
                {
                  "fullName": "   A   ",
                  "email": "valid@example.com"
                }
                """;
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shortTrimmedBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[*].field", hasItem("fullName")));

        // Nhiều trường sai cùng lúc (kể cả memberLevel lạ)
        String allBadBody = """
                {
                  "fullName": "   ",
                  "email": "khong-hop-le",
                  "phone": "12345",
                  "memberLevel": "VIP"
                }
                """;
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(allBadBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details", hasSize(4)))
                .andExpect(jsonPath("$.details[*].field",
                        containsInAnyOrder("fullName", "email", "phone", "memberLevel")));
    }

    @Test
    void createCustomer_trungEmailTra409Conflict() throws Exception {
        String body = """
                {
                  "fullName": "Khách Trùng",
                  "email": "AN.NGUYEN@example.com"
                }
                """;
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void createCustomer_jsonHongTra400BadRequest() throws Exception {
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void getCustomerById_khongTonTaiTra404() throws Exception {
        mvc.perform(get("/api/customers/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(get("/api/customers/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void listCustomers_phanTrangSapXepEmailVaLoiThamSo() throws Exception {
        // Mặc định page=0, size=8, sắp xếp theo email tăng dần
        mvc.perform(get("/api/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(8))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content", hasSize(8)))
                .andExpect(jsonPath("$.content[0].email").value("an.nguyen@example.com"))
                .andExpect(jsonPath("$.content[7].email").value("lan.bui@example.com"));

        // Trang cuối (size=3 -> 3 trang, trang 2 có 2 phần tử)
        mvc.perform(get("/api/customers?page=2&size=3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(3))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].email").value("huy.dang@example.com"))
                .andExpect(jsonPath("$.content[1].email").value("lan.bui@example.com"));

        // Trang vượt quá tổng số trang
        mvc.perform(get("/api/customers?page=5&size=8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(1));

        // Biên size = 30 hợp lệ
        mvc.perform(get("/api/customers?page=0&size=30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size", is(30)));

        // Tham số sai -> 400 BAD_REQUEST
        String[] badQueries = {
                "/api/customers?page=-1",
                "/api/customers?size=0",
                "/api/customers?size=31",
                "/api/customers?page=abc",
                "/api/customers?size=xyz"
        };
        for (String url : badQueries) {
            mvc.perform(get(url))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
        }
    }
}
