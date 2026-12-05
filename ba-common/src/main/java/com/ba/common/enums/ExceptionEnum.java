package com.ba.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ExceptionEnum {
    // ================= 用户模块 (400x) =================
    PASSWORD_ERROR(4001, "密码错误"),
    ACCOUNT_NOT_FOUND(4002, "账号不存在"),
    ACCOUNT_LOCKED(4003, "账号被锁定"),
    USER_NOT_LOGIN(4004, "用户未登录"),
    LOGIN_FAILED(4005, "登录失败"),
    ALREADY_EXISTS(4006, "已存在"),
    PASSWORD_EDIT_FAILED(4007, "密码修改失败"),
    PASSWORD_NOT_MATCH(4008, "两次输入密码不一致"),
    PHONE_NULL(4009,"电话号码为空"),
    FORMAT_ERROR(4010,"格式错误"),
    CODE_ERROR(4011,"验证码错误"),

    // ================= 订单/购物车模块 (500x) =================
    SHOPPING_CART_IS_NULL(5001, "购物车数据为空，不能下单"),
    ADDRESS_BOOK_IS_NULL(5002, "用户地址为空，不能下单"),
    ORDER_STATUS_ERROR(5003, "订单状态错误"),
    ORDER_NOT_FOUND(5004, "订单不存在"),

    // ================= 店铺/商品模块 (600x) =================
    SHOP_NOT_FOUND(6001,"店铺信息获取失败，请重试"),
    ITEM_NOT_FOUND(6002,"商品信息获取失败，请重试"),
    CATEGORY_IS_NULL(6003,"分类不能为空"),
    CATEGORY_NOT_FOUND(6004,"分类不存在"),
    CATEGORY_IS_EXIST(6005,"分类已存在"),
    ITEM_ON_SALE_NOT_DELETABLE(6006,"上架中的商品不能删除，请先下架"),
    ITEM_NOT_ENOUGH(6008,"商品库存不足"),
    BALANCE_NOT_ENOUGH(6009,"账户余额不足，请先充值"),
    SHOP_IS_EXIST(6007,"同一账号不能创建多个店铺"),
    PRICE_NOT_RIGHT(6008,"限时商品价格不能大于原价"),
    STOCK_NOT_RIGHT(6009,"限时库存不能大于商品库存"),
    ITEM_PURCHASED(6010,"一人限量一份"),

    // ================= 优惠券模块 (700x) =================
    TIME_IS_NULL(7001,"固定日期模式下，必须填写开始时间和结束时间"),
    END_BEFORE_START(7002,"结束时间不能早于开始时间"),
    END_BEFORE_NOW(7003,"结束时间不能早于当前时间"),
    VALID_IS_NULL(7004,"有效天数不能为空"),
    AMOUNT_NOT_NEGATIVE(7005,"金额不能为负"),
    VOUCHER_NOT_FOUND(7006,"优惠券不存在"),
    VOUCHER_NOT_ENOUGH(7007,"优惠券库存不足"),
    VOUCHER_IS_RECEIVED(7008,"优惠券已领取"),
    TIME_NOT_TRUE(7009,"未到领取时间"),
    VOUCHER_IS_EXPIRED(7010,"优惠券已过期"),
    ORDER_NOT_UNPAID(7011,"订单不存在或不是待支付状态"),
    VOUCHER_UNUSABLE(7012,"优惠券不可用"),

    // ================= 系统/通用模块 (900x) =================
    UPLOAD_FAILED(9001, "文件上传失败"),
    FILE_EMPTY(9002, "请选择要上传的文件"),
    FILE_TYPE_NOT_ALLOWED(9003, "图片格式不支持，仅支持 jpg/jpeg/png/webp/gif"),
    FILE_TOO_LARGE(9004, "图片大小超出限制，单张不能超过10MB"),
    FILE_COUNT_EXCEEDED(9005, "图片数量超出限制"),
    CATEGORY_HAS_ITEMS(9006,"该分类下仍有商品（含回收站），无法删除"),
    NICK_EMPTY(9007, "名字不能为空"),
    ICON_INVALID(9008, "头像地址无效"),
    PHONE_NOT_MATCH(9009, "原手机号不正确"),
    PHONE_ALREADY_USED(9010, "该手机号已被使用"),
    VERIFY_REQUIRED(9011, "请先验证原手机号"),
    WX_NOT_CONFIGURED(9012, "微信登录未启用，请联系管理员配置凭据"),
    WX_CODE_INVALID(9013, "微信登录凭证无效或已使用，请重试"),
    WX_LOGIN_FAILED(9014, "微信登录失败，请稍后重试"),
    ADDRESS_NOT_FOUND(9015, "收货地址不存在"),
    TOO_MANY_ADDRESS(9016, "收货地址数量已达上限"),
    AMOUNT_IS_NEGATIVE(9017,"充值金额不能为负"),
    NO_PERMISSIONS(9998, "无权限"),
    UNKNOWN_ERROR(9999, "未知错误");

    private final int code;
    private final String message;
}
