package com.ba.pay.service.impl;

import cn.hutool.core.collection.CollUtil;
import com.ba.api.client.TradeClient;
import com.ba.api.client.UserClient;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.PayStatus;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import com.ba.pay.domain.po.PayOrder;
import com.ba.pay.mapper.PayOrderMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ba.pay.service.IPayOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * <p>
 * 支付订单 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayOrderServiceImpl extends ServiceImpl<PayOrderMapper, PayOrder> implements IPayOrderService {

    private final TradeClient tradeClient;

    private final UserClient userClient;

    /** 支付超时窗口：与订单超时取消保持一致，否则会出现"订单已关但支付单还活着" */
    private static final int PAY_TIMEOUT_MINUTES = 30;

    /**
     * 发起支付（本期为余额模拟支付）。
     *
     * ⚠️ 顺序刻意如此：
     * 1) 金额由 trade-service 核算 —— 绝不采信前端传来的数字
     * 2) 先落支付单再扣款 —— 扣款成功但本地没记录就无法对账/退款
     * 3) 扣款用条件 UPDATE，失败即抛出让整个事务回滚（支付单也撤掉）
     * 4) 最后逐个标记订单已付
     *
     * ⚠️ 接真实渠道时只需替换第 3 步（扣余额 -> 调起第三方 + 异步回调），其余不动。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long pay(List<Long> orderIds) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        if (CollUtil.isEmpty(orderIds)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        //1.服务端核算金额
        Result<BigDecimal> feeRes = tradeClient.sumFee(orderIds);
        BigDecimal amount = feeRes == null ? null : feeRes.getData();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            log.warn("应付金额异常, customerId={}, orderIds={}, res={}", customerId, orderIds, feeRes);
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        //2.建支付单：pay_order_no 是本系统生成的对外编号，不是数据库主键
        PayOrder payOrder = new PayOrder();
        payOrder.setBizOrderNos(joinOrderNos(orderIds));
        payOrder.setPayOrderNo(nextPayOrderNo());
        payOrder.setBizUserId(customerId);
        payOrder.setAmount(amount);
        payOrder.setStatus(PayStatus.WAIT_PAY);
        payOrder.setPayOverTime(LocalDateTime.now().plusMinutes(PAY_TIMEOUT_MINUTES));
        save(payOrder);

        //3.扣余额（模拟支付）
        Result<Boolean> deduct = userClient.deductBalance(customerId, amount);
        if (deduct == null || !Boolean.TRUE.equals(deduct.getData())) {
            log.warn("余额不足, customerId={}, amount={}", customerId, amount);
            //抛出后本方法的事务会回滚掉刚插入的支付单，不留"待支付却永远不会成功"的垃圾记录
            throw new CommonException(ExceptionEnum.BALANCE_NOT_ENOUGH);
        }

        //4.逐个标记订单已付
        for (Long orderId : orderIds) {
            tradeClient.markOrderPaySuccess(orderId);
        }

        lambdaUpdate()
                .eq(PayOrder::getId, payOrder.getId())
                .set(PayOrder::getStatus, PayStatus.SUCCESS)
                .set(PayOrder::getPaySuccessTime, LocalDateTime.now())
                .update();

        log.info("支付成功, payOrderNo={}, customerId={}, amount={}", payOrder.getPayOrderNo(), customerId, amount);
        return payOrder.getPayOrderNo();
    }

    @Override
    public boolean cancel(Long payOrderNo) {
        if (payOrderNo == null) {
            return false;
        }
        //带 status 前置条件：已成功的支付单不能被撤销，否则重复回调会把钱退两次
        return lambdaUpdate()
                .eq(PayOrder::getPayOrderNo, payOrderNo)
                .eq(PayOrder::getStatus, PayStatus.WAIT_PAY)
                .set(PayOrder::getStatus, PayStatus.CANCELLED)
                .update();
    }

    /** 订单号列表转逗号串；先去重再拼，避免同一单被算两次钱 */
    private String joinOrderNos(List<Long> orderIds) {
        return orderIds.stream().distinct()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }

    /**
     * 生成对外支付单号。
     * 用雪花而不是复用主键 id：将来换存储或分库时对外编号保持稳定。
     */
    private Long nextPayOrderNo() {
        return com.baomidou.mybatisplus.core.toolkit.IdWorker.getId();
    }
}
