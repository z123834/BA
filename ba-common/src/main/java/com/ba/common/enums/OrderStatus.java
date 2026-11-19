package com.ba.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 订单状态。code 必须标 @EnumValue：否则 MyBatis 用 EnumTypeHandler 按枚举名存取，
 * 而 status 列是 tinyint —— 写入 'UNPAID' 会失败，读回 1 抛 No enum constant。
 * （与 Status/UserStatus 同款写法，这个坑已踩过两次）
 *
 * ⚠️ getCode() 的 @JsonValue 让响应输出 1~6 的数字。注意 OrderVO.status 本来就是 Integer，
 *    两者口径现在一致了 —— 之前 Order.status 若被直接序列化会变成字符串，属隐患。
 */
public enum OrderStatus {
    UNPAID(1, "未付款"),
    PAID_UNSHIPPED(2, "已付款,未发货"),
    SHIPPED_UNCONFIRMED(3, "已发货,未确认"),
    CONFIRMED(4, "确认收货,交易成功"),
    CANCELLED(5, "交易取消,订单关闭"),
    FINISHED(6, "交易结束,已评价");

    @EnumValue
    private final int code;
    private final String desc;
    OrderStatus(int code, String desc) { this.code = code; this.desc = desc; }

    @JsonValue
    public int getCode() { return code; }

    public String getDesc() { return desc; }

    /** 脏值返回 null，不让历史数据把查询链路打挂 */
    public static OrderStatus of(Integer code) {
        if (code == null) {
            return null;
        }
        for (OrderStatus s : values()) {
            if (s.code == code) {
                return s;
            }
        }
        return null;
    }
}
