package com.ba.common.enums;

import lombok.Getter;

@Getter
public enum UnitEnum {
    PORTION("份"),
    PIECE("件"),
    BOWL( "碗"),
    CUP("杯"),
    BOTTLE( "瓶"),
    JIN( "斤"),
    ITEM( "个"),
    H("盒"),
    BOX("箱"),
    GUAN("罐");


    private final String value;

    UnitEnum(String value) {
        this.value = value;
    }

}
