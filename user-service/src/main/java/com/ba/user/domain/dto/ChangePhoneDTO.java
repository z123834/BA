package com.ba.user.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 更换手机号入参。
 */
@Data
@Schema(description = "更换手机号参数")
public class ChangePhoneDTO {

    @NotNull(message = "新手机号不能为空")
    @Schema(description = "新手机号", required = true)
    private String phone;

    @NotNull(message = "验证码不能为空")
    @Schema(description = "新手机号收到的验证码", required = true)
    private String code;
}
