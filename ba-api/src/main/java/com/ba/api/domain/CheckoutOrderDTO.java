package com.ba.api.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 结算单（跨服务）：确认订单页里"一家店一单"的虚拟订单，下单前就存在。
 *
 * 两个场景共用这一个结构：
 *   1. trade 试算后给券服务判定可用券（金额/构成必须服务端算，前端传的一律不可信）
 *   2. 券服务锁券成功后回传抵扣额，trade 据此把 totalFee 减成应付金额
 */
@Data
@Schema(description = "结算单（跨服务）")
public class CheckoutOrderDTO {

    @Schema(description = "店铺id")
    private Long shopId;

    @Schema(description = "本单商品总额（元），服务端按商品快照算")
    private BigDecimal totalFee;

    @Schema(description = "本单包含的商品 id（ITEM 范围券判定用）")
    private List<Long> itemIds;

    @Schema(description = "本单包含的分类 id（CATEGORY 范围券判定用）")
    private List<Long> categoryIds;

    @Schema(description = "本单被券抵扣的金额（仅锁券回传时有值；试算时为 null）")
    private BigDecimal discountAmount;

    @Schema(description = "使用的持券记录 id（仅锁券回传时有值）")
    private Long userVoucherId;
}
