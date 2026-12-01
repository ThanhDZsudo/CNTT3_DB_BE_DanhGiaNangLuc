package vn.rikkei.cinemabox.customer;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** DTO đầu vào tạo khách hàng mới. */
public record CreateCustomerRequest(
        @NotBlank(message = "Họ tên không được để trống")
        @Size(min = 2, max = 80, message = "Họ tên phải từ 2 đến 80 ký tự")
        String fullName,

        @NotBlank(message = "Email không được để trống")
        @Email(message = "Email không đúng định dạng")
        @Size(max = 150, message = "Email tối đa 150 ký tự")
        String email,

        @Pattern(regexp = "^0[0-9]{9}$", message = "Số điện thoại phải gồm 10 chữ số, bắt đầu bằng 0")
        String phone,

        @Pattern(regexp = "^(STANDARD|GOLD)$", message = "memberLevel chỉ nhận STANDARD hoặc GOLD")
        String memberLevel) {

    public CreateCustomerRequest {
        if (fullName != null) {
            fullName = fullName.strip();
            if (fullName.isEmpty()) {
                fullName = null;
            }
        }
        if (email != null && email.isBlank()) {
            email = null;
        }
    }
}
