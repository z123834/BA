package com.ba.item.service;

import com.ba.api.domain.CategorySnapshotDTO;
import com.ba.item.domain.po.Category;
import com.ba.item.domain.vo.CategoryVO;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.Collection;
import java.util.List;

/**
 * <p>
 * 商品分类表 服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-04
 */
public interface ICategoryService extends IService<Category> {

    List<CategoryVO> listByShop(Long shopId);

    /**
     * 顾客端分类列表：指定 shopId，只返回启用且**有上架商品**的分类。
     * 与 listByShop 的区别：那个是商家后台视角（含禁用、含空分类），
     * 这个给顾客用 —— 点进空分类是无效交互。
     */
    List<CategoryVO> listPublicByShop(Long shopId);

    /**
     * 按 id 批量取分类名（券服务展示"适用于 xx 分类"用）。
     * 不过滤启用状态与商品数：券可能指向一个暂时没有上架商品的分类，名字仍要能显示。
     */
    List<CategorySnapshotDTO> listNamesByIds(Collection<Long> ids);

    void addCategory(String category, Long shopId);

    void deleteCategory(Long id, Long shopId);
}
