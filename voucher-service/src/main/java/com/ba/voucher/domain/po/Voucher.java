package com.ba.voucher.domain.po;

import java.math.BigDecimal;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import java.io.Serializable;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * 
 * </p>
 *
 * @author zjw
 * @since 2026-11-15
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("voucher")
@Schema(description="Voucher对象")
public class Voucher implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "主键")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "商铺id,空则为平台券（跨店，抵扣额按订单金额比例分摊）")
    private Long shopId;

    @Schema(description = "代金券标题")
    private String title;

    @Schema(description = "副标题")
    private String subTitle;

    @Schema(description = "使用规则")
    private String rules;

    @Schema(description = "使用门槛（元）；0 表示无门槛。平台券按本次下单总金额判断")
    private BigDecimal threshold;

    @Schema(description = "抵扣金额（元）")
    private BigDecimal actualValue;

    @Schema(description = "适用范围，ALL / CATEGORY / ITEM")
    private String scopeType;

    @Schema(description = "适用的分类或商品 id 列表；scope_type=ALL 时存 []")
    private String scopeRef;

    @Schema(description = "1=FIXED(固定日期) 2=RELATIVE(领取后N天)")
    private Integer validType;

    @Schema(description = "开始日期")
    private LocalDateTime startTime;

    @Schema(description = "结束日期")
    private LocalDateTime endTime;

    @Schema(description = "有效天数（valid_type=2 时使用）")
    private Integer validDay;

    @Schema(description = "库存")
    private Long stock;

    @Schema(description = "1,上架; 2,下架; 3,过期")
    private Integer status;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;


}
