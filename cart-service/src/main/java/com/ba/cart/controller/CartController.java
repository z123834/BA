package com.ba.cart.controller;


import com.ba.cart.domain.dto.CartDTO;
import com.ba.cart.domain.po.Cart;
import com.ba.cart.domain.vo.CartVO;
import com.ba.cart.service.ICartService;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * <p>
 * 购物车表 前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-10
 */
@Slf4j
@RestController
@RequestMapping("/carts")
@RequiredArgsConstructor
public class CartController {

    private final ICartService cartService;

    @Operation(summary = "添加购物车")
    @PostMapping("add")
    public Result add(@RequestBody @Validated CartDTO dto) {
        cartService.add(dto);
        return Result.success();
    }

    @Operation(summary = "我的购物车", description = "分页返回当前顾客购物车，含商品名称/图片/价格/小计；shopId 可选")
    @GetMapping("list")
    public Result<PageResult<CartVO>> list(PageQuery query,
                                           @RequestParam(value = "shopId", required = false) Long shopId) {
        return Result.success(cartService.listMine(query, shopId));
    }

    @Operation(summary = "修改数量", description = "传绝对值而非增量；至少为 1")
    @PutMapping("{id}/quantity")
    public Result updateQuantity(@PathVariable Long id, @RequestParam Integer quantity) {
        cartService.updateQuantity(id, quantity);
        return Result.success();
    }

    @Operation(summary = "勾选单行")
    @PutMapping("{id}/selected")
    public Result updateSelected(@PathVariable Long id, @RequestParam boolean selected) {
        cartService.updateSelected(id, selected);
        return Result.success();
    }

    @Operation(summary = "批量勾选", description = "ids 不传 = 对全部生效行操作（全选/全不选）；返回受影响行数")
    @PutMapping("selected")
    public Result<Integer> updateSelectedBatch(@RequestBody(required = false) List<Long> ids,
                                               @RequestParam boolean selected) {
        return Result.success(cartService.updateSelectedBatch(ids, selected));
    }

    @Operation(summary = "删除单行", description = "逻辑删除，可从回收站恢复的语义本期不做")
    @DeleteMapping("{id}")
    public Result removeOne(@PathVariable Long id) {
        cartService.removeOne(id);
        return Result.success();
    }

    @Operation(summary = "批量删除", description = "ids 必填且非空，避免误清空整车；返回删除行数")
    @DeleteMapping
    public Result<Integer> removeBatch(@RequestBody List<Long> ids) {
        return Result.success(cartService.removeBatch(ids));
    }

    @Operation(summary = "按商品id清理购物车（内部）", description = "下单成功后调用；入参是 itemId 不是购物车行 id。不要加入网关白名单")
    @DeleteMapping("by-items")
    public Result<Integer> removeByItemIds(@RequestBody List<Long> itemIds) {
        return Result.success(cartService.removeByItemIds(itemIds));
    }
}
