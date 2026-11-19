package com.ba.common.exception;

import com.ba.common.enums.ExceptionEnum;

public class BusinessException extends CommonException {
    public BusinessException(ExceptionEnum message) {super(message);}

    public BusinessException(ExceptionEnum errorEnum, String message) {super(errorEnum, message);}
}
