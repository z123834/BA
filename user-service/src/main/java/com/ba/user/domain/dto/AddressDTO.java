package com.ba.user.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 收货地址入参。新增与修改共用（修改时带 id）。
 *
 * ⚠️ 核心字段全部 @NotBlank：库里原本是 nullable，一旦放过半截地址，
 * 下单/发货时才发现缺省缺市，那时已经影响履约。校验放在入口最省事。
 */
@Data
@Schema(description = "收货地址参数")
public class AddressDTO {

    @Schema(description = "地址ID；新增时不传，修改时必传")
    private Long id;

    @NotBlank(message = "请选择所在省")
    @Size(max = 20, message = "省份名称过长")
    @Schema(description = "省", requiredMode = Schema.RequiredMode.REQUIRED)
    private String province;

    @NotBlank(message = "请选择所在城市")
    @Size(max = 20, message = "城市名称过长")
    @Schema(description = "市", requiredMode = Schema.RequiredMode.REQUIRED)
    private String city;

    @NotBlank(message = "请选择所在区/县")
    @Size(max = 20, message = "区县名称过长")
    @Schema(description = "县/区", requiredMode = Schema.RequiredMode.REQUIRED)
    private String town;

    @NotBlank(message = "请填写手机号")
    //只认大陆 11 位号段：地址上的号码要能打通，宽松校验等于没校验
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
    @Schema(description = "手机号", requiredMode = Schema.RequiredMode.REQUIRED)
    private String mobile;

    @NotBlank(message = "请填写详细地址")
    @Size(max = 255, message = "详细地址不能超过255字")
    @Schema(description = "详细地址", requiredMode = Schema.RequiredMode.REQUIRED)
    private String street;

    @NotBlank(message = "请填写联系人")
    @Size(max = 50, message = "联系人姓名过长")
    @Schema(description = "联系人", requiredMode = Schema.RequiredMode.REQUIRED)
    private String contact;

    @NotNull(message = "请指定是否为默认地址")
    @Schema(description = "是否默认地址：1-是，0-否", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer isDefault;

    @Size(max = 255, message = "备注不能超过255字")
    @Schema(description = "备注（门牌指引等）")
    private String notes;
}
