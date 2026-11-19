package com.ba.shop.controller;


import com.ba.common.annotation.RequireIdentity;
import com.ba.common.enums.AccessKind;
import com.ba.common.utils.Result;
import com.ba.shop.domain.vo.CategoryVO;
import com.ba.shop.service.ICategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * <p>
 * 商品分类表 前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-08
 */
@Tag(name = "店铺分类相关接口")
@RestController
@RequestMapping("/category-shop")
@RequiredArgsConstructor
@RequireIdentity(AccessKind.ANY)   //全局店铺分类字典，顾客/商家都可读
public class CategoryController {

    private final ICategoryService categoryService;

    @Operation(summary = "查询店铺分类", description = "后台管理视角，含禁用分类")
    @GetMapping("categories")
    public Result<List<CategoryVO>> listCategories() {
        return Result.success(categoryService.listByShop());
    }

    @Operation(summary = "顾客端店铺分类", description = "只返回启用的分类，带缓存；首页分类栏用此接口")
    @GetMapping("public")
    public Result<List<CategoryVO>> publicCategories() {
        return Result.success(categoryService.listPublic());
    }
}
