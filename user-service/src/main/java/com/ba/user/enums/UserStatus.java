package com.ba.user.enums;

import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;


public enum UserStatus {
    FROZEN(0, "禁止使用"),
    NORMAL(1, "已激活"),
    ;
    @EnumValue
    int value;
    String desc;

    UserStatus(Integer value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * @JsonValue 让响应输出 0/1 而不是 "NORMAL"/"FROZEN"。
     * 项目约定：状态字段对前端一律吐数字（见 Status / OrderStatus / PayStatus）。
     */
    @JsonValue
    public int getValue() { return value; }

    public String getDesc() { return desc; }

    public static UserStatus of(int value) {
        if (value == 0) {
            return FROZEN;
        }
        if (value == 1) {
            return NORMAL;
        }
        throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
    }
}
