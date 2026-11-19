package com.ba.trade.domain.vo;

import com.ba.common.enums.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单展示对象。字段类型与 Order PO 严格对齐 ——
 * ⚠️ 这里刻意不用 Integer 装 status：BeanUtil.copyProperties 把枚举拷进 Integer 时
 *    不报错也不给 null，而是填 Java 默认值 0（已实测），于是"未付款(1)"显示成 0，
 *    而 0 在 OrderStatus 里根本不存在，前端按状态判断会全线失效。
 *    totalFee 同理：BigDecimal 拷进 Integer 会截断小数（28.50 -> 28）。
 *
 * 输出仍是数字：OrderStatus 上有 @JsonValue，序列化后为 1~6。
 */
@Data
@Schema(description = "订单页面VO")
public class OrderVO {
    @Schema(description ="订单id")
    private Long id;

    @Schema(description ="订单总金额（元）")
    private BigDecimal totalFee;

    @Schema(description ="运费（元）")
    private BigDecimal postFee;

    //刻意不返回 userId：它是内部主键，前端拿不到任何用处，
    //却多暴露一层"这个订单属于哪个用户"的信息 —— 与 ShopPublicVO 不含 phone 同理。
    @Schema(description ="订单状态：1未付款 2已付款未发货 3已发货未确认 4交易成功 5交易取消/关闭 6已结束已评价")
    private OrderStatus status;

    @Schema(description ="创建时间")
    private LocalDateTime createTime;

    @Schema(description ="支付时间")
    private LocalDateTime payTime;

    @Schema(description ="发货时间")
    private LocalDateTime consignTime;

    @Schema(description ="交易完成时间")
    private LocalDateTime endTime;

    @Schema(description ="交易关闭时间")
    private LocalDateTime closeTime;

    @Schema(description ="评价时间")
    private LocalDateTime commentTime;

    /* ---------------- 列表摘要：一单多商品时展示首件 + 件数 ---------------- */

    @Schema(description ="首件商品名称快照")
    private String firstName;

    @Schema(description ="首件商品主图完整URL；商品已删除或服务不可用时为 null")
    private String firstImage;

    @Schema(description ="商品件数（明细行数），供前端显示“等 N 件”")
    private Integer itemCount;

    /* ---------------- 以下仅详情接口返回，列表接口为 null ---------------- */

    @Schema(description ="商品明细；列表接口不返回")
    private java.util.List<OrderDetailVO> details;

    @Schema(description ="收货信息快照；列表接口不返回")
    private OrderLogisticsVO logistics;

    @Schema(description ="优惠明细；未用券或券服务不可用时为 null，前端整行隐藏")
    private VoucherVO voucher;

    /**
     * 优惠明细。数据来自 voucher-service 的持券快照（跨库不能 join）。
     * ⚠️ totalFee 已经是抵扣后的应付额：展示"商品总额"要用 Σ(price×num)，
     *    "优惠 -¥x"直接用 appliedAmount，两者相加才等于 totalFee —— 别让前端再拿 totalFee 减一次。
     */
    @Data
    @Schema(description = "优惠明细")
    public static class VoucherVO {
        @Schema(description ="持券记录id")
        private Long userVoucherId;
        @Schema(description ="券标题（领取时快照），如\"满20减10\"")
        private String title;
        @Schema(description ="门槛（元），如 20")
        private BigDecimal threshold;
        @Schema(description ="面额（元），如 10")
        private BigDecimal actualValue;
        @Schema(description ="本单实际抵扣金额（元）= min(面额, 订单额)，锁券时固化")
        private BigDecimal appliedAmount;
    }

    /** 拆单后一店一单，本数组通常同属一家店；仍按明细逐条带店名，避免假设失效 */
    @Data
    @Schema(description = "订单商品明细")
    public static class OrderDetailVO {
        private Long id;
        private Long itemId;
        private Long shopId;
        @Schema(description ="店铺名称；店铺服务不可用时为 null")
        private String shopName;
        @Schema(description ="商品名称快照")
        private String name;
        @Schema(description ="副标题快照")
        private String subTitle;
        @Schema(description ="成交单价（元）快照")
        private BigDecimal price;
        @Schema(description ="计量单位快照")
        private String unit;
        @Schema(description ="购买数量")
        private Integer num;
        @Schema(description ="主图完整URL；商品已删除或商品服务不可用时为 null，前端显示占位图")
        private String image;
    }

    @Data
    @Schema(description = "收货信息")
    public static class OrderLogisticsVO {
        private String contact;
        private String mobile;
        private String province;
        private String city;
        private String town;
        private String street;
        @Schema(description ="物流单号，未发货为空")
        private String logisticsNumber;
        @Schema(description ="物流公司")
        private String logisticsCompany;
    }

    /**
     * 商家端订单列表条目。与顾客端 OrderVO 分开是刻意的：
     *   - 顾客关心"我的钱和券"（voucher、userId 语义）；商家只该看到自己店卖出去的单据；
     *   - 刻意不含 userId / userVoucherId / voucher —— 平台侧归属信息对商家无意义，
     *     少一个字段就少一分泄露面（与 ShopPublicVO 不含 phone 同理）。
     * 手机号/地址保留：发货必需，这是商家端的合法知情范围。
     */
    @Data
    @Schema(description = "商家端订单列表条目")
    public static class ShopOrderVO {
        @Schema(description ="订单id")
        private Long id;
        @Schema(description ="应付总额（元），已含券抵扣")
        private BigDecimal totalFee;
        @Schema(description ="运费（元）")
        private BigDecimal postFee;
        @Schema(description ="订单状态：1未付款 2已付款未发货 3已发货未确认 4交易成功 5交易取消 6已结束")
        private OrderStatus status;
        @Schema(description ="创建时间")
        private LocalDateTime createTime;
        @Schema(description ="支付时间")
        private LocalDateTime payTime;
        @Schema(description ="首件商品名称快照")
        private String firstName;
        @Schema(description ="首件商品主图完整URL；商品已删除或服务不可用时为 null")
        private String firstImage;
        @Schema(description ="商品件数（明细行数）")
        private Integer itemCount;
        @Schema(description ="本单中属于本店的商品明细（快照）")
        private java.util.List<OrderDetailVO> details;

        @Schema(description ="收货信息（发货用，手机号脱敏）")
        private ShopLogisticsVO logistics;

        @Schema(description ="物流单号，未发货为空；仅详情接口返回")
        private String logisticsNumber;

        @Schema(description ="物流公司；仅详情接口返回")
        private String logisticsCompany;

        @Schema(description ="优惠明细（标题/门槛/抵扣额）；商家承担券面成本所以可见。" +
                "未用券或券服务不可用时为 null —— 仅详情接口返回")
        private VoucherVO voucher;
    }

    /** 商家版收货信息：手机号脱敏。列表页不该整页泄露顾客手机号（与顾客端自己的单不同） */
    @Data
    @Schema(description = "收货信息（商家版，手机号脱敏）")
    public static class ShopLogisticsVO {
        private String contact;
        @Schema(description ="手机号，中间四位打码", example = "191****405")
        private String mobile;
        private String province;
        private String city;
        private String town;
        private String street;
    }
}
