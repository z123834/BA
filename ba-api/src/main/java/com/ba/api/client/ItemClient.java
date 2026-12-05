package com.ba.api.client;

import com.ba.api.config.DefaultFeignConfig;
import com.ba.api.domain.CategorySnapshotDTO;
import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.dto.ItemDTO;
import com.ba.api.dto.OrderDetailDTO;
import com.ba.common.utils.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Collection;
import java.util.List;

/**
 * 商品服务内部接口。
 *
 * Feign 走 Nacos 服务发现直连 item-service，不经过网关，所以
 * ItemController 上那个 @RequireIdentity(CUSTOMER_ONLY) 实际由 DefaultFeignConfig
 * 透传的 authorization 头满足 —— 顾客调购物车时本就带着自己的 token。
 */
@FeignClient(value = "item-service", configuration = DefaultFeignConfig.class)
public interface ItemClient {

    /**
     * 批量取商品快照。
     * @param ids 商品 id 集合，不能为空（空集合会生成非法的 IN () SQL，调用方需先判空）
     */
    @PostMapping("items/inner/snapshots")
    Result<List<ItemSnapshotDTO>> listSnapshots(@RequestBody List<Long> ids);

    @GetMapping("/items")
    List<ItemDTO> queryItemByIds(@RequestParam("ids") Collection<Long> ids);

    /**
     * 按 id 批量取分类名称（券展示"适用分类"用）。
     *
     * ⚠️ 调用方可能是匿名请求（店铺页看券不需要登录），所以 item 侧这个端点必须是 ANY，
     *    不能用 /items/inner/snapshots 那种 CUSTOMER_ONLY —— 否则 Feign 打过去拿到 code=9998、
     *    data=null，表现成"分类名全是空"。
     */
    @GetMapping("/category/inner/names")
    Result<List<CategorySnapshotDTO>> listCategoryNames(@RequestParam("ids") Collection<Long> ids);

    /**
     * 批量扣库存（下单时调用）。任一商品不足则整批失败，item-service 内部已回滚已扣部分。
     *
     * ⚠️ 走 Result 而非裸返回：调用方要靠 code 判断"库存不足"并给用户明确提示。
     */
    @PutMapping("/items/inner/stock/deduct")
    Result<Void> deductStock(@RequestBody List<OrderDetailDTO> items);

    /**
     * 限量商品预扣（Lua：判库存+一人一份+扣减+打标，一次往返原子完成）。
     * 返回码语义由调用方翻译成业务错误：0 成功 / 1 售罄或未预热 / 2 重复抢购。
     * ⚠️ 内部接口，不要加入网关白名单 —— 它直接改 Redis 库存。
     */
    @PutMapping("/items/inner/seckill/pre-deduct")
    Result<Integer> seckillPreDeduct(@RequestParam("itemId") Long itemId,
                                     @RequestParam("customerId") Long customerId);

    /** 限量商品回补（落单失败时调用；Lua 幂等，重复调用不会还两次库存）。返回 1 已回补 / 0 空转 */
    @PutMapping("/items/inner/seckill/restore")
    Result<Integer> seckillRestore(@RequestParam("itemId") Long itemId,
                                   @RequestParam("customerId") Long customerId);

    /** 秒杀 DB 双扣：stock 与 seckill_stock 同条 UPDATE 各扣 1、sales+1；返回 affected rows（0=不足） */
    @PutMapping("/items/inner/seckill/deduct-db")
    Result<Integer> deductSeckillStock(@RequestParam("itemId") Long itemId);

    /**
     * 关键词搜商品，返回拥有匹配上架商品的店铺 id（去重分页）。
     * ⚠️ 返回的 ids 已按 DISTINCT shop_id 分页，调用方不要再对结果做二次去重或截断。
     */
    @GetMapping("/items/inner/search/shop-ids")
    Result<com.ba.common.domain.PageResult<Long>> searchShopIds(
            @RequestParam("keyword") String keyword,
            @RequestParam("pageNo") Integer pageNo,
            @RequestParam("pageSize") Integer pageSize);
}
