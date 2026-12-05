package com.ba.item.domain.po;

import com.ba.common.enums.Status;
import com.baomidou.mybatisplus.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.io.Serializable;
import java.util.List;

import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * 商品表
 * </p>
 *
 * @author zjw
 * @since 2026-11-03
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName(value = "item", autoResultMap = true)
@Schema(description="商品表")
public class Item implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description =  "商品id")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description   = "店铺id")
    private Long shopId;

    @Schema(description   = "商品名称")
    private String name;

    @Schema(description   = "副标题/卖点")
    private String subTitle;

    @Schema(description   = "分类ID")
    private Long categoryId;

    @Schema(description   = "商品主图URL")
    private String mainImage;

    @TableField(typeHandler = JacksonTypeHandler.class)
    @Schema(description   = "商品图片集（JSON数组）")
    private List<String> images;

    @Schema(description   = "商品详情（富文本HTML或Markdown）")
    private String detail;

    @Schema(description   = "价格")
    private BigDecimal price;

    @Schema(description   = "库存")
    private Integer stock;

    @Schema(description   = "累计销量")
    private Integer sales;

    @Schema(description   = "计量单位")
    private String unit;

    @Schema(description   = "状态：0-下架，1-上架")
    private Status status;

    @Schema(description   = "限时价格")
    private BigDecimal seckillPrice;

    @Schema(description   = "限时库存")
    private Integer seckillStock;

    @Schema(description   = "创建时间")
    private LocalDateTime createTime;

    @Schema(description   = "更新时间")
    private LocalDateTime updateTime;

    @TableLogic
    @Schema(description   = "逻辑删除：0-未删除，1-已删除")
    private Integer deleted;

}
