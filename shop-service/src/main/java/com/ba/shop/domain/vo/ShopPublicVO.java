package com.ba.shop.domain.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 顾客端店铺展示信息。
 *
 * 与 ShopVO 的区别：这里只放可公开展示的字段，刻意不含 phone / categoryId / status ——
 * 联系电话不该随列表接口外泄，营业状态也不应由顾客侧逻辑依赖。
 */
@Data
@Schema(description = "店铺公开信息")
public class ShopPublicVO {

    @Schema(description = "店铺ID")
    private Long id;

    @Schema(description = "店铺名称")
    private String shopName;

    @Schema(description = "店铺Logo访问地址")
    private String shopLogo;

    @Schema(description = "店铺简介")
    private String description;

    @Schema(description = "综合评分(满分5分)")
    private BigDecimal score;

    @Schema(description = "详细地址")
    private String address;
}
