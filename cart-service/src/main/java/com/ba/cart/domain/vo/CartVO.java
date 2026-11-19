package com.ba.cart.domain.vo;

import com.ba.common.enums.Status;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 购物车行。除购物车自身字段外，合并了商品快照（名称/图/价/库存/上下架）。
 *
 * ⚠️ 刻意不含 userId 与 deleted：
 * 前者是内部主键，返回给前端没有任何用处，只多一层越权面；
 * 后者由 @TableLogic 在查询时已过滤，暴露出去只会让前端误以为要自己判。
 */
@Data
@Schema(description = "购物车行")
public class CartVO {

    @Schema(description = "购物车ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "商品ID")
    private Long itemId;


    @Schema(description = "店铺ID")
    private Long shopId;

    @Schema(description = "购买数量")
    private Integer quantity;

    @Schema(description = "是否勾选: 0-否, 1-是")
    private Status selected;

    @Schema(description = "加入时间")
    private LocalDateTime createTime;

    /* ---------------- 商品快照（来自 item-service） ---------------- */

    @Schema(description = "店铺名称；店铺服务不可用时为 null")
    private String shopName;

    @Schema(description = "商品名称；商品已被彻底删除时为 null")
    private String itemName;

    @Schema(description = "商品主图URL")
    private String itemImage;

    @Schema(description = "商品单价")
    private BigDecimal price;

    @Schema(description = "计量单位")
    private String unit;

    @Schema(description = "当前库存；商品已删除时为 null")
    private Integer stock;

    /**
     * 行状态。**独立编码，不复用 Status/OrderStatus**：1可购买 2已下架 3信息不可用。
     *
     * ⚠️ 三点必须知道：
     * 1) 与 itemStatus 类字段口径不同 —— 别处"上下架"是 0/1，这里是 2。前端要按字段名选映射表。
     * 2) 值 3 有两种成因且服务端无法区分：商品被彻底删除、或 item-service 调用失败降级
     *    （见 CartServiceImpl.loadSnapshots 返回空 Map 的路径）。
     *    所以文案不能写死"商品已失效"，否则网络抖动时用户会误删还想留的商品。
     * 3) 值为 3 时 itemName/itemImage/price/stock/subtotal 全为 null，渲染前必须判空。
     */
    @Schema(description = "行状态：1正常可购买 2已下架 3商品信息暂不可用(可能已删除或服务异常)")
    private Integer rowStatus;

    @Schema(description = "小计 = price × quantity；商品失效时为 null")
    private BigDecimal subtotal;

    @Schema(description = "小计展示文本")
    private String subtotalText;
}
