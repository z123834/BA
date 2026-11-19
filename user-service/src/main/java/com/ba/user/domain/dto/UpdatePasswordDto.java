package com.ba.user.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "修改密码表单实体")
public class UpdatePasswordDto {

    @NotNull(message = "密码不能为空")
    @Schema(description = "原密码", required = true)
    private String passwordOriginal;

    @NotNull(message = "密码不能为空")
    @Schema(description = "密码", required = true)
    private String password;

    @NotNull(message = "确认密码不能为空")
    @Schema(description = "确认密码", required = true)
    private String passwordConfirm;
}
