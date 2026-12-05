package com.ba.api.fallback;

import com.ba.api.client.ItemClient;
import com.ba.api.domain.CategorySnapshotDTO;
import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.dto.ItemDTO;
import com.ba.api.dto.OrderDetailDTO;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CollUtils;
import com.ba.common.utils.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;

import java.util.Collection;
import java.util.List;

@Slf4j
public class ItemClientFallbackFactory implements FallbackFactory <ItemClient> {
    @Override
    public ItemClient create(Throwable cause) {
        return new ItemClient() {
            /**
             * ⚠️ 降级返回空集合会让调用方误判"商品不存在"。
             * 下单链路里这比直接报错更糟：用户看到"商品已下架"，实际是 item-service 抖动。
             * 所以这里保留原行为（返回空），但把原因记全，排查时能一眼看出是熔断不是数据问题。
             */
            @Override
            public List<ItemDTO> queryItemByIds(Collection<Long> ids) {
                log.error("查询商品失败!, ids={}", ids, cause);
                return CollUtils.emptyList();
            }

            /**
             * 快照查询可安全降级为空：购物车/列表展示层会留空字段，不影响正确性。
             *
             * ⚠️ 原来写的是 (Result) CollUtils.emptyList() —— 把 ArrayList 强转成 Result，
             * 编译靠裸强转通过，运行时一调用就 ClassCastException。改成正常构造。
             */
            @Override
            public Result<List<ItemSnapshotDTO>> listSnapshots(List<Long> itemIds) {
                log.error("查询商品快照失败,itemIds={}", itemIds, cause);
                return Result.success(List.of());
            }

            /**
             * ⚠️ 扣库存绝不能静默降级！
             * 返回 success 等于告诉下单方"库存扣好了"，于是订单落库、购物车清空，
             * 而实际库存一点没动 —— 超卖且无法追溯。必须抛出让整单失败回滚。
             */
            @Override
            public Result<Void> deductStock(List<OrderDetailDTO> items) {
                log.error("扣减库存失败，下单必须中止, items={}", items, cause);
                throw new CommonException(ExceptionEnum.ITEM_NOT_ENOUGH);
            }

            /**
             * ⚠️ 预扣绝不能静默降级！返回"售罄(1)"看似保守，实际会把 Redis 抖动
             * 伪装成正常业务结果（顾客看到"已抢光"而没人知道是故障），且调用方无从分辨。
             * 与 deductStock 同理：抛异常让抢购失败中止，可追溯。
             */
            @Override
            public Result<Integer> seckillPreDeduct(Long itemId, Long customerId) {
                log.error("限量商品预扣失败, itemId={}, customerId={}", itemId, customerId, cause);
                throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
            }

            /**
             * ⚠️ 回补绝不能静默降级！返回"空转(0)"看起来无害，实际是 Redis 名额没还、
             * 顾客被误锁一人一份 —— 故障被伪装成业务状态且无从发现。抛出让重试机制接手。
             */
            @Override
            public Result<Integer> seckillRestore(Long itemId, Long customerId) {
                log.error("限量商品回补失败, itemId={}, customerId={} —— 需人工核对库存", itemId, customerId, cause);
                throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
            }

            /** DB 双扣不能降级：affected 拿不到就当扣减失败处理比默认成功安全，但必须让调用方感知 */
            @Override
            public Result<Integer> deductSeckillStock(Long itemId) {
                log.error("秒杀DB扣减失败, itemId={}", itemId, cause);
                throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
            }

            /**
             * 搜索可以安全降级为空结果：调用方（shop-service）会返回"暂无搜索结果"。
             * ⚠️ total 给 0 而不是抛异常 —— 搜索是读操作，下游抖动不该让页面报错。
             */
            @Override
            public Result<PageResult<Long>> searchShopIds(String keyword, Integer pageNo, Integer pageSize) {
                log.error("搜索商品失败, keyword={}", keyword, cause);
                PageResult<Long> empty = new PageResult<>();
                empty.setPage(pageNo == null ? 1L : pageNo.longValue());
                empty.setSize(pageSize == null ? 0L : pageSize.longValue());
                empty.setTotal(0L);
                empty.setList(List.of());
                return Result.success(empty);
            }
            /**
             * 分类名只用于拼展示文案，可安全降级为空：
             * 调用方会退化成"适用于部分分类"，不影响券本身的数据和行为。
             */
            @Override
            public Result<List<CategorySnapshotDTO>> listCategoryNames(Collection<Long> ids) {
                log.error("查询分类名称失败, ids={}", ids, cause);
                return Result.success(List.of());
            }
        };
    }
}
