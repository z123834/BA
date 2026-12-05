package com.ba.trade.service;

import com.ba.common.domain.PageQuery;
import com.ba.trade.domain.dto.OrderFormDTO;
import com.ba.common.enums.OrderStatus;
import com.ba.trade.domain.po.Order;
import com.ba.trade.domain.po.SeckillMsg;
import com.ba.trade.domain.vo.OrderVO;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
public interface IOrderService extends IService<Order> {

    /**
     * 创建订单：按店铺拆单，一店一单。
     * @return 生成的订单 id 列表（跨多店时多于一张）
     */
    List<Long> createOrder(OrderFormDTO orderFormDTO);

    void markOrderPaySuccess(Long orderId);

    /**
     * 核算若干订单的应付总额（支付前调用）。
     * ⚠️ 金额必须由服务端算：前端传来的 totalFee 一律不采信，否则可篡改价格。
     * 含不属于该顾客的订单时抛异常，避免用别人的金额发起扣款。
     */
    java.math.BigDecimal sumTotalFee(java.util.Collection<Long> orderIds);

    /**
     * 结算试算：按购物项（与 createOrder 同一份 details）现算出"一店一单"的虚拟结算单，
     * 不落库、不扣库存，供确认订单页判定可用券。金额/构成全部服务端读商品表算，前端传的一律不可信。
     */
    java.util.List<com.ba.api.domain.CheckoutOrderDTO> tryCalculate(java.util.List<com.ba.api.dto.OrderDetailDTO> details);

    /**
     * 当前顾客的订单分页列表（倒序）。
     * status 为 null 表示不限状态；传具体值时只查该状态，供"待付款/待发货"等 tab 使用。
     */
    com.ba.common.domain.PageResult<OrderVO> pageMyOrders(
            PageQuery query, OrderStatus status);

    /**
     * 订单详情：订单头 + 商品明细（含店名）+ 收货信息。
     *
     * ⚠️ 必须校验归属。order.id 虽是雪花不易枚举，但一旦从分享链接、日志或前端缓存泄露，
     *    无校验就能读到别人的收货人姓名、手机号和地址 —— 这是隐私泄露，不是理论风险。
     *    查不到与"不属于本人"返回同一个错误，不区分（避免探测订单是否存在）。
     */
    OrderVO detailOfMine(Long orderId);

    /**
     * 商家端：本店订单分页（倒序）。shopId 由登录态经 shop-service 反查，不接受前端指定。
     * status 为 null 表示不限状态；明细只含本店条目。
     */
    com.ba.common.domain.PageResult<OrderVO.ShopOrderVO> pageShopOrders(
            PageQuery query, OrderStatus status);

    /**
     * 商家端：本店订单详情。归属以 order_detail.shop_id 为权威（老单主表 shop_id 可能未回填）。
     * 收货手机号给完整值（发货必需）；不含顾客 userId / 他店明细。
     */
    OrderVO.ShopOrderVO detailOfShop(Long orderId);

    /**
     * 商家发货：2(已付款未发货) → 3(已发货)，并写物流单号/公司。
     * 店铺归属 + status 前置条件在同一条 UPDATE 里完成；重复调用返回"状态已变化"而不是静默吞掉。
     */
    void ship(Long orderId, String logisticsNumber, String logisticsCompany);

    /**
     * 顾客确认收货：3(已发货) → 4(交易成功)，补 endTime。只能确认自己的单。
     */
    void confirmReceive(Long orderId);

    /**
     * 店铺经营指标（近 days 天），供 AI 分析取数。shopId 由调用方从登录态反查后传入，
     * 本方法不猜身份 —— 与 checkoutSnapshot/tryCalculate 同一口径：谁调用谁证明归属。
     */
    com.ba.api.domain.ShopMetricsDTO shopMetrics(Long shopId, int days);

    Long createSeckillOrder(Long addressId, Long itemId);

    void SeckillOrder(SeckillMsg msg);
}
