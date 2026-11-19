package com.ba.cart.domain.po;

import com.ba.common.enums.Status;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import java.time.LocalDateTime;
import java.io.Serializable;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * 购物车表
 * </p>
 *
 * @author zjw
 * @since 2026-11-10
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("cart")
@Schema(description="购物车表")
public class Cart implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "购物车ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "用户ID")
    private Long userId;

    @Schema(description = "商品ID (关联你商品表的id)")
    private Long itemId;

    @Schema(description = "店铺ID (冗余字段，结算时按店铺分组用)")
    private Long shopId;

    @Schema(description = "购买数量")
    private Integer quantity;

    @Schema(description = "是否勾选: 0-否, 1-是")
    private Status selected;

    @Schema(description = "加入时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "逻辑删除: 0-未删除, 1-已删除")
    @TableLogic
    private Integer deleted;


}
