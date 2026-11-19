package com.ba.api.client;

import com.ba.api.config.DefaultFeignConfig;
import com.ba.api.domain.ShopSnapshotDTO;
import com.ba.common.utils.Result;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

@FeignClient(value = "shop-service", configuration = DefaultFeignConfig.class)
public interface ShopClient {

    @GetMapping("shop/shop")
    Result<Long> getShopId();

    /**
     * 批量取店铺名称快照（购物车/订单展示用）。
     *
     * ⚠️ 与 getShopId 的区别：那个按登录态查"我自己的店"，顾客 token 调它拿不到东西；
     * 这个由调用方指定 id 集合，所以必须走内部端点、且不要加入网关白名单。
     */
    @PostMapping("shop/inner/snapshots")
    Result<List<ShopSnapshotDTO>> listSnapshots(@RequestBody List<Long> ids);
}
