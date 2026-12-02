package com.backend.application.dto.request.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Quản trị viên đổi mật khẩu: mật khẩu mới chặt hơn quy tắc chung của khách hàng. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminChangePasswordRequest {

    @NotBlank(message = "Mật khẩu hiện tại không được để trống")
    private String oldPassword;

    @NotBlank(message = "Mật khẩu mới không được để trống")
    @Size(min = 8, max = 100, message = "Mật khẩu mới phải từ 8 đến 100 ký tự")
    @Pattern(regexp = "^(?=.*\\p{Ll})(?=.*\\p{Lu})(?=.*\\d).*$",
            message = "Mật khẩu mới phải có chữ thường, chữ hoa và chữ số")
    private String newPassword;

    public ChangePasswordRequest toChangePasswordRequest() {
        return new ChangePasswordRequest(oldPassword, newPassword);
    }
}
