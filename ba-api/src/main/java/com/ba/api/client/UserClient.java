package com.ba.api.client;

import com.ba.api.config.DefaultFeignConfig;
import com.ba.common.utils.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * 用户服务内部接口（账号 + 收货地址）。
 *
 * ⚠️ 同一个 value（服务名）只能有一个 @FeignClient 接口：
 *    Feign 按服务名注册 FeignClientSpecification bean，两个接口都写 "user-service"
 *    会在启动时报 "bean 'user-service.FeignClientSpecification' could not be registered"。
 *    要加新端点就在这个接口里加方法，不要再建第二个 user-service 客户端。
 */
@FeignClient(value = "user-service", configuration = DefaultFeignConfig.class)
public interface UserClient {

    /**
     * 按 id 取地址。返回体带 userId，由调用方校验归属 ——
     * 本接口不猜身份，避免"能查别人地址"的越权在下游被忽略。
     *
     * data 用 Map 承接：user-service 不依赖 ba-api，它返回的是自己的 Address PO；
     * 为一个返回值给 user-service 加新依赖不值得，调用方按字段名转成快照即可。
     */
    @GetMapping("/wx/address/inner/{id}")
    Result<Map<String, Object>> getAddressById(@PathVariable("id") Long id);

    /**
     * 扣顾客余额（模拟支付）。
     *
     * ⚠️ 返回 data=false 表示余额不足，调用方必须据此中止并回滚 ——
     * 不能只看 HTTP 成功就当扣款成功。
     */
    @PutMapping("/wx/balance/inner/deduct")
    Result<Boolean> deductBalance(@RequestParam("customerId") Long customerId,
                                  @RequestParam("amount") java.math.BigDecimal amount);

    /** 退回余额（订单取消/退款） */
    @PutMapping("/wx/balance/inner/refund")
    Result<Boolean> refundBalance(@RequestParam("customerId") Long customerId,
                                  @RequestParam("amount") java.math.BigDecimal amount);
}
