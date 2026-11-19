package com.ba.voucher.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class VoucherVO {
    @Schema(description = "主键")
    private Long id;

    @Schema(description = "商铺id,空则为平台券")
    private Long shopId;

    @Schema(description = "代金券标题")
    private String title;

    @Schema(description = "副标题")
    private String subTitle;

    @Schema(description = "使用规则")
    private String rules;

    @Schema(description = "使用门槛（元）；0 表示无门槛")
    private BigDecimal threshold;

    @Schema(description = "抵扣金额（元）")
    private BigDecimal actualValue;

    @Schema(description = "适用范围，ALL / CATEGORY / ITEM")
    private String scopeType;

    @Schema(description = "适用范围描述", example = "全场通用 / 仅限数码分类 / 仅限iPhone 15")
    private String scopeDesc; // 额外字段：前端往往需要展示中文描述，而不是直接展示 JSON

    @Schema(description = "1=FIXED(固定日期) 2=RELATIVE(领取后N天)")
    private Integer validType;

    @Schema(description = "开始日期（validType=1时有值）")
    private LocalDateTime startTime;

    @Schema(description = "结束日期（validType=1时有值）")
    private LocalDateTime endTime;

    @Schema(description = "有效天数（validType=2时有值）")
    private Integer validDay;

    @Schema(description = "有效期展示文案", example = "2023-11-11 至 2023-11-12 / 领取后 7 天内有效")
    private String validTimeDesc; // 额外字段：把 start/end/validDay 组合成人类可读的字符串给前端直接展示

    @Schema(description = "库存")
    private Long stock;

    @Schema(description = "1,上架; 2,下架; 3,过期")
    private Integer status;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;
}
