package com.ba.item.domain.vo;

import com.ba.common.enums.Status;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ItemBriefVO {
    @Schema(description   = "商品id")
    private Long id;

    @Schema(description   = "商品名称")
    private String name;

    @Schema(description   = "副标题/卖点")
    private String subTitle;

    @Schema(description   = "分类ID")
    private Long categoryId;

    @Schema(description   = "商品主图URL")
    private String mainImage;

    @Schema(description   = "价格")
    private BigDecimal price;

    @Schema(description   = "累计销量")
    private Integer sales;

    @Schema(description   = "库存")
    private Integer stock;

    @Schema(description   = "状态：0-下架，1-上架")
    private Status status;

    //限时购字段：列表页要显示划线价与剩余量，缺了前端只能点进详情才知道是秒杀品
    @Schema(description   = "限时价（元），null=非限时商品")
    private BigDecimal seckillPrice;

    @Schema(description   = "限时剩余库存；null=非限时商品")
    private Integer seckillStock;

}
