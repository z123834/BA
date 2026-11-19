package com.ba.api.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 跨服务的店铺快照，供购物车/订单展示"这条商品属于哪家店"。
 *
 * 与 ShopPublicVO 的区别：这里只要名字。列表场景用不到 address/score/description，
 * 多带字段会让响应体无谓膨胀（购物车一页可能十几个店铺）。
 */
@Data
@Schema(description = "店铺快照（跨服务）")
public class ShopSnapshotDTO {

    @Schema(description = "店铺ID")
    private Long id;

    @Schema(description = "店铺名称")
    private String shopName;
}
