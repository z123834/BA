package com.ba.user.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 顾客资料更新入参。
 *
 * ⚠️ null = 不修改该字段（与 ShopDTO 的局部更新语义一致）：改昵称不必带上头像。
 * 刻意不加 @NotBlank —— 那会让"只改一项"变成不可能。空串在 service 层拒绝。
 */
@Data
@Schema(description = "顾客资料更新参数")
public class WxUserUpdateDTO {

    @Schema(description = "昵称；不传表示不修改")
    private String nickname;

    @Schema(description = "头像完整URL（上传接口返回值）；不传表示不修改")
    private String icon;
}
