package com.ba.voucher.service;

import com.ba.api.domain.CheckoutOrderDTO;
import com.ba.api.domain.UserVoucherSnapshotDTO;
import com.ba.api.dto.OrderDetailDTO;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.voucher.domain.po.UserVoucher;
import com.ba.voucher.domain.vo.UserVoucherVO;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-15
 */
public interface IUserVoucherService extends IService<UserVoucher> {

    Void receive(Long id);

    /**
     * 我的优惠券列表。status 可选（null=全部，1=未使用，3=已使用…），
     * 未使用的排前面并按过期时间升序（快过期的先提醒用户用）。
     */
    PageResult<UserVoucherVO> listMine(Integer status, PageQuery query);

    /**
     * 确认订单页"可用优惠券"：按购物项试算判定每张券可用性并算好抵扣额（不落库、不锁券）。
     * 排序：可用在前、抵扣大的在前；不可用的带 disabledReason 一并返回（前端置灰展示，别自己过滤）。
     */
    List<UserVoucherVO> getAvailable(List<OrderDetailDTO> details);

    /**
     * 提交订单时锁券（trade 经 Feign 调）：校验该券对这批结算单可用，status 1→2 原子锁定，
     * 回传每单抵扣额供 trade 改 totalFee。锁不上直接抛异常 → 整单失败。
     */
    List<CheckoutOrderDTO> lock(Long userVoucherId, List<CheckoutOrderDTO> orders);

    /** 核销：支付成功后把锁定(2)的券置为已使用(3)，补 use_time/lock_order_id。幂等 */
    void use(Long userVoucherId, Long orderId);

    /** 持券快照（订单详情"优惠明细"用）。查不到返回 null，由调用方判空 */
    UserVoucherSnapshotDTO snapshot(Long userVoucherId);
}
