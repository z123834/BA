package com.ba.voucher.controller;


import com.ba.api.domain.CheckoutOrderDTO;
import com.ba.api.domain.UserVoucherSnapshotDTO;
import com.ba.api.dto.OrderDetailDTO;
import com.ba.common.annotation.RequireIdentity;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.utils.Result;
import com.ba.voucher.domain.po.UserVoucher;
import com.ba.voucher.domain.vo.UserVoucherVO;
import com.ba.voucher.service.IUserVoucherService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.ba.common.enums.AccessKind.CUSTOMER_ONLY;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-15
 */
@RestController
@RequestMapping("/user-voucher")
@RequiredArgsConstructor
public class UserVoucherController {

    private final IUserVoucherService userVoucherService;

    @RequireIdentity(CUSTOMER_ONLY)
    @Operation(summary = "领取优惠券")
    @PostMapping("receive/{id}")
    public Result receive(@PathVariable Long id) {
        return Result.success(userVoucherService.receive(id));
    }

    @RequireIdentity(CUSTOMER_ONLY)
    @Operation(summary = "我的优惠券列表",
            description = "status 可选：不传=全部，1=未使用，3=已使用；未使用的排前面并按过期时间升序。" +
                    "scopeDesc/validTimeDesc 为后端拼好的展示文案，categoryNames/itemNames 供展开明细用")
    @GetMapping("list")
    public Result<PageResult<UserVoucherVO>> list(@RequestParam(value = "status", required = false) Integer status,
                                                  PageQuery query) {
        return Result.success(userVoucherService.listMine(status, query));
    }

    @RequireIdentity(CUSTOMER_ONLY)
    @Operation(summary = "查询可用优惠券",
            description = "确认订单页用。details 与下单接口同一份购物项（[{itemId,num}]），金额由服务端试算；" +
                    "返回全部持券，可用的带 discountAmount/appliedShopId 且排前面，不可用的带 disabledReason 供置灰")
    @PostMapping("available")
    public Result<List<UserVoucherVO>> getAvailable(@RequestBody List<OrderDetailDTO> details) {
        return Result.success(userVoucherService.getAvailable(details));
    }

    /**
     * 锁券端点：只允许 trade-service 经 Feign 调用（路径含 inner、不配白名单）。
     * ⚠️ 绝不能加入 ba-exclude.yaml —— 这是改券状态的花钱操作；
     * 身份靠 DefaultFeignConfig 透传的 user-info/user-type 头识别顾客。
     */
    @RequireIdentity(CUSTOMER_ONLY)
    @Operation(summary = "锁定优惠券（内部）", description = "提交订单时由 trade 调用；校验+原子锁定+回传每单抵扣额。不要加入网关白名单")
    @PostMapping("inner/lock")
    public Result<List<CheckoutOrderDTO>> lock(@RequestParam("userVoucherId") Long userVoucherId,
                                               @RequestBody List<CheckoutOrderDTO> orders) {
        return Result.success(userVoucherService.lock(userVoucherId, orders));
    }

    @RequireIdentity(CUSTOMER_ONLY)
    @Operation(summary = "核销优惠券（内部）", description = "支付成功后由 trade 调用；幂等，重复回调只生效一次。不要加入网关白名单")
    @PutMapping("inner/use")
    public Result<Void> use(@RequestParam("userVoucherId") Long userVoucherId,
                            @RequestParam("orderId") Long orderId) {
        userVoucherService.use(userVoucherId, orderId);
        return Result.success();
    }

    @RequireIdentity(CUSTOMER_ONLY)
    @Operation(summary = "持券快照（内部）", description = "订单详情展示优惠明细用；查不到返回 data=null。不要加入网关白名单")
    @GetMapping("inner/snapshot")
    public Result<UserVoucherSnapshotDTO> snapshot(@RequestParam("userVoucherId") Long userVoucherId) {
        return Result.success(userVoucherService.snapshot(userVoucherId));
    }
}
