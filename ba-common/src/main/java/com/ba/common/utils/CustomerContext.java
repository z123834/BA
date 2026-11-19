package com.ba.common.utils;

/**
 * 微信顾客身份上下文。与 {@link UserContext} 完全独立：
 * 两个 ThreadLocal 装的是不同表的 id，绝不能互相回退取值 ——
 * 一旦"取不到商家就退回顾客"，越权判断就会失效。
 */
public class CustomerContext {

    private static final ThreadLocal<Long> TL = new ThreadLocal<>();

    public static void setCustomer(Long customerId) { TL.set(customerId); }

    public static Long getCustomerId() { return TL.get(); }

    public static void removeCustomer() { TL.remove(); }
}
