package com.ba.common.utils;

import lombok.Data;

@Data
public class Result<T> {
    private Integer code; // 状态码：200成功，400业务错误，500系统错误
    private String msg;  // 提示信息
    private T data;      // 返回数据

    // 1. 默认成功（无数据返回，比如删除、更新操作）
    public static <T> Result<T> success() {
        return success(null);
    }

    //2.成功
    public static <T> Result<T> success(T data) {
        Result<T> result = new Result<>();
        result.setCode(200);
        result.setData(data);
        return result;
    }

    //3.默认状态码 400
    public static <T> Result<T> error(String msg) {
        return error(400, msg);
    }

    //4.失败
    public static <T> Result<T> error(Integer code,String msg) {
        Result<T> result = new Result<>();
        result.setCode(code);
        result.setMsg(msg);
        return result;
    }
}