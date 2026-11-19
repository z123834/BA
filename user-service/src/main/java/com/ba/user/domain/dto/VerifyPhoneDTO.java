package com.ba.user.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 验证原手机号入参。
 */
@Data
@Schema(description = "原手机号验证参数")
public class VerifyPhoneDTO {

    @NotNull(message = "手机号不能为空")
    @Schema(description = "当前账号绑定的手机号", required = true)
    private String phone;
}
