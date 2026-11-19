package com.ba.pay.service;

import com.ba.pay.domain.po.PayOrder;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 * 支付订单 服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
public interface IPayOrderService extends IService<PayOrder> {

    /**
     * 发起支付：核算金额 -> 建支付单 -> 扣余额 -> 标记订单已付。
     * @return 支付单号
     */
    Long pay(List<Long> orderIds);

    /** 超时/取消：置状态并回补库存与购物车由调用方（trade）负责，这里只处理支付单本身 */
    boolean cancel(Long payOrderNo);
}
