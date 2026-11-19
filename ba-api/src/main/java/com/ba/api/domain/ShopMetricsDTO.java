package com.ba.api.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 店铺经营指标（跨服务）：trade-service 从订单表聚合出的"近 N 天事实"，
 * 供 AI 经营分析当上下文喂给大模型。
 *
 * ⚠️ 只放聚合数字与商品名，刻意不含 orderId / 顾客 id / 手机号 ——
 * 这些既不是分析必需，又会顺着提示词泄露到第三方模型服务的日志里。
 */
@Data
@Schema(description = "店铺经营指标")
public class ShopMetricsDTO {

    @Schema(description = "统计区间起点")
    private String from;

    @Schema(description = "统计区间终点")
    private String to;

    @Schema(description = "成交订单数（已付款及以后状态，不含未付款/已取消）")
    private Integer orderCount;

    @Schema(description = "销售额（元），按订单实付 total_fee 汇总")
    private BigDecimal salesAmount;

    @Schema(description = "客单价（元）= 销售额 / 订单数")
    private BigDecimal avgOrderFee;

    @Schema(description = "售出商品件数合计")
    private Integer soldItems;

    @Schema(description = "待发货订单数（已付款未发货），衡量履约压力")
    private Integer pendingShipCount;

    @Schema(description = "未付款订单数（下单未支付），衡量流失")
    private Integer unpaidCount;

    @Schema(description = "已取消订单数")
    private Integer cancelledCount;

    @Schema(description = "用券订单数")
    private Integer voucherOrderCount;

    /**
     * 待补维度：applied_amount 存在 ba-voucher 库，跨库不能 join，trade 侧拿不到。
     * 本期留 null —— 分析提示词里明确标注"该维度暂缺"，不要让模型基于猜测的数字给建议。
     */
    @Schema(description = "券抵扣总额（元）；暂未实现，恒为 null")
    private BigDecimal voucherDiscountAmount;

    @Schema(description = "销量 Top 商品（最多 10 条）")
    private List<TopItem> topItems;

    /** 按销量排序的商品条目 */
    @Data
    @Schema(description = "商品销量条目")
    public static class TopItem {
        @Schema(description = "商品名快照")
        private String name;
        @Schema(description = "销量（件）")
        private Integer num;
        @Schema(description = "该商品销售额（元）")
        private BigDecimal amount;
    }
}
