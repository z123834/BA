package com.ba.item.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 新增/编辑商品的入参。
 * 故意不含 shopId、sales、status、deleted、createTime、updateTime：
 * 这些由服务端赋值，前端传了也不认，避免越权改归属或伪造销量。
 */
@Data
@Schema(description = "商品保存参数")
public class ItemSaveDTO {

    @Schema(description = "商品id：编辑时必填，新增时不传")
    private Long id;

    @NotBlank(message = "商品名称不能为空")
    @Size(max = 50, message = "商品名称不能超过50字")
    @Schema(description = "商品名称", required = true)
    private String name;

    @Size(max = 100, message = "副标题不能超过100字")
    @Schema(description = "副标题/卖点")
    private String subTitle;

    @NotNull(message = "请选择商品分类")
    @Schema(description = "分类ID", required = true)
    private Long categoryId;

    @NotBlank(message = "请上传商品主图")
    @Schema(description = "商品主图URL", required = true)
    private String mainImage;

    @Size(max = 6, message = "商品图片最多6张")
    @Schema(description = "商品图片集")
    private List<String> images;

    @NotBlank(message = "商品详情不能为空")
    @Schema(description = "商品详情（富文本）", required = true)
    private String detail;

    @NotNull(message = "价格不能为空")
    @DecimalMin(value = "0.01", message = "价格必须大于0")
    @Schema(description = "价格", required = true)
    private BigDecimal price;

    @NotNull(message = "库存不能为空")
    @Min(value = 0, message = "库存不能小于0")
    @Schema(description = "库存", required = true)
    private Integer stock;

    @NotBlank(message = "请选择计量单位")
    @Schema(description = "计量单位", required = true)
    private String unit;
}
