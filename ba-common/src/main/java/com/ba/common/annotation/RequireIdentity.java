package com.ba.common.annotation;

import com.ba.common.enums.AccessKind;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注接口允许的身份类型。由 UserInfoInterceptor 在 preHandle 中校验。
 *
 * 为什么需要它：user.id 与 wx_user.id 都是自增，两者可能同为 5。
 * 若顾客 token 打到商家接口，UserContext.getUserId() 拿到的是"另一个表的 id"，
 * service 层不会报错、只会静默操作错对象（例如给不存在的 userId 建店铺 → 孤儿数据）。
 *
 * 未标注时按 {@link AccessKind#ANY} 处理，保证不影响存量接口 ——
 * 默认收紧会让所有没加注解的接口突然拒绝顾客，风险远大于收益。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireIdentity {

    AccessKind value() default AccessKind.ANY;
}
