package com.ba.trade.domain.dto;

import com.ba.api.dto.OrderDetailDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "交易下单表单实体")
public class OrderFormDTO {
    @Schema(description ="收货地址id")
    private Long addressId;
    //paymentType 已删：只支持余额支付，支付方式的选择在 pay-service，不在下单表单里
    @Schema(description ="下单商品列表")
    private List<OrderDetailDTO> details;
    @Schema(description ="选中的持券记录 id（user_voucher.id），不用券就不传")
    private Long userVoucherId;
}
