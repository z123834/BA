package com.ba.item.controller;


import com.ba.api.client.ShopClient;
import com.ba.api.client.UserClient;
import com.ba.api.domain.CategorySnapshotDTO;
import com.ba.common.annotation.RequireIdentity;
import com.ba.common.enums.AccessKind;
import com.ba.common.utils.Result;
import com.ba.item.domain.vo.CategoryVO;
import com.ba.item.service.ICategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import org.springframework.stereotype.Controller;

import java.util.List;

/**
 * <p>
 * 商品分类表 前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-04
 */
@Tag(name = "分类相关接口")
@RestController
@RequiredArgsConstructor
@RequestMapping("/category")
@RequireIdentity(AccessKind.USER_ONLY)
public class CategoryController {

    private final ShopClient shopClient;

    private final ICategoryService categoryService;

    @Operation(summary = "查询分类")
    @GetMapping("categories")
    public Result<List<CategoryVO>> listCategories() {
        Long shopId = shopClient.getShopId().getData();
        return Result.success(categoryService.listByShop(shopId));
    }

    @Operation(summary = "顾客端分类列表", description = "按 shopId 查，只返回启用且有上架商品的分类")
    @GetMapping("public")
    @RequireIdentity(AccessKind.ANY)   //预览接口，游客可访问
    public Result<List<CategoryVO>> publicCategories(@RequestParam("shopId") Long shopId) {
        return Result.success(categoryService.listPublicByShop(shopId));
    }

    @Operation(summary = "批量取分类名称（内部）",
            description = "券服务拼\"适用于 xx 分类\"文案用；分类名本身是公开数据，匿名可读")
    @GetMapping("inner/names")
    @RequireIdentity(AccessKind.ANY)   //券展示接口游客可见，Feign 调用时可能没有任何 token
    public Result<List<CategorySnapshotDTO>> listNames(@RequestParam("ids") List<Long> ids) {
        return Result.success(categoryService.listNamesByIds(ids));
    }

    @Operation(summary = "新增分类")
    @PostMapping("add")
    public Result addCategory(String category) {
        Long shopId = shopClient.getShopId().getData();
        categoryService.addCategory(category,shopId);
        return Result.success();
    }

    @Operation(summary = "删除分类")
    @DeleteMapping("delete/{id}")
    public Result deleteCategory(@PathVariable Long id) {
        Long shopId = shopClient.getShopId().getData();
        categoryService.deleteCategory(id,shopId);
        return Result.success();
    }


}
