package com.ba.pay.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 发起支付入参。
 *
 * ⚠️ 只传订单号，不传金额 —— 金额由 trade-service 核算（防篡改）。
 */
@Data
@Schema(description = "发起支付参数")
public class PayFormDTO {

    @NotEmpty(message = "请选择要支付的订单")
    @Schema(description = "业务订单号列表（下单接口返回的 orderIds）", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<Long> orderIds;
}
