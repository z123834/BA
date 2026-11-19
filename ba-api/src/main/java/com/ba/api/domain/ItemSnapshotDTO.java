package com.ba.api.domain;

import com.ba.common.enums.Status;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 跨服务的商品快照，供购物车/订单等下游展示用。
 *
 * 放在 ba-api 而非 item-service 的 ItemBriefVO：cart-service 只依赖 ba-api，
 * 引用业务模块的 VO 会造成服务间硬耦合（item 改包名就会连累 cart）。
 *
 * ⚠️ 字段是"下游够用即可"的最小子集，刻意不含 detail 富文本与 images 图集 ——
 * 批量查购物车时传这些会让响应体膨胀几十倍。
 */
@Data
@Schema(description = "商品快照（跨服务）")
public class ItemSnapshotDTO {

    @Schema(description = "商品ID")
    private Long id;

    /**
     * 身份口径：本端点原为 CUSTOMER_ONLY（购物车/订单展示链路），但商家端的订单列表同样要按
     * itemId 批量取图 —— 商家 token 打过去会被拦成 code=9998、data=null，表现为"图片全空"的
     * 静默故障。快照字段（id/名称/价/图）本来就是顾客端公开可见的商品信息，放宽到 ANY；
     * 仍靠"内部路径 + 不入网关白名单"限制暴露面。
     */
    @Schema(description = "商品名称")
    private String name;

    @Schema(description = "主图访问URL")
    private String mainImage;

    @Schema(description = "单价")
    private BigDecimal price;

    @Schema(description = "计量单位")
    private String unit;

    @Schema(description = "库存")
    private Integer stock;

    @Schema(description = "状态：0-下架，1-上架")
    private Status status;
}
