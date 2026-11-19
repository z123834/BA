package com.ba.api.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 持券快照（跨服务）：订单详情展示"优惠明细"用的最小组合。
 *
 * ⚠️ 只给 title/threshold/actualValue/appliedAmount —— appliedAmount 是下单时固化的
 * 实际抵扣额，商家事后改券模板不影响历史账单；刻意不带 scopeRef 等判定字段，
 * 详情页不需要，少一个字段就少一分把内部结构泄露给前端的机会。
 */
@Data
@Schema(description = "持券快照（跨服务）")
public class UserVoucherSnapshotDTO {

    @Schema(description = "持券记录id (user_voucher.id)")
    private Long userVoucherId;

    @Schema(description = "券标题（领取时的快照）")
    private String title;

    @Schema(description = "使用门槛（元），如 满20")
    private BigDecimal threshold;

    @Schema(description = "券面额（元），如 减10")
    private BigDecimal actualValue;

    @Schema(description = "本单实际抵扣金额（元）= min(面额, 订单额)，锁券时固化")
    private BigDecimal appliedAmount;
}
