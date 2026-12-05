package com.ba.common.constant;

public class RedisConstants {
    public static final String LOGIN_CODE_KEY = "login:code:";
    public static final Long LOGIN_CODE_TTL = 1L;
    public static final String LOGIN_USER_KEY = "login:token:";
    public static final Long LOGIN_USER_TTL = 30000L;

    /** 换绑手机：原号码验证通过后的临时凭证，按 userId 存 */
    public static final String PHONE_VERIFY_KEY = "user:phone-verify:";
    public static final Long PHONE_VERIFY_TTL = 5L;   //分钟

    public static final Long CACHE_NULL_TTL = 2L;

    public static final Long CACHE_SHOP_TTL = 30L;
    public static final String CACHE_SHOP_KEY = "cache:shop:";
    /** 顾客端店铺公开信息：字段集与商家侧不同（无 phone/status），必须独立 key */
    public static final String CACHE_SHOP_PUBLIC_KEY = "cache:shop-public:";
    public static final String CACHE_SHOP_LIST = "cache:shop-list:";

    /**
     * 店铺列表缓存的版本号。分页 key 不可枚举（categoryId × 页码 × 每页数），
     * 所以不做主动删除：把版本号拼进 key，改店铺信息时 INCR 一下，
     * 旧 key 集体失效并靠 TTL 自然回收 —— O(1) 且不需要 SCAN。
     */
    public static final String CACHE_SHOP_LIST_VER = "cache:shop-list:ver";

    /** 列表缓存 TTL：比单店详情短，控制版本号丢失（Redis 被清）时的陈旧窗口 */
    public static final Long CACHE_SHOP_LIST_TTL = 10L;   //分钟
    public static final String CACHE_SHOPTYPE_KEY = "cache:shoptype";

    /**
     * 顾客端可见的店铺分类字典（整个列表一个 key）。
     * 之前这个常量一直没人用，现在由 /category-shop/public 启用。
     */
    public static final Long CACHE_SHOPTYPE_TTL = 60L;   //分钟

    /**
     * userId → shopId 映射。店铺详情缓存以 shopId 为 key，拼 key 必须先知道 shopId，
     * 缓存这层映射才能让 /shop/detail 命中时完全不查 MySQL。
     */
    public static final String CACHE_USER_SHOP_KEY = "cache:user-shop:";
    public static final Long CACHE_USER_SHOP_TTL = 30L;   //分钟

    /** 未入驻用户查不到店铺的标记，用于空值缓存防穿透（写入值为空串） */
    public static final String CACHE_NULL_VALUE = "";

    public static final Long CACHE_ITEM_TTL = 300L;
    public static final String CACHE_ITEM_KEY = "cache:item:";

    public static final String LOCK_SHOP_KEY = "lock:shop:";
    public static final Long LOCK_SHOP_TTL = 10L;

    public static final String CACHE_VOUCHER_KEY = "cache:voucher:";
    public static final Long CACHE_VOUCHER_TTL = 30L;

    /**
     * 已领取标记：voucher:received:{券id}，Set 成员是 customerId。
     * 作用只是让"已经领过的人"后续请求在 Redis 就被挡掉、不再碰数据库 ——
     * ⚠️ 它不是防重复领取的权威，权威永远是 user_voucher 上的 uk_user_voucher 唯一索引：
     *   - key 过期 / Redis 重启丢了数据 → 回落到 DB，由唯一索引兜住；
     *   - 同一用户两个并发请求同时读到"没标记" → 都往下走，仍由唯一索引裁决。
     */
    public static final String VOUCHER_RECEIVED_KEY = "voucher:received:";

    public static final String SECKILL_STOCK_KEY = "seckill:stock:";
    /** 限量商品已购顾客集合（Lua 内打标；消费者失败回补时 SREM） */
    public static final String SECKILL_ORDER_KEY = "seckill:order:";
    public static final String BLOG_LIKED_KEY = "blog:liked:";
    public static final String FEED_KEY = "feed:";
    public static final String SHOP_GEO_KEY = "shop:geo:";
    public static final String USER_SIGN_KEY = "sign:";
}
