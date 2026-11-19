package com.ba.common.exception;

import com.ba.common.enums.ExceptionEnum;

public class UnauthorizedException extends CommonException {
    public UnauthorizedException(ExceptionEnum message) {
        super(message);
    }
}
