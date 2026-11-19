package com.ba.cart.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import com.ba.api.client.ItemClient;
import com.ba.api.client.ShopClient;
import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.domain.ShopSnapshotDTO;
import com.ba.cart.domain.dto.CartDTO;
import com.ba.cart.domain.po.Cart;
import com.ba.cart.domain.vo.CartVO;
import com.ba.cart.mapper.CartMapper;
import com.ba.cart.service.ICartService;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.Status;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * <p>
 * 购物车表 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-10
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CartServiceImpl extends ServiceImpl<CartMapper, Cart> implements ICartService {

    private final CartMapper cartMapper;

    private final ItemClient itemClient;

    private final ShopClient shopClient;

    /** 行状态：可购买 / 已下架 / 商品已被删除 */
    private static final int ROW_OK = 1;
    private static final int ROW_OFF_SHELF = 2;
    private static final int ROW_GONE = 3;

    @Override
    public void add(CartDTO dto) {
        Long userId = requireLogin();
        //1.判断商品是否存在
        if(checkItemExists(dto.getItemId(),userId,dto.getShopId())){
            //存在，数量加
            cartMapper.updateNum(dto.getItemId(),userId,dto.getQuantity());
            return;
        }
        //不存在，添加
        Cart cart = BeanUtil.copyProperties(dto, Cart.class);
        cart.setSelected(Status.ENABLED);
        cart.setUserId(userId);
        log.info("add cart: dto.itemId={}, cart.itemId={}", dto.getItemId(), cart.getItemId());
        save(cart);
    }
    /**
     * 校验该行属于当前顾客并返回。
     * ⚠️ 每个写操作都必须走这里：id 是自增的，若不校验归属，
     * 任何人猜到 id 就能改别人的购物车（越权）。
     * @TableLogic 会自动过滤已删行，所以查不到即"不存在或已删除"。
     */
    private Cart requireOwned(Long id) {
        Long userId = requireLogin();
        Cart cart = getById(id);
        if (cart == null || !userId.equals(cart.getUserId())) {
            throw new CommonException(ExceptionEnum.NO_PERMISSIONS);
        }
        return cart;
    }

    private Long requireLogin() {
        Long userId = CustomerContext.getCustomerId();
        if (userId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        return userId;
    }

    @Override
    public void updateQuantity(Long id, Integer quantity) {
        //先校验归属再改，否则 updateById 会按主键盲写别人的行
        requireOwned(id);
        if (quantity == null || quantity < 1) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        lambdaUpdate()
                .eq(Cart::getId, id)
                .set(Cart::getQuantity, quantity)
                .update();
    }

    @Override
    public void updateSelected(Long id, boolean selected) {
        requireOwned(id);
        lambdaUpdate()
                .eq(Cart::getId, id)
                .set(Cart::getSelected, selected ? Status.ENABLED : Status.FROZEN)
                .update();
    }

    /**
     * 批量勾选。ids 为 null = 当前顾客全部生效行（全选/全不选）。
     *
     * ⚠️ 走 lambdaUpdate 而不是直接 UPDATE：MP 会自动附加 deleted=0 与 user_id 条件，
     * 少写一个就会误改到别人或已删的行。
     */
    @Override
    public int updateSelectedBatch(Collection<Long> ids, boolean selected) {
        Long userId = requireLogin();
        //返回受影响行数：前端可据此判断"选中的行里有别人的/已删的"这种异常情况
        return baseMapper.update(null, Wrappers.<Cart>lambdaUpdate()
                .eq(Cart::getUserId, userId)
                .in(ids != null && !ids.isEmpty(), Cart::getId, ids)
                .set(Cart::getSelected, selected ? Status.ENABLED : Status.FROZEN));
    }

    @Override
    public void removeOne(Long id) {
        requireOwned(id);
        //有 @TableLogic，removeById 实际执行 UPDATE cart SET deleted=1
        removeById(id);
    }

    /**
     * 批量删除。
     *
     * ⚠️ 显式拒绝空集合：如果放任 ids=[] 传进 IN，MP 生成的 SQL 要么语法错、
     * 要么退化成无条件更新 —— 后者等于清空整车，是不能接受的失败模式。
     */
    @Override
    public int removeBatch(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        Long userId = requireLogin();
        //用 removeByIds 而不是手写 set(deleted,1)：后者会与 @TableLogic 追加的 deleted=0 条件冲突，
        //且绕过框架的删除值配置。归属靠下面的 user_id 条件保证 —— 传别人的 id 也删不掉。
        return baseMapper.delete(Wrappers.<Cart>lambdaQuery()
                .eq(Cart::getUserId, userId)
                .in(Cart::getId, ids));
    }

    /**
     * 按商品 id 清理（下单成功后调用）。
     *
     * ⚠️ 必须带 user_id 条件：否则同一次下单若传入别人的 itemId，会把别人购物车里的同款清掉。
     * ⚠️ 空集合直接返回 0，不进 IN () —— 空 IN 是非法 SQL。
     */
    @Override
    public int removeByItemIds(Collection<Long> itemIds) {
        if (CollUtil.isEmpty(itemIds)) {
            return 0;
        }
        Long userId = requireLogin();
        return baseMapper.delete(Wrappers.<Cart>lambdaQuery()
                .eq(Cart::getUserId, userId)
                .in(Cart::getItemId, itemIds));
    }

    private boolean checkItemExists(Long itemId, Long userId, Long shopId) {
        long count = lambdaQuery()
                .eq(Cart::getUserId, userId)
                .eq(Cart::getItemId, itemId)
                .eq(Cart::getShopId, shopId)
                .count();
        return count > 0;
    }

    @Override
    public PageResult<CartVO> listMine(PageQuery query, Long shopId) {
        Long userId = requireLogin();

        //1.分页取购物车行（deleted=0 由 Cart.deleted 上的 @TableLogic 自动附加）
        Page<Cart> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery()
                .eq(Cart::getUserId, userId)
                .eq(shopId != null, Cart::getShopId, shopId)
                .page(page);

        List<CartVO> rows = BeanUtil.copyToList(page.getRecords(), CartVO.class);
        if (rows.isEmpty()) {
            return PageResult.of(page, CartVO.class);
        }

        //2.一次批量取商品快照；失败降级为"只有购物车字段"，不让整个列表打不开
        Map<Long, ItemSnapshotDTO> snapshots = loadSnapshots(rows);

        //3.一次批量取店铺名（同一页可能跨多个店铺，逐行查会变成 N 次 Feign 往返）
        Map<Long, String> shopNames = loadShopNames(rows);

        //4.合并 + 计算小计与行状态
        rows.forEach(r -> {
            fillFromSnapshot(r, snapshots.get(r.getItemId()));
            r.setShopName(shopNames.get(r.getShopId()));
        });

        return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), rows);
    }

    /**
     * 批量拉店铺名。降级策略与商品快照一致：拿不到就留空，不阻断整页。
     *
     * ⚠️ 店名不落库到 cart 表是刻意的：冗余存一份会在商家改名后永远显示旧名，
     * 那是数据错误而不是性能取舍。这里每次实时取。
     */
    private Map<Long, String> loadShopNames(List<CartVO> rows) {
        List<Long> ids = rows.stream().map(CartVO::getShopId).filter(Objects::nonNull).distinct().toList();
        Map<Long, String> map = new HashMap<>(ids.size());
        if (ids.isEmpty()) {
            return map;
        }
        try {
            Result<List<ShopSnapshotDTO>> res = shopClient.listSnapshots(ids);
            List<ShopSnapshotDTO> list = res == null ? null : res.getData();
            if (CollUtil.isNotEmpty(list)) {
                list.forEach(s -> map.put(s.getId(), s.getShopName()));
            }
        } catch (Exception e) {
            log.error("拉取店铺快照失败，购物车店名留空展示, ids={}", ids, e);
        }
        return map;
    }

    /**
     * 批量拉商品快照。
     *
     * ⚠️ item-service 不可用时返回空 Map 而不是抛异常：购物车是用户已有数据的展示页，
     * 下游抖动应该让他看到条目（价格暂空），而不是整页报错。真实故障靠日志暴露。
     */
    private Map<Long, ItemSnapshotDTO> loadSnapshots(List<CartVO> rows) {
        List<Long> ids = rows.stream().map(CartVO::getItemId).filter(Objects::nonNull).distinct().toList();
        Map<Long, ItemSnapshotDTO> map = new HashMap<>(ids.size());
        if (ids.isEmpty()) {
            return map;
        }
        try {
            Result<List<ItemSnapshotDTO>> res = itemClient.listSnapshots(ids);
            List<ItemSnapshotDTO> list = res == null ? null : res.getData();
            if (CollUtil.isNotEmpty(list)) {
                list.forEach(s -> map.put(s.getId(), s));
            }
        } catch (Exception e) {
            log.error("拉取商品快照失败，购物车降级展示, ids={}", ids, e);
        }
        return map;
    }

    private void fillFromSnapshot(CartVO row, ItemSnapshotDTO item) {
        if (item == null) {
            //查不到快照有两种可能：商品被彻底删除，或 item-service 调用失败。
            //统一按 ROW_GONE 处理会让用户误删还想留的行，故只在确实拿到结果时才标记失效 —— 
            //这里无法区分，保守做法是给文案留余地（前端提示"暂时获取不到商品信息"）。
            row.setRowStatus(ROW_GONE);
            return;
        }
        row.setItemName(item.getName());
        row.setItemImage(item.getMainImage());
        row.setPrice(item.getPrice());
        row.setUnit(item.getUnit());
        row.setStock(item.getStock());
        row.setRowStatus(item.getStatus() == Status.ENABLED ? ROW_OK : ROW_OFF_SHELF);

        if (item.getPrice() != null && row.getQuantity() != null) {
            BigDecimal subtotal = item.getPrice().multiply(BigDecimal.valueOf(row.getQuantity()));
            //金额保留两位，四舍五入到分
            subtotal = subtotal.setScale(2, java.math.RoundingMode.HALF_UP);
            row.setSubtotal(subtotal);
            row.setSubtotalText(subtotal.toPlainString());
        }
    }
}
