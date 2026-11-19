package com.ba.item.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.ba.api.domain.CategorySnapshotDTO;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.Status;
import com.ba.common.exception.CommonException;
import com.ba.item.domain.po.Category;
import com.ba.item.domain.vo.CategoryVO;
import com.ba.item.mapper.CategoryMapper;
import com.ba.item.service.ICategoryService;
import com.ba.item.service.IItemService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * <p>
 * 商品分类表 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-04
 */
@Slf4j
@Service
public class CategoryServiceImpl extends ServiceImpl<CategoryMapper, Category> implements ICategoryService {

    /**
     * 跨表访问走 IItemService 而非直接拿 ItemMapper：
     * 业务规则（软删除语义等）由 Service 层承载，且 MP 会自动附加 deleted = 0。
     */
    private final IItemService itemService;

    public CategoryServiceImpl(IItemService itemService) {
        this.itemService = itemService;
    }

    @Override
    public List<CategoryVO> listByShop(Long shopId) {
        //获取分类
        List<Category> list = lambdaQuery().eq(Category::getShopId, shopId).list();
        return BeanUtil.copyToList(list, CategoryVO.class);
    }

    /**
     * 顾客端分类：启用 + 有上架商品。
     * 用一次 group by 拿到各分类的上架数，避免逐分类 count 造成 N+1 查询。
     */
    @Override
    public List<CategoryVO> listPublicByShop(Long shopId) {
        //1.先取该店启用的分类
        List<Category> enabled = lambdaQuery()
                .eq(Category::getShopId, shopId)
                .eq(Category::getStatus, Status.ENABLED)
                .list();
        if (CollUtil.isEmpty(enabled)) {
            return List.of();
        }

        //2.一次查出"哪些分类下有上架商品"
        Set<Long> withItems = itemService.listOnSaleCategoryIds(shopId);
        //3.过滤掉空分类
        return BeanUtil.copyToList(
                enabled.stream().filter(c -> withItems.contains(c.getId())).toList(),
                CategoryVO.class);
    }

    @Override
    public List<CategorySnapshotDTO> listNamesByIds(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            //空集合会生成非法的 IN ()，调用方已经判过一次，这里再兜一层
            return List.of();
        }
        List<Category> list = lambdaQuery().in(Category::getId, ids).list();
        return list.stream().map(c -> {
            CategorySnapshotDTO dto = new CategorySnapshotDTO();
            dto.setId(c.getId());
            dto.setName(c.getName());
            return dto;
        }).toList();
    }

    @Override
    public void addCategory(String category, Long shopId) {
        if(StrUtil.isBlank(category)){
            throw new CommonException(ExceptionEnum.CATEGORY_IS_NULL);
        }
        boolean exist = lambdaQuery().eq(Category::getName, category).eq(Category::getShopId, shopId).exists();
        if(exist){
            throw new CommonException(ExceptionEnum.CATEGORY_IS_EXIST);
        }
        Category categoryEntity = new Category();
        categoryEntity.setShopId(shopId);
        categoryEntity.setName(category);
        categoryEntity.setStatus(Status.ENABLED);
        save(categoryEntity);
        log.info("新增分类:{}",categoryEntity);
    }

    @Transactional
    @Override
    public void deleteCategory(Long id, Long shopId) {
        //1.判空
        if(id == null){
            throw new CommonException(ExceptionEnum.CATEGORY_IS_NULL);
        }
        //2.查询分类是否存在
        Category category = getById(id);
        if(category == null){
            throw new CommonException(ExceptionEnum.CATEGORY_NOT_FOUND);
        }
        //3.只能删除自己店铺的
        if(!Objects.equals(shopId, category.getShopId())){
            throw new CommonException(ExceptionEnum.NO_PERMISSIONS);
        }
        //4.检查是否有商品使用该分类（含回收站中已逻辑删除的商品，它们恢复后仍需这个分类）
        if (itemService.countItemsInCategory(shopId, id) > 0) {
            throw new CommonException(ExceptionEnum.CATEGORY_HAS_ITEMS);
        }
        //5.删除
        removeById(id);
    }
}
