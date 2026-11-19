package com.ba.item.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

@Schema(description = "订单明细条目")
@Data
@Accessors(chain = true)
public class OrderDetailDTO {
    private Long itemId;

    private Integer num;
}
