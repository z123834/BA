package com.ba.api.dto;

import com.ba.common.enums.Status;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class ItemDTO {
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

    //秒杀链路字段（trade 消费者定价用；queryItemByIds 的 BeanUtils.copyList 按名自动带出）
    @Schema(description   = "限量价（元），null=非限时商品")
    private java.math.BigDecimal seckillPrice;

    @Schema(description   = "限量剩余库存")
    private Integer seckillStock;
}
