package com.ba.cart.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;


@Data
public class CartDTO {

    @Schema(description = "商品ID (关联你商品表的id)")
    private Long itemId;

    @Schema(description = "店铺ID (冗余字段，结算时按店铺分组用)")
    private Long shopId;

    @Schema(description = "购买数量")
    private Integer quantity;

}
