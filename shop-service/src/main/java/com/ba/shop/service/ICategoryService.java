package com.ba.shop.service;

import com.ba.shop.domain.po.Category;
import com.ba.shop.domain.vo.CategoryVO;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 * 商品分类表 服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-08
 */
public interface ICategoryService extends IService<Category> {

    List<CategoryVO> listByShop();

    /**
     * 顾客端店铺分类字典：只返回启用（status=1）的分类，带缓存。
     * 与 listByShop 的区别：那个是后台管理视角，需要看到禁用项，故不加过滤。
     */
    List<CategoryVO> listPublic();
}
