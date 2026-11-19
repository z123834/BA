package com.ba.common.enums;

/**
 * 接口允许的身份类型。用于在拦截器层做粗粒度准入，避免下游 service
 * 拿到 null 或错表的 id 后写出脏数据。
 */
public enum AccessKind {

    /** 仅商家/账号身份（user 表） */
    USER_ONLY,

    /** 仅微信顾客（wx_user 表） */
    CUSTOMER_ONLY,

    /** 两种都可以 */
    ANY
}
