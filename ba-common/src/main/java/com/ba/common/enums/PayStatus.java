package com.ba.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 支付单状态。放 ba-common 与 {@link OrderStatus} 同层：
 * trade 侧将来做"订单已付但支付单异常"的对账查询会用到它。
 *
 * ⚠️ code 必须标 @EnumValue：否则 MyBatis 用 EnumTypeHandler 按枚举名存取，
 *    而 status 列是 tinyint —— 写入 'SUCCESS' 失败，读回 3 抛 No enum constant。
 *    （这个坑在 Status / OrderStatus 上已经踩了三次）
 *
 * ⚠️ getCode() 上的 @JsonValue 决定响应里输出数字而不是枚举名。
 *    项目约定：PO/DTO 内部用枚举保证类型安全，对前端一律吐数字（见 OrderVO/ItemVO）。
 *    少了这行，同一个字段会变成 "SUCCESS"，前端两套判断逻辑迟早出错。
 *
 * 刻意不定义 0（待提交）：本系统建支付单的同时就置为 WAIT_PAY，
 * 不存在"记录已落库但还没发起支付"的中间态。留着反而误导。
 */
public enum PayStatus {

    /** 已建支付单、等待用户完成付款 */
    WAIT_PAY(1, "待支付"),

    /** 超时或被主动取消；只有从 WAIT_PAY 才能进这个态 */
    CANCELLED(2, "支付超时或取消"),

    /** 扣款成功且订单已标记为已付 */
    SUCCESS(3, "支付成功");

    @EnumValue
    private final int code;
    private final String desc;

    PayStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    @JsonValue
    public int getCode() { return code; }

    public String getDesc() { return desc; }

    /**
     * 按库里的数字反查枚举。找不到返回 null 而不是抛异常 ——
     * 脏数据（历史遗留值/手工改库）不应该让整个查询链路 500。
     */
    public static PayStatus of(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayStatus s : values()) {
            if (s.code == code) {
                return s;
            }
        }
        return null;
    }
}

