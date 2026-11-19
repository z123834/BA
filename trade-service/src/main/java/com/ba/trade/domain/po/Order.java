package com.ba.trade.domain.po;

import java.math.BigDecimal;

import com.ba.common.enums.OrderStatus;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import java.io.Serializable;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * 
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("`order`")
@Schema(description="Order对象")
public class Order implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "订单id")
    //ASSIGN_ID：表里该列没有 AUTO_INCREMENT，必须由 MP 生成雪花 id
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    @Schema(description = "订单总金额（元）")
    @TableField("total_fee")
    private BigDecimal totalFee;

    @Schema(description = "运费（元）")
    @TableField("post_fee")
    private BigDecimal postFee;

    /** 店铺归属。拆单保证一店一单，建单时必写；商家端按店查订单直接走这列（idx_shop_id），
     *  不再绕 order_detail 反查。历史单为 NULL，需要一次性回填（见 sql/ba-trade.sql 末尾注释） */
    @Schema(description = "店铺id")
    @TableField("shop_id")
    private Long shopId;

    @Schema(description = "顾客id (wx_user.id)")
    @TableField("user_id")
    private Long userId;

    /** 本单锁定的持券记录 id（user_voucher.id）。核销靠它定位，不跨库 join。需执行 DDL：
     *  ALTER TABLE `order` ADD COLUMN user_voucher_id bigint NULL COMMENT '使用的持券id' AFTER user_id; */
    @TableField("user_voucher_id")
    private Long userVoucherId;

    @Schema(description = "订单的状态，1、未付款 2、已付款,未发货 3、已发货,未确认 4、确认收货，交易成功 5、交易取消，订单关闭 6、交易结束，已评价")
    @TableField("status")
    private OrderStatus status;

    @Schema(description = "创建时间")
    @TableField("create_time")
    private LocalDateTime createTime;

    @Schema(description = "支付时间")
    @TableField("pay_time")
    private LocalDateTime payTime;

    @Schema(description = "发货时间")
    @TableField("consign_time")
    private LocalDateTime consignTime;

    @Schema(description = "交易完成时间")
    @TableField("end_time")
    private LocalDateTime endTime;

    @Schema(description = "交易关闭时间")
    @TableField("close_time")
    private LocalDateTime closeTime;

    @Schema(description = "评价时间")
    @TableField("comment_time")
    private LocalDateTime commentTime;

    @Schema(description = "更新时间")
    @TableField("update_time")
    private LocalDateTime updateTime;


}
