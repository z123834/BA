package com.ba.common.enums;

/**
 * 登录身份类型。写入 JWT 的 type claim，网关透传为 user-type 头，
 * 下游据此决定把 id 放进 UserContext 还是 CustomerContext。
 *
 * 为什么必须显式带类型：user.id 与 wx_user.id 都是 AUTO_INCREMENT，
 * 两个 "5" 无法光看数字区分属于哪张表 —— 靠 ID 段隔离是脆弱的约定，
 * 一旦换主键生成策略就会静默串号（顾客被当成商家）。
 */
public enum IdentityKind {

    /** 手机号注册的账号（商家/店主），对应 user 表 */
    USER("USER"),

    /** 微信顾客，对应 wx_user 表 */
    CUSTOMER("CUSTOMER");

    private final String value;

    IdentityKind(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    /**
     * 解析请求头/claim 值。未知或空值一律按 USER 处理：
     * 存量 token 里没有 type claim，它们全部是手机验证码签发的，默认 USER 才向后兼容。
     */
    public static IdentityKind of(String raw) {
        if (raw == null || raw.isBlank()) {
            return USER;
        }
        for (IdentityKind k : values()) {
            if (k.value.equalsIgnoreCase(raw.trim())) {
                return k;
            }
        }
        return USER;
    }
}
