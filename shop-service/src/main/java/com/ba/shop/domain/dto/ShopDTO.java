package com.ba.shop.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "店铺信息参数")
public class ShopDTO {

    @Size(max = 50, message = "店铺名称不能超过50字")
    @Schema(description = "店铺名称")
    private String shopName;

    @Schema(description = "店铺Logo图片地址（上传接口返回的URL）")
    private String shopLogo;

    @Schema(description = "店铺分类ID(如餐饮、服饰等)")
    private Long categoryId;

    @Size(max = 20, message = "联系电话过长")
    @Schema(description = "店铺联系电话")
    private String phone;

    @Size(max = 255, message = "详细地址不能超过255字")
    @Schema(description = "详细地址")
    private String address;

    @Size(max = 30, message = "省份名称过长")
    @Schema(description = "省份")
    private String province;

    @Size(max = 30, message = "城市名称过长")
    @Schema(description = "城市")
    private String city;

    @Size(max = 30, message = "区县名称过长")
    @Schema(description = "区/县")
    private String district;

    @Size(max = 500, message = "店铺简介不能超过500字")
    @Schema(description = "店铺简介")
    private String description;

}
