package com.ba.user.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 微信小程序登录入参。
 */
@Data
@Schema(description = "微信登录参数")
public class WxLoginDTO {

    @NotBlank(message = "微信登录凭证 code 不能为空")
    @Schema(description = "wx.login() 返回的一次性凭证", requiredMode = Schema.RequiredMode.REQUIRED)
    private String code;
}
