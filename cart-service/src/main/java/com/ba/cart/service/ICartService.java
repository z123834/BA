package com.ba.cart.service;

import com.ba.cart.domain.dto.CartDTO;
import com.ba.cart.domain.po.Cart;
import com.ba.cart.domain.vo.CartVO;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 * 购物车表 服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-10
 */
public interface ICartService extends IService<Cart> {

    void add(CartDTO dto);

    /**
     * 当前顾客的购物车分页列表，含商品快照。
     * @param shopId 可选，只看某店铺的购物车
     */
    PageResult<CartVO> listMine(PageQuery query, Long shopId);

    /** 改数量（绝对值，非增量）。越界由库存校验拦截 */
    void updateQuantity(Long id, Integer quantity);

    /** 勾选/取消勾选单行 */
    void updateSelected(Long id, boolean selected);

    /** 批量勾选：ids 为 null 表示对当前顾客全部生效行操作（全选/全不选） */
    int updateSelectedBatch(java.util.Collection<Long> ids, boolean selected);

    /** 删除单行 */
    void removeOne(Long id);

    /** 批量删除；ids 为空时抛参数错误，避免误清空整车 */
    int removeBatch(java.util.Collection<Long> ids);

    /**
     * 按商品 id 清掉当前顾客购物车里的对应条目（下单后清理用）。
     * 与 removeBatch 的区别：入参是 itemId 而非 cart.id —— 调用方（trade）拿不到购物车行主键，
     * 让它传错维度会删不掉目标行或误删别人的记录。
     */
    int removeByItemIds(java.util.Collection<Long> itemIds);
}
