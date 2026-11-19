package com.ba.pay.controller;


import com.ba.common.utils.Result;
import com.ba.pay.domain.dto.PayFormDTO;
import com.ba.pay.service.IPayOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * <p>
 * 支付订单 前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
@Tag(name = "支付相关接口")
@RestController
@RequestMapping("/pay-orders")
@RequiredArgsConstructor
public class PayOrderController {

    private final IPayOrderService payOrderService;

    @Operation(summary = "发起支付", description = "只传订单号；金额由服务端核算。返回支付单号")
    @PostMapping("pay")
    public Result<Long> pay(@RequestBody @Validated PayFormDTO form) {
        return Result.success(payOrderService.pay(form.getOrderIds()));
    }
}
