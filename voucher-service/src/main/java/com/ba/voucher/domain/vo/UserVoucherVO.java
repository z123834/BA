package com.ba.voucher.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户持券 VO（"我的优惠券"列表）。
 *
 * 与 VoucherVO 分开是刻意的：那个描述"券模板"（有没有库存、上没上架），
 * 这个描述"我手里这张券"（何时领的、哪天过期、用没用）——
 * 字段来自领取瞬间的快照，商家之后改模板不影响这里。
 */
@Data
@Schema(description = "用户优惠券")
public class UserVoucherVO {

    @Schema(description = "持券记录id (user_voucher.id)")
    private Long id;

    @Schema(description = "券模板id (voucher.id)，退券/核销定位用")
    private Long voucherId;

    @Schema(description = "店铺id，NULL=平台券")
    private Long shopId;

    @Schema(description = "券标题（快照）")
    private String title;

    @Schema(description = "使用门槛（元）；0 表示无门槛")
    private BigDecimal threshold;

    @Schema(description = "抵扣金额（元）")
    private BigDecimal actualValue;

    @Schema(description = "适用范围：ALL / CATEGORY / ITEM")
    private String scopeType;

    @Schema(description = "适用范围文案，前端直接展示",
            example = "适用于全部商品 / 适用于奶茶、咖啡分类 / 适用于部分商品")
    private String scopeDesc;

    @Schema(description = "scopeType=CATEGORY 时的分类名列表；其它类型为 null")
    private java.util.List<String> categoryNames;

    @Schema(description = "scopeType=ITEM 时的商品名列表；其它类型为 null")
    private java.util.List<String> itemNames;

    @Schema(description = "1未使用 2已锁定(下单未支付) 3已使用 4已过期")
    private Integer status;

    @Schema(description = "领取时间")
    private LocalDateTime receiveTime;

    @Schema(description = "失效时间（领取时算好并固化）")
    private LocalDateTime expireTime;

    @Schema(description = "使用时间（status=3 时才有值）")
    private LocalDateTime useTime;

    @Schema(description = "有效期文案，前端直接展示",
            example = "2026-11-01 10:00 至 2026-11-30 23:59 / 有效期至 2026-11-23 16:00")
    private String validTimeDesc;

    // ↓↓↓ 仅"查询可用优惠券"（结算页）填充；我的券列表里为 null ↓↓↓

    @Schema(description = "本券抵扣记在哪一店（平台券=满足条件的最大金额店）。仅结算页接口返回")
    private Long appliedShopId;

    @Schema(description = "该单可抵扣金额 = min(面额, 目标单金额)。null=不可用或未计算。仅结算页接口返回")
    private BigDecimal discountAmount;

    @Schema(description = "不可用原因；null=可用。例如\"再买 5 元可使用\"",
            example = "本单没有适用分类的商品")
    private String disabledReason;
}
