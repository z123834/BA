package com.ba.pay.domain.po;

import com.ba.common.enums.PayStatus;
import com.baomidou.mybatisplus.annotation.*;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付单。一张支付单可覆盖多张业务订单（下单按店铺拆单，但用户只付一次）。
 *
 * ⚠️ 与旧版 PO 的差异（旧字段与实际表结构已不符，会导致启动即失败）：
 * - bizOrderNo(Long) -> bizOrderNos(String 逗号串)：合并支付
 * - amount(Integer 分) -> BigDecimal(元)：与 order.total_fee / wx_user.balance 同口径
 * - 删掉 creater/updater/isDelete(Boolean)：表里已无这些列或类型已改
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("pay_order")
@Schema(description = "支付订单")
public class PayOrder implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 本地主键，雪花生成 */
    @Schema(description = "主键")
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 业务订单号列表，逗号分隔（如 "1001,1002"）。
     * ⚠️ 不要试图把它当数字解析；用 OrderNoUtils 拆分。
     */
    @TableField("biz_order_no")
    @Schema(description = "业务订单号列表（逗号分隔）")
    private String bizOrderNos;

    /**
     * 支付单号：本系统生成、传给支付渠道、回调时原样带回，是定位记录的幂等锚点。
     * ⚠️ 与 id 不同值 —— 刻意分开，将来换存储方案时对外编号不变。
     */
    @Schema(description = "支付单号")
    private Long payOrderNo;

    @Schema(description = "支付用户id (wx_user.id)")
    private Long bizUserId;

    @Schema(description = "支付金额（元）")
    private BigDecimal amount;

    @Schema(description = "支付状态：1待支付 2超时或取消 3支付成功")
    private PayStatus status;

    @Schema(description = "渠道返回业务码")
    private String resultCode;

    @Schema(description = "渠道返回提示信息")
    private String resultMsg;

    @Schema(description = "支付成功时间")
    private LocalDateTime paySuccessTime;

    @Schema(description = "支付超时时间")
    private LocalDateTime payOverTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "逻辑删除：0-未删除 1-已删除")
    @TableLogic
    private Integer isDelete;
}
