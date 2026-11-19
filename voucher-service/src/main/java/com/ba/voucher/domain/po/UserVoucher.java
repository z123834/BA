package com.ba.voucher.domain.po;

import java.math.BigDecimal;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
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
 * @since 2026-11-15
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("user_voucher")
@Schema(description="UserVoucher对象")
public class UserVoucher implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "主键")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "顾客id (wx_user.id)")
    private Long userId;

    @Schema(description = "券id")
    private Long voucherId;

    @Schema(description = "店铺id，NULL=平台券")
    private Long shopId;

    @Schema(description = "券标题")
    private String title;

    @Schema(description = "门槛")
    private BigDecimal threshold;

    @Schema(description = "抵扣金额")
    private BigDecimal actualValue;

    @Schema(description = "适用范围")
    private String scopeType;

    @Schema(description = "适用商品/分类")
    private String scopeRef;

    @Schema(description = "1未使用 2已锁定(下单未支付) 3已使用 4已过期")
    private Integer status;

    @Schema(description = "锁定/使用该券的订单id；核销后仍保留用于追溯")
    private Long lockOrderId;

    @Schema(description = "实际记账的那笔订单id（平台券为其中最大的一单）")
    private Long appliedOrderId;

    @Schema(description = "该单实际抵扣金额 = min(actual_value, 该单金额)")
    private BigDecimal appliedAmount;

    @Schema(description = "领取时间")
    private LocalDateTime receiveTime;

    @Schema(description = "失效时间。RELATIVE 型在领取时算出并固化，之后改模板不影响已发的券")
    private LocalDateTime expireTime;

    @Schema(description = "使用时间")
    private LocalDateTime useTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;


}
