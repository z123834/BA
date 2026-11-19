package com.ba.voucher.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class VoucherDTO {

    @NotNull(message = "标题不能为空")
    @Schema(description = "代金券标题")
    private String title;

    @Schema(description = "副标题")
    private String subTitle;

    @Schema(description = "使用规则")
    private String rules;

    @NotNull(message = "使用门槛不能为空")
    @DecimalMin(value = "0.00", message = "使用门槛不能为负数")
    @Schema(description = "使用门槛（元）；0 表示无门槛。平台券按本次下单总金额判断")
    private BigDecimal threshold;

    @NotNull(message = "抵扣金额不能为空")
    @DecimalMin(value = "0.01", message = "抵扣金额必须大于0")
    @Schema(description = "抵扣金额（元）")
    private BigDecimal actualValue;

    @NotNull(message = "使用范围不能为空")
    @Schema(description = "适用范围，ALL / CATEGORY / ITEM")
    private String scopeType;

    @NotNull(message = "适用分类或商品不能为空")
    @Schema(description = "适用的分类或商品 id 列表；scope_type=ALL 时存 []")
    private String scopeRef;

    @NotNull(message = "可用时间不能为空")
    @Min(value = 1, message = "可用时间类型只能是 1(固定日期) 或 2(领取后N天)")
    @Max(value = 2, message = "可用时间类型只能是 1(固定日期) 或 2(领取后N天)")
    @Schema(description = "1=FIXED(固定日期) 2=RELATIVE(领取后N天)")
    private Integer validType;

    @Schema(description = "开始日期")
    private LocalDateTime startTime;

    @Schema(description = "结束日期")
    private LocalDateTime endTime;

    @Schema(description = "有效天数（valid_type=2 时使用）")
    private Integer validDay;

    @NotNull(message = "库存不能为空")
    @Min(value = 1, message = "库存必须大于 0")
    @Schema(description = "库存")
    private Long stock;

}
