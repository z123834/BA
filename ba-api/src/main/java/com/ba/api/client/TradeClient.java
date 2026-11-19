package com.ba.api.client;

import com.ba.api.config.DefaultFeignConfig;
import com.ba.api.domain.CheckoutOrderDTO;
import com.ba.api.domain.ShopMetricsDTO;
import com.ba.api.dto.OrderDetailDTO;
import com.ba.common.utils.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.BigDecimal;
import java.util.List;

/**
 * 订单服务内部接口（支付域调用）。
 *
 * ⚠️ 同服务名只能有一个 @FeignClient 接口 —— 要加方法就在这里加，别再建第二个 "trade-service" 客户端。
 * ⚠️ 这两个端点都要求顾客身份：pay-service 经 DefaultFeignConfig 透传 authorization + user-type 才能通过。
 */
@FeignClient(value = "trade-service", configuration = DefaultFeignConfig.class)
public interface TradeClient {

    /** 标记订单已支付（幂等：trade 侧带 status 前置条件） */
    @PutMapping("/order/{orderId}/paid")
    Result<Void> markOrderPaySuccess(@PathVariable("orderId") Long orderId);

    /** 核算应付总额；金额由服务端算，不采信前端 */
    @GetMapping("/order/inner/fee")
    Result<BigDecimal> sumFee(@RequestParam("orderIds") List<Long> orderIds);

    /**
     * 结算试算：按购物项现算"一店一单"的金额与构成（不落库），供券服务判定可用券。
     * ⚠️ 内部接口，不要加入网关白名单 —— 它暴露商品定价构成，归属靠透传的顾客身份校验。
     */
    @PostMapping("/order/inner/try-calculate")
    Result<List<CheckoutOrderDTO>> tryCalculate(@RequestBody List<OrderDetailDTO> details);

    /**
     * 店铺经营指标（近 N 天）：AI 分析的数据源。shopId 由调用方传入 ——
     * 因为本接口是"商家问自己的店"，调用方（shop-service）已从登录态反查出 shopId，
     * 这里不再二次推断身份；⚠️ 内部接口，不要加入网关白名单。
     */
    @GetMapping("/order/inner/shop-metrics")
    Result<ShopMetricsDTO> shopMetrics(@RequestParam("shopId") Long shopId,
                                       @RequestParam("days") Integer days);
}
