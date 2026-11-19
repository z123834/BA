package com.ba.shop.task;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.ba.common.constant.RedisConstants;
import com.ba.shop.domain.po.Shop;
import com.ba.shop.domain.vo.ShopVO;
import com.ba.shop.service.IShopService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 店铺详情缓存预热。
 *
 * key 是 cache:shop:{userId}（不是 shopId）——与 ShopServiceImpl.getShopDetailById 的读路径一致。
 * 因此依赖 shop.user_id 有值：为 null 的行跳过并告警，否则会写出 cache:shop:null 这种垃圾 key。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ShopCacheWarmupTask {

    private final IShopService shopService;

    private final StringRedisTemplate redisTemplate;

    private static final int BATCH_SIZE = 500;

    /**
     * 每天 04:20 执行，与商品预热错开 10 分钟：
     * 两个任务在各自服务里跑，但都打同一套 Redis，错峰降低瞬时压力。
     */
    @Scheduled(cron = "0 20 4 * * ?")
    public void warmUp() {
        long start = System.currentTimeMillis();
        log.info("店铺缓存预热开始");

        int warmed = 0;
        int skipped = 0;
        Long lastId = null;

        // 游标分页：扫描期间若有店铺被删，LIMIT offset 会整体前移导致漏行（已实测）
        while (true) {
            List<Shop> batch = shopService.lambdaQuery()
                    .gt(lastId != null, Shop::getId, lastId)
                    .orderByAsc(Shop::getId)
                    .last("LIMIT " + BATCH_SIZE)
                    .list();
            if (CollUtil.isEmpty(batch)) {
                break;
            }
            for (Shop shop : batch) {
                if (shop.getUserId() == null) {
                    skipped++;
                    continue;
                }
                try {
                    ShopVO vo = BeanUtil.copyProperties(shop, ShopVO.class);
                    //详情缓存 key 是 shopId（与 ShopServiceImpl.getShopDetailById 一致）
                    redisTemplate.opsForValue().set(
                            RedisConstants.CACHE_SHOP_KEY + shop.getId(),
                            JSONUtil.toJsonStr(vo),
                            RedisConstants.CACHE_SHOP_TTL, TimeUnit.MINUTES);
                    //同时灌 userId→shopId 映射，否则读侧拼 key 仍要查一次库
                    redisTemplate.opsForValue().set(
                            RedisConstants.CACHE_USER_SHOP_KEY + shop.getUserId(),
                            String.valueOf(shop.getId()),
                            RedisConstants.CACHE_USER_SHOP_TTL, TimeUnit.MINUTES);
                    warmed++;
                } catch (Exception e) {
                    log.error("店铺缓存预热失败, shopId={}, userId={}", shop.getId(), shop.getUserId(), e);
                }
            }
            lastId = batch.get(batch.size() - 1).getId();
        }

        log.info("店铺缓存预热结束：写入 {} 条，跳过 user_id 为空 {} 条，耗时 {} ms",
                warmed, skipped, System.currentTimeMillis() - start);
    }
}
