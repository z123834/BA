package com.ba.item.task;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.ba.common.constant.RedisConstants;
import com.ba.item.domain.po.Item;
import com.ba.item.domain.vo.ItemVO;
import com.ba.item.service.IItemService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 商品详情缓存预热。
 *
 * key/TTL/序列化方式与 ItemServiceImpl.getItemById 完全一致（存 objectName 而非 URL），
 * 否则预热出来的条目读路径命中不了、或渲染出双重前缀的坏图。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ItemCacheWarmupTask {

    private final IItemService itemService;

    private final StringRedisTemplate redisTemplate;

    /** 每批取多少条：避免一次性 list() 全表撑爆内存 */
    private static final int BATCH_SIZE = 500;

    /**
     * 每天 04:10 执行。选低峰期；启动不立即跑，免得拖慢上线。
     */
    @Scheduled(cron = "0 10 5 * * ?")
    public void warmUp() {
        long start = System.currentTimeMillis();
        log.info("商品缓存预热开始");

        int warmed = 0;
        Long lastId = null;

        // 游标分页（id > lastId）而非 LIMIT offset：
        // 实测扫描期间若有行被删除，偏移分页会整体前移导致漏行（如 id=4,5 被跳过），
        // 游标法按主键推进，不受增删影响。
        while (true) {
            List<Item> batch = itemService.lambdaQuery()
                    .gt(lastId != null, Item::getId, lastId)
                    .orderByAsc(Item::getId)
                    .last("LIMIT " + BATCH_SIZE)
                    .list();
            if (CollUtil.isEmpty(batch)) {
                break;
            }
            warmed += writeBatch(batch);
            lastId = batch.get(batch.size() - 1).getId();
        }

        log.info("商品缓存预热结束：共写入 {} 条，耗时 {} ms", warmed, System.currentTimeMillis() - start);
    }

    /**
     * 逐条 set。未用 pipeline：数据量未知，先保守实现；若实测偏慢再改 executePipelined。
     */
    private int writeBatch(List<Item> batch) {
        int count = 0;
        for (Item item : batch) {
            try {
                ItemVO vo = BeanUtil.copyProperties(item, ItemVO.class);
                redisTemplate.opsForValue().set(
                        RedisConstants.CACHE_ITEM_KEY + item.getId(),
                        JSONUtil.toJsonStr(vo),
                        RedisConstants.CACHE_ITEM_TTL, TimeUnit.MINUTES);
                count++;
            } catch (Exception e) {
                //单条失败不影响整体预热
                log.error("商品缓存预热失败, itemId={}", item.getId(), e);
            }
        }
        return count;
    }
}
