package com.ba.api.client;

import com.ba.api.config.DefaultFeignConfig;
import com.ba.api.domain.CheckoutOrderDTO;
import com.ba.api.domain.UserVoucherSnapshotDTO;
import com.ba.common.utils.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 券服务内部接口（交易域调用）。
 *
 * ⚠️ 不要加入网关白名单：锁券是花钱的操作，只允许 trade-service 经 Feign 调，
 *    身份靠 DefaultFeignConfig 透传的 authorization + user-info 头识别顾客。
 */
@FeignClient(value = "voucher-service", configuration = DefaultFeignConfig.class)
public interface VoucherClient {

    /**
     * 提交订单时锁定选中的券：校验该券对这批结算单确实可用，然后置为已锁定并返回抵扣结果。
     *
     * @param userVoucherId 持券记录 id（用户在结算页选的那张）
     * @param orders        服务端试算出的各店结算单（金额与构成不可来自前端）
     * @return 每单实际抵扣额（shopId + discountAmount + userVoucherId），调用方据此改 totalFee
     */
    @PostMapping("/user-voucher/inner/lock")
    Result<List<CheckoutOrderDTO>> lock(@RequestParam("userVoucherId") Long userVoucherId,
                                        @RequestBody List<CheckoutOrderDTO> orders);

    /**
     * 核销：支付成功后由 trade 调用，把锁定(2)的券置为已使用(3)，补 use_time。
     * ⚠️ 必须带 status=2 前置条件（幂等）：支付回调可能重试，无条件更新会把已退给用户的券(1)误标成已用。
     */
    @PutMapping("/user-voucher/inner/use")
    Result<Void> use(@RequestParam("userVoucherId") Long userVoucherId,
                     @RequestParam("orderId") Long orderId);

    /** 按持券 id 查快照（订单详情"优惠明细"用）。查不到返回 data=null，调用方判空 */
    @GetMapping("/user-voucher/inner/snapshot")
    Result<UserVoucherSnapshotDTO> snapshot(@RequestParam("userVoucherId") Long userVoucherId);
}
