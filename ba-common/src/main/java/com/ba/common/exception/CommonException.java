package com.ba.common.exception;

import com.ba.common.enums.ExceptionEnum;
import lombok.Getter;

@Getter
public class CommonException extends RuntimeException {
    private int code;

    // 核心构造器：直接传入枚举
    public CommonException(ExceptionEnum errorEnum) {
        super(errorEnum.getMessage());
        this.code = errorEnum.getCode();
    }

    // 备用构造器：如果遇到非常规情况，允许自定义 message，但 code 还是用枚举的
    public CommonException(ExceptionEnum errorEnum, String message) {
        super(message);
        this.code = errorEnum.getCode();
    }

    public CommonException(Throwable cause, int code) {
        super(cause);
        this.code = code;
    }
}
