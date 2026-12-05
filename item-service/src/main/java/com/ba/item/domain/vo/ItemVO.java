package com.ba.item.domain.vo;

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
public class ItemVO {

    @Schema(description =  "商品id")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description   = "店铺id")
    private String name;

    @Schema(description   = "副标题/卖点")
    private String subTitle;

    @Schema(description   = "预览图片")
    private String mainImage;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> images;   // ★ 数据库存的是JSON串，这里解析成数组更友好

    @Schema(description   = "商品详情（富文本HTML或Markdown）")
    private String detail;         // 富文本，只有详情需要

    @Schema(description   = "价格（元）")
    private BigDecimal price;

    @Schema(description   = "库存")
    private Integer stock;

    @Schema(description   = "单位")
    private String unit;

    @Schema(description   = "销量")
    private Integer sales;

    /**
     * ⚠️ 类型必须与 Item.status 一致用 Status 枚举：
     *    BeanUtil.copyProperties(Item -> ItemVO) 时，枚举拷进 Integer 会静默得到 0
     *    （已实测），商品上下架状态会全显示成"下架"且不报错。
     *    输出仍是数字 —— Status 上有 @JsonValue。
     */
    @Schema(description   = "状态：0-下架，1-上架")
    private Status status;

    @Schema(description   = "限时价（元），null=非限时商品")
    private BigDecimal seckillPrice;

    @Schema(description   = "限时剩余库存")
    private Integer seckillStock;
}
