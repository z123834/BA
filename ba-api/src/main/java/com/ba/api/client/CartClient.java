package com.ba.api.client;

import com.ba.api.config.DefaultFeignConfig;
import com.ba.common.utils.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

@FeignClient(value = "cart-service", configuration = DefaultFeignConfig.class)
public interface CartClient {

    /**
     * 按【购物车行 id】批量删除。
     *
     * ⚠️ 路径必须写全：本接口没有类级 @RequestMapping，空路径会请求到服务根路径 404。
     * ⚠️ 入参维度是 cart.id（购物车行），不是 item_id —— 拿错维度会删不掉目标行。
     */
    @DeleteMapping("/carts")
    Result<Integer> removeBatch(@RequestBody List<Long> cartRowIds);

    /**
     * 按商品 id 清掉当前顾客购物车里的对应条目（下单后清理用）。
     * 由 cart-service 负责把 itemId 换算成行 id，调用方不必知道购物车内部主键。
     */
    @DeleteMapping("/carts/by-items")
    Result<Integer> removeByItemIds(@RequestBody List<Long> itemIds);
}
