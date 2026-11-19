package com.ba.shop.domain.vo;

import com.ba.common.enums.Status;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@Schema(description = "shopVO")
public class ShopVO {

    @Schema(description = "店铺ID")
    private Long id;

    @Schema(description = "店铺名称")
    private String shopName;

    @Schema(description = "店铺Logo图片地址")
    private String shopLogo;

    @Schema(description = "店铺分类ID(如餐饮、服饰等)")
    private Long categoryId;

    @Schema(description = "店铺联系电话")
    private String phone;

    @Schema(description = "详细地址")
    private String address;

    @Schema(description = "省份")
    private String province;

    @Schema(description = "城市")
    private String city;

    @Schema(description = "区/县")
    private String district;

    @Schema(description = "店铺简介")
    private String description;

    @Schema(description = "店铺状态：0-关店，1-营业中")
    private Status status;

    @Schema(description = "综合评分(满分5分)")
    private BigDecimal score;
}
