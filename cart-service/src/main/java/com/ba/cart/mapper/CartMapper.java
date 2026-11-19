package com.ba.cart.mapper;

import com.ba.cart.domain.po.Cart;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Update;

/**
 * <p>
 * 购物车表 Mapper 接口
 * </p>
 *
 * @author zjw
 * @since 2026-11-10
 */
public interface CartMapper extends BaseMapper<Cart> {

    @Update("UPDATE cart SET quantity = quantity + #{quantity} WHERE user_id = #{userId} AND item_id = #{itemId} ")
    void updateNum(Long itemId, Long userId,Integer quantity);
}
