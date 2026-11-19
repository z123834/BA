package com.ba.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

@Schema(description = "订单明细表")
@Data
@Accessors(chain = true)
public class OrderDetailDTO {

    @Schema(description = "商品id")
    private Long itemId;

    @Schema(description = "商品数量")
    private Integer num;
}
