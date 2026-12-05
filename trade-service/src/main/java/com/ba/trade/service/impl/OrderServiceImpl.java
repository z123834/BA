package com.ba.trade.service.impl;

import com.ba.api.client.CartClient;
import com.ba.api.client.ItemClient;
import com.ba.api.client.ShopClient;
import com.ba.api.client.UserClient;
import com.ba.api.client.VoucherClient;
import com.ba.api.domain.AddressSnapshotDTO;
import com.ba.api.domain.CheckoutOrderDTO;
import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.domain.ShopMetricsDTO;
import com.ba.api.domain.ShopSnapshotDTO;
import com.ba.api.domain.UserVoucherSnapshotDTO;
import com.ba.api.dto.ItemDTO;
import com.ba.api.dto.OrderDetailDTO;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.OrderStatus;
import com.ba.common.enums.Status;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import com.ba.trade.domain.dto.OrderFormDTO;
import com.ba.trade.domain.po.Order;
import com.ba.trade.domain.po.OrderDetail;
import com.ba.trade.domain.po.OrderLogistics;
import com.ba.trade.domain.po.SeckillMsg;
import com.ba.trade.domain.vo.OrderVO;
import com.ba.trade.mapper.OrderMapper;
import com.ba.trade.service.IOrderDetailService;
import com.ba.trade.service.IOrderLogisticsService;
import com.ba.trade.service.IOrderService;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order> implements IOrderService {

    private final ItemClient itemClient;

    private final CartClient cartClient;

    private final IOrderDetailService detailService;

    private final IOrderLogisticsService logisticsService;

    private final UserClient userClient;

    private final ShopClient shopClient;

    private final VoucherClient voucherClient;

    private final RabbitTemplate rabbitTemplate;


    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<Long> createOrder(OrderFormDTO orderFormDTO) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }

        //1.参数校验：明细为空会让后面的 toMap 产出空集合，最终生成非法 IN () SQL
        List<OrderDetailDTO> detailDTOS = orderFormDTO.getDetails();
        if (CollUtil.isEmpty(detailDTOS)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        //重复 itemId 会让 Collectors.toMap 抛 IllegalStateException，必须先归并数量
        Map<Long, Integer> itemNumMap = new LinkedHashMap<>();
        for (OrderDetailDTO d : detailDTOS) {
            if (d.getItemId() == null || d.getNum() == null || d.getNum() <= 0) {
                throw new CommonException(ExceptionEnum.FORMAT_ERROR);
            }
            itemNumMap.merge(d.getItemId(), d.getNum(), Integer::sum);
        }

        //2.查商品快照（服务端定价的唯一来源）
        List<ItemDTO> items = itemClient.queryItemByIds(itemNumMap.keySet());
        if (CollUtil.isEmpty(items) || items.size() < itemNumMap.size()) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }
        //下架商品不能下单：购物车里可能留着已下架的条目，用户仍能提交
        for (ItemDTO item : items) {
            if (item.getStatus() != Status.ENABLED) {
                log.warn("含下架商品, itemId={}", item.getId());
                throw new CommonException(ExceptionEnum.FORMAT_ERROR);
            }
        }

        //3.收货地址快照。⚠️ 必须复制而不是引用 addressId：
        //  用户事后改默认地址，不能影响已下单的收货地
        OrderLogistics logisticsTemplate = buildLogistics(orderFormDTO.getAddressId(), customerId);

        //4.按店铺分组拆单（先算出各店金额，锁券要在落库前知道抵扣记到哪一单）
        Map<Long, List<ItemDTO>> byShop = items.stream()
                .collect(Collectors.groupingBy(ItemDTO::getShopId, LinkedHashMap::new, Collectors.toList()));

        //抵扣记在哪一店 → 哪一单，落库时才知道（订单 id 此刻已生成），所以在这里建映射。
        //没用券时 map 为空，行为与原来完全一致
        Map<Long, Long> voucherByShop = new java.util.HashMap<>();

        //5.锁券 —— 放在扣库存之前：锁不上直接抛异常整单中止，不产生"库存扣了单没下成"的补偿负担。
        //  试算与 createOrder 用同一份 details、同一套算法，shopId 对齐；两次价格之间可能变动，
        //  所以抵扣以这里重新试算的结果为准，前端展示的 discountAmount 只是预览。
        Map<Long, BigDecimal> discounts = new java.util.HashMap<>();
        if (orderFormDTO.getUserVoucherId() != null) {
            List<CheckoutOrderDTO> calc = byShop.entrySet().stream().map(e -> {
                CheckoutOrderDTO dto = new CheckoutOrderDTO();
                dto.setShopId(e.getKey());
                dto.setTotalFee(sumFee(e.getValue(), itemNumMap));
                dto.setItemIds(e.getValue().stream().map(ItemDTO::getId).toList());
                dto.setCategoryIds(e.getValue().stream()
                        .map(ItemDTO::getCategoryId).filter(java.util.Objects::nonNull).distinct().toList());
                return dto;
            }).toList();
            Result<List<CheckoutOrderDTO>> lockRes = voucherClient.lock(orderFormDTO.getUserVoucherId(), calc);
            if (lockRes == null || CollUtil.isEmpty(lockRes.getData())) {
                throw new CommonException(ExceptionEnum.VOUCHER_NOT_FOUND);
            }
            for (CheckoutOrderDTO o : lockRes.getData()) {
                if (o.getDiscountAmount() != null && o.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
                    discounts.put(o.getShopId(), o.getDiscountAmount());
                    voucherByShop.put(o.getShopId(), o.getUserVoucherId());
                }
            }
        }

        //6.扣库存 —— 放在落库之前，任一不足由 deductStock 内部补偿回滚
        List<OrderDetailDTO> deductItems = items.stream().map(i -> {
            OrderDetailDTO d = new OrderDetailDTO();
            d.setItemId(i.getId());
            d.setNum(itemNumMap.get(i.getId()));
            return d;
        }).toList();
        itemClient.deductStock(deductItems);

        List<Long> orderIds = new ArrayList<>(byShop.size());
        List<Long> allItemIds = new ArrayList<>();
        for (Map.Entry<Long, List<ItemDTO>> entry : byShop.entrySet()) {
            List<ItemDTO> shopItems = entry.getValue();

            Order order = new Order();
            order.setUserId(customerId);
            //店铺归属落主表：商家端列表按 shop_id 直查，不用每页都从明细反推
            order.setShopId(entry.getKey());
            order.setStatus(OrderStatus.UNPAID);
            order.setPostFee(BigDecimal.ZERO);
            //券记在哪一单：核销回调只带 orderId，靠这列反查 user_voucher（不跨库 join）
            order.setUserVoucherId(voucherByShop.get(entry.getKey()));
            //应付 = 商品额 - 该店分摊到的抵扣（平台券只记在最大那一单，其余单无抵扣项）。
            //不为负兜底 max(0)：券侧已保证 discount ≤ 该单金额，出现负数说明两边算价不一致，宁可暴露也别静默吞掉
            BigDecimal fee = sumFee(shopItems, itemNumMap).subtract(discounts.getOrDefault(entry.getKey(), BigDecimal.ZERO));
            order.setTotalFee(fee);
            save(order);

            detailService.saveBatch(buildDetails(order.getId(), shopItems, itemNumMap));

            //每店一条物流记录：拆单后各单独立发货
            OrderLogistics logistics = new OrderLogistics();
            BeanUtil.copyProperties(logisticsTemplate, logistics);
            logistics.setOrderId(order.getId());
            logisticsService.save(logistics);

            shopItems.forEach(i -> allItemIds.add(i.getId()));
            orderIds.add(order.getId());
        }

        //7.清购物车：按商品 id 清（cart 行 id 不在这里，旧实现传错维度）
        //  放在事务末尾：前面任何一步失败都会回滚，不会"单没下成但购物车被清空"
        cartClient.removeByItemIds(allItemIds);

        log.info("下单成功, customerId={}, orderIds={}", customerId, orderIds);
        return orderIds;
    }

    /** 单店金额合计：price × num，保留两位（元） */
    private BigDecimal sumFee(List<ItemDTO> items, Map<Long, Integer> numMap) {
        BigDecimal total = BigDecimal.ZERO;
        for (ItemDTO item : items) {
            Integer num = numMap.get(item.getId());
            total = total.add(item.getPrice().multiply(BigDecimal.valueOf(num)));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 标记订单已支付。
     *
     * ⚠️ 必须带 status 前置条件：支付回调会重试，无条件更新会把已取消(5)的订单
     * 改成已付款(2)，或让 pay_time 被反复覆盖。affected=0 说明状态已被别的请求推进，
     * 属正常幂等，不报错。
     */
    @Override
    public void markOrderPaySuccess(Long orderId) {
        boolean updated = lambdaUpdate()
                .eq(Order::getId, orderId)
                .eq(Order::getStatus, OrderStatus.UNPAID)
                .set(Order::getStatus, OrderStatus.PAID_UNSHIPPED)
                .set(Order::getPayTime, LocalDateTime.now())
                .update();
        if (!updated) {
            log.warn("订单状态未推进（可能已支付或已取消）, orderId={}", orderId);
            return;   //重复回调/已取消的单都不该再动券，券侧的 use 本身也幂等，这里少跑一次跨服务调用
        }

        //核销：只有"真正推进了状态"的这一笔才把券从锁定(2)改成已使用(3)。
        //失败不回滚订单（钱已扣、单已付款是事实），只记日志 —— 券卡在 2 可人工修复，
        //反过来若在这里抛异常，会把已成功的支付回滚成"没付成功但余额已扣"，更糟。
        Order order = getById(orderId);
        if (order != null && order.getUserVoucherId() != null) {
            try {
                voucherClient.use(order.getUserVoucherId(), orderId);
            } catch (Exception e) {
                log.error("券核销失败待人工处理, userVoucherId={}, orderId={}", order.getUserVoucherId(), orderId, e);
            }
        }
    }

    /** 取地址并转成待复制的模板；地址不属于本人时报错，避免寄到别人那里 */
    private OrderLogistics buildLogistics(Long addressId, Long customerId) {
        if (addressId == null) {
            throw new CommonException(ExceptionEnum.ADDRESS_NOT_FOUND);
        }
        //user-service 不依赖 ba-api，它的内部接口返回自己的 Address PO；
        //这里按字段名映射成快照，避免为了一个返回值给 user-service 加新依赖
        Result<Map<String, Object>> res = userClient.getAddressById(addressId);
        Map<String, Object> data = res == null ? null : res.getData();
        if (data == null) {
            throw new CommonException(ExceptionEnum.ADDRESS_NOT_FOUND);
        }
        AddressSnapshotDTO address = BeanUtil.toBean(data, AddressSnapshotDTO.class);
        //归属校验放在这里而不是 user-service：那边接口不猜身份，谁调用都要自己证明
        if (!customerId.equals(address.getUserId())) {
            throw new CommonException(ExceptionEnum.ADDRESS_NOT_FOUND);
        }
        OrderLogistics l = new OrderLogistics();
        l.setContact(address.getContact());
        l.setMobile(address.getMobile());
        l.setProvince(address.getProvince());
        l.setCity(address.getCity());
        l.setTown(address.getTown());
        l.setStreet(address.getStreet());
        return l;
    }

    /**
     * 核算应付总额。支付服务在扣款前调用，金额以订单表为准。
     *
     * ⚠️ 只统计未付款(1)的订单：已支付的重复请求不应再收一次钱；
     * 已取消(5)的也不该出现在待付列表里。过滤后若数量对不上说明有单据状态异常。
     */
    @Override
    public BigDecimal sumTotalFee(Collection<Long> orderIds) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        if (CollUtil.isEmpty(orderIds)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        List<Order> orders = lambdaQuery()
                .in(Order::getId, new java.util.HashSet<>(orderIds))
                .eq(Order::getUserId, customerId)          //归属校验：不能拿别人的订单算钱
                .eq(Order::getStatus, OrderStatus.UNPAID)
                .list();

        //少一条就说明有单据不属于本人、或已支付/已取消 —— 宁可拒绝支付也不能算错金额
        if (orders.size() != orderIds.size()) {
            log.warn("订单状态或归属异常, customerId={}, 请求={}笔, 有效={}笔",
                    customerId, orderIds.size(), orders.size());
            throw new CommonException(ExceptionEnum.NO_PERMISSIONS);
        }

        return orders.stream().map(Order::getTotalFee)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 结算试算（券服务经 Feign 调用，确认订单页进入时）。与 createOrder 前半段同源：
     * 归并数量 → 查商品快照 → 校验上架 → 按店分组 → 每组算金额。区别是不落库、不扣库存。
     */
    @Override
    public List<CheckoutOrderDTO> tryCalculate(List<OrderDetailDTO> details) {
        if (CustomerContext.getCustomerId() == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        if (CollUtil.isEmpty(details)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        Map<Long, Integer> itemNumMap = new LinkedHashMap<>();
        for (OrderDetailDTO d : details) {
            if (d.getItemId() == null || d.getNum() == null || d.getNum() <= 0) {
                throw new CommonException(ExceptionEnum.FORMAT_ERROR);
            }
            itemNumMap.merge(d.getItemId(), d.getNum(), Integer::sum);
        }

        //定价唯一来源仍是商品表；试算阶段含下架品不报错（createOrder 会拒），只影响该单能否用券
        List<ItemDTO> items = itemClient.queryItemByIds(itemNumMap.keySet());
        if (CollUtil.isEmpty(items)) {
            return List.of();
        }

        Map<Long, List<ItemDTO>> byShop = items.stream()
                .collect(Collectors.groupingBy(ItemDTO::getShopId, LinkedHashMap::new, Collectors.toList()));
        return byShop.entrySet().stream().map(e -> {
            CheckoutOrderDTO dto = new CheckoutOrderDTO();
            dto.setShopId(e.getKey());
            dto.setTotalFee(sumFee(e.getValue(), itemNumMap));
            dto.setItemIds(e.getValue().stream().map(ItemDTO::getId).toList());
            dto.setCategoryIds(e.getValue().stream()
                    .map(ItemDTO::getCategoryId).filter(java.util.Objects::nonNull).distinct().toList());
            return dto;
        }).toList();
    }

    /**
     * 我的订单分页列表。
     *
     * ⚠️ userId 条件不可省：id 是自增/雪花，少了这个过滤就能靠猜别人的 orderId 看到别人订单。
     * ⚠️ status 用条件式 eq：传了无法识别的 code（of() 返回 null）时不加该条件，
     *    而不是生成 status = null 查出空列表 —— 后者会让"前端传乱码"表现为"用户没有订单"。
     */
    @Override
    public PageResult<OrderVO> pageMyOrders(PageQuery query, OrderStatus status) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }

        Page<Order> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery()
                .eq(Order::getUserId, customerId)
                .eq(status != null, Order::getStatus, status)
                .page(page);

        //逐条转 VO：BeanUtil 会把 OrderStatus 正确带到 OrderVO.status（两边同为枚举）
        List<OrderVO> list = page.getRecords().stream().map(o -> {
            OrderVO vo = new OrderVO();
            BeanUtil.copyProperties(o, vo);
            return vo;
        }).toList();

        //一次批量取本页所有订单的明细，再按 orderId 归组 —— 逐单查会变成 N+1（一页 10 单就是 10 次查询）
        fillListSummaries(list);

        return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), list);
    }

    /**
     * 列表摘要：首件商品名称/主图 + 件数。
     *
     * ⚠️ 只查本页订单的明细，且一次 IN 完成；排序按 id 升序保证"首件"是用户加购顺序的第一条，
     *    而不是数据库随机返回的那条。
     */
    private void fillListSummaries(List<OrderVO> list) {
        if (list.isEmpty()) {
            return;
        }
        List<Long> orderIds = list.stream().map(OrderVO::getId).toList();

        List<OrderDetail> details = detailService.lambdaQuery()
                .in(OrderDetail::getOrderId, orderIds)
                .orderByAsc(OrderDetail::getId)
                .list();

        //按 orderId 归组；同一单的明细已按 id 升序，取第一条即"首件"
        Map<Long, List<OrderDetail>> grouped = details.stream()
                .collect(Collectors.groupingBy(OrderDetail::getOrderId, LinkedHashMap::new, Collectors.toList()));

        //orderId -> 首件 itemId。⚠️ 必须是方法内的局部变量并作为参数传递：
        //本类是单例 bean，写成实例字段会让并发请求互相覆盖，导致 A 用户看到 B 用户的商品图。
        Map<Long, Long> firstItemIds = new HashMap<>(list.size());

        list.forEach(vo -> {
            List<OrderDetail> ds = grouped.get(vo.getId());
            if (CollUtil.isEmpty(ds)) {
                vo.setItemCount(0);
                return;
            }
            OrderDetail first = ds.get(0);
            vo.setFirstName(first.getName());
            vo.setItemCount(ds.size());
            firstItemIds.put(vo.getId(), first.getItemId());
        });

        //图片口径与详情接口一致：走 item-service 拿完整 URL，不返回裸 objectName
        refreshListImages(list, firstItemIds);
    }

    /**
     * 商家端本店订单分页。查询路径就是 order.shop_id（建单时落的主表列），
     * 不再从 order_detail 反推 orderId —— 那在订单量上来后会退化成 IN 几千个 id。
     */
    @Override
    public PageResult<OrderVO.ShopOrderVO> pageShopOrders(PageQuery query, OrderStatus status) {
        Long shopId = shopClient.getShopId().getData();
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }

        Page<Order> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery()
                .eq(Order::getShopId, shopId)
                .eq(status != null, Order::getStatus, status)
                .page(page);

        List<OrderVO.ShopOrderVO> list = page.getRecords().stream().map(o -> {
            OrderVO.ShopOrderVO vo = new OrderVO.ShopOrderVO();
            BeanUtil.copyProperties(o, vo);
            return vo;
        }).toList();
        if (list.isEmpty()) {
            return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), list);
        }

        //1.明细一次查全并按单归组（同顾客端策略，避免 N+1）。
        //  按 shop_id 过滤只留本店条目：一店一单是拆单约定，正常恰好等于全部明细；
        //  历史单主表 shop_id 为 NULL 也没关系——列表本来就查不出它们（WHERE shop_id=?），
        //  等新列回填存量数据后自然一致
        List<Long> orderIds = list.stream().map(OrderVO.ShopOrderVO::getId).toList();
        Map<Long, List<OrderDetail>> grouped = detailService.lambdaQuery()
                .in(OrderDetail::getOrderId, orderIds)
                .eq(OrderDetail::getShopId, shopId)
                .orderByAsc(OrderDetail::getId)
                .list().stream()
                .collect(Collectors.groupingBy(OrderDetail::getOrderId));

        //2.物流一对一（拆单后每店一条，直接按 orderId 取）
        Map<Long, OrderLogistics> logisticsMap = logisticsService.lambdaQuery()
                .in(OrderLogistics::getOrderId, orderIds)
                .list().stream()
                .collect(Collectors.toMap(OrderLogistics::getOrderId, l -> l, (a, b) -> a));

        list.forEach(vo -> {
            List<OrderDetail> ds = grouped.getOrDefault(vo.getId(), List.of());
            List<OrderVO.OrderDetailVO> dvs = ds.stream().map(d -> {
                OrderVO.OrderDetailVO dv = new OrderVO.OrderDetailVO();
                BeanUtil.copyProperties(d, dv);
                return dv;
            }).toList();
            vo.setDetails(dvs);
            vo.setItemCount(dvs.size());
            OrderLogistics l = logisticsMap.get(vo.getId());
            if (l != null) {
                //商家版收货信息：手机号中间四位打码。列表整页展示顾客真实手机号是批量泄露面，
                //发货要用的完整号码由详情接口按单给（detailOfShop）
                vo.setLogistics(toMaskedLogistics(l));
            }
        });

        //3.图片必须实时刷 URL：order_detail.image 存的是裸 objectName（契约：库存 key、出口拼 URL），
        //  直接吐给前端会被当相对路径解析成破图 —— 这就是商家列表图片没有完整路径的根因。
        Map<Long, Long> firstItemIds = new HashMap<>(list.size());
        Map<Long, String> picUrls = loadShopItemPicUrls(list);
        list.forEach(vo -> {
            if (CollUtil.isNotEmpty(vo.getDetails())) {
                OrderVO.OrderDetailVO first = vo.getDetails().get(0);
                vo.setFirstName(first.getName());
                vo.setFirstImage(picUrls.get(first.getItemId()));
            }
        });
        //明细行图片同样换成完整 URL；查不到的置 null 走占位图，绝不保留裸 key
        list.forEach(vo -> vo.getDetails().forEach(d ->
                d.setImage(picUrls.getOrDefault(d.getItemId(), null))));

        return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), list);
    }

    /** 商家版收货信息：手机号脱敏（列表用）。详情接口给完整号码 —— 发货要真实号，见 detailOfShop */
    private OrderVO.ShopLogisticsVO toMaskedLogistics(OrderLogistics l) {
        OrderVO.ShopLogisticsVO lv = new OrderVO.ShopLogisticsVO();
        BeanUtil.copyProperties(l, lv);
        lv.setMobile(cn.hutool.core.util.DesensitizedUtil.mobilePhone(l.getMobile()));
        return lv;
    }

    @Override
    public ShopMetricsDTO shopMetrics(Long shopId, int days) {
        LocalDateTime from = LocalDateTime.now().minusDays(Math.max(1, Math.min(days, 365)));

        //1.按状态一次聚合出订单数与金额（替代逐状态 count 的 N 次查询）
        ShopMetricsDTO m = new ShopMetricsDTO();
        m.setFrom(from.toLocalDate().toString());
        m.setTo(java.time.LocalDate.now().toString());
        int orderCount = 0, pendingShip = 0, unpaid = 0, cancelled = 0;
        BigDecimal sales = BigDecimal.ZERO;
        for (com.ba.trade.mapper.OrderMapper.StatusCountRow row : baseMapper.countByStatus(shopId, from)) {
            //脏状态值（表里出现枚举外的 code）→ status=null，计入成交但不归入任何细分桶
            OrderStatus st = row.getStatus();
            int cnt = row.getCnt() == null ? 0 : row.getCnt();
            BigDecimal amount = row.getAmount() == null ? BigDecimal.ZERO : row.getAmount();
            if (st == OrderStatus.UNPAID) {
                unpaid = cnt;
            } else if (st == OrderStatus.CANCELLED) {
                cancelled = cnt;
            } else {
                //2~4、6 都是"钱已收到"的成交口径；5 取消不计销售额
                orderCount += cnt;
                sales = sales.add(amount);
                if (st == OrderStatus.PAID_UNSHIPPED) {
                    pendingShip = cnt;
                }
            }
        }
        m.setOrderCount(orderCount);
        m.setSalesAmount(sales.setScale(2, RoundingMode.HALF_UP));
        m.setPendingShipCount(pendingShip);
        m.setUnpaidCount(unpaid);
        m.setCancelledCount(cancelled);
        m.setAvgOrderFee(orderCount == 0 ? BigDecimal.ZERO
                : sales.divide(BigDecimal.valueOf(orderCount), 2, RoundingMode.HALF_UP));

        //2.Top 商品（同时得到售出件数合计）
        List<com.ba.trade.mapper.OrderMapper.ItemSalesRow> tops = baseMapper.topItems(shopId, from);
        List<ShopMetricsDTO.TopItem> topItems = new ArrayList<>(tops.size());
        int sold = 0;
        for (com.ba.trade.mapper.OrderMapper.ItemSalesRow t : tops) {
            ShopMetricsDTO.TopItem ti = new ShopMetricsDTO.TopItem();
            ti.setName(t.getName());
            ti.setNum(t.getNum() == null ? 0 : t.getNum());
            ti.setAmount((t.getAmount() == null ? BigDecimal.ZERO : t.getAmount())
                    .setScale(2, RoundingMode.HALF_UP));
            topItems.add(ti);
            sold += ti.getNum();
        }
        m.setTopItems(topItems);
        m.setSoldItems(sold);

        //3.券维度：applied_amount 在 ba-voucher 库，跨库不能 join。
        //  本期只给"用了券的订单数"，抵扣总额留空由分析侧降级处理 ——
        //  宁可少一个维度，也不要为了省一次调用把别人的数据口径猜错
        m.setVoucherOrderCount(Math.toIntExact(lambdaQuery()
                .eq(Order::getShopId, shopId)
                .ge(Order::getCreateTime, from)
                .isNotNull(Order::getUserVoucherId)
                .count()));
        return m;
    }

    @Override
    public Long createSeckillOrder(Long addressId, Long itemId) {
        //1.redis预扣，一人一单
        //  trade 只编排：Feign 调 item 的 Lua 接口，与 deductStock 同构。
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        Result<Integer> res = itemClient.seckillPreDeduct(itemId, customerId);
        int r = (res == null || res.getData() == null) ? 1 : res.getData();
        //2.判断结果：0 有资格；1 售罄/未预热；2 重复抢购
        if (r == 1) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_ENOUGH);
        }
        if (r == 2) {
            throw new CommonException(ExceptionEnum.ITEM_PURCHASED);
        }
        //3.生成订单号，异步落库
        long orderId = IdWorker.getId();
        SeckillMsg msg = new SeckillMsg();
        msg.setItemId(itemId);
        msg.setAddressId(addressId);
        msg.setOrderId(orderId);
        msg.setCustomerId(customerId);
        try {
            rabbitTemplate.convertAndSend("seckillOrder.direct", "createOrder", msg);
        } catch (Exception e) {
            //发送失败 = Redis 名额已占但订单永远不会生成。必须就地回补，
            //否则该顾客被一人一份锁死、库存凭空少一件 —— 只 log 不回补是漏账
            log.error("秒杀消息投递失败，回补预扣, orderId={}", orderId, e);
            try {
                itemClient.seckillRestore(itemId, customerId);
            } catch (Exception re) {
                log.error("回补也失败，需人工核对 seckill:{stock/order}:{} itemId={} customerId={}",
                        itemId, itemId, customerId, re);
            }
            throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
        }
        //4.返回订单号
        return orderId;

    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void SeckillOrder(SeckillMsg msg) {
        //0.幂等前置闸：预生成 id 已存在 = 消息重放，直接吞掉。
        //  （兜底还有第4步 INSERT 主键冲突 —— 双保险，但先查一次能少打一条必然失败的 INSERT）
        if (getById(msg.getOrderId()) != null) {
            log.warn("秒杀消息重复消费，忽略, orderId={}", msg.getOrderId());
            return;
        }

        //1.查商品并校验活动仍有效（价格以 DB 为准，绝不采信消息里可能过期的金额）
        List<ItemDTO> items = itemClient.queryItemByIds(List.of(msg.getItemId()));
        ItemDTO item = CollUtil.isEmpty(items) ? null : items.get(0);
        if (item == null || item.getStatus() != Status.ENABLED) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);   //下架/删除 → 走回补
        }

        //2.DB 双扣（stock+seckill_stock 同条 UPDATE，最后一道防线）。
        Result<Integer> deducted = itemClient.deductSeckillStock(msg.getItemId());
        if (deducted == null || deducted.getData() == null || deducted.getData() == 0) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_ENOUGH);
        }

        //3.地址快照（复用普通下单逻辑，归属校验一字不改）
        OrderLogistics logisticsTemplate = buildLogistics(msg.getAddressId(), msg.getCustomerId());

        //4.订单头：id 用预生成值（幂等的根），金额存限量价
        Order order = new Order();
        order.setId(msg.getOrderId());
        order.setUserId(msg.getCustomerId());
        order.setShopId(item.getShopId());
        order.setStatus(OrderStatus.UNPAID);
        order.setPostFee(BigDecimal.ZERO);
        BigDecimal seckillPrice = item.getSeckillPrice();
        if (seckillPrice == null) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);   //活动已被取消
        }
        order.setTotalFee(seckillPrice.setScale(2, RoundingMode.HALF_UP));
        save(order);

        //5.明细：数量固定 1；price 覆盖成限量价 —— 历史账单必须记成交价而非原价
        Map<Long, Integer> numMap = Map.of(msg.getItemId(), 1);
        ItemDTO priceView = new ItemDTO();
        BeanUtil.copyProperties(item, priceView);
        priceView.setPrice(seckillPrice);
        detailService.saveBatch(buildDetails(order.getId(), List.of(priceView), numMap));

        //6.物流快照
        OrderLogistics logistics = new OrderLogistics();
        BeanUtil.copyProperties(logisticsTemplate, logistics);
        logistics.setOrderId(order.getId());
        logisticsService.save(logistics);

        log.info("秒杀落单成功, orderId={}, itemId={}, customerId={}",
                msg.getOrderId(), msg.getItemId(), msg.getCustomerId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ship(Long orderId, String logisticsNumber, String logisticsCompany) {
        Long shopId = shopClient.getShopId().getData();
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        if (orderId == null || cn.hutool.core.util.StrUtil.hasBlank(logisticsNumber, logisticsCompany)) {
            //物流单号/公司是发货凭证，缺一个都不该让状态推进 —— 否则顾客端显示"已发货"却查无此单
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        //1.先证明"这单属于本店"。⚠️ 归属走明细表而不是主表列：order.shop_id 存量老单可能还是
        //  NULL（回填窗口），靠它会把真单误判成越权。与 detailOfShop 同一口径。
        boolean mine = detailService.lambdaQuery()
                .eq(OrderDetail::getOrderId, orderId)
                .eq(OrderDetail::getShopId, shopId)
                .exists();
        if (!mine) {
            //不存在与不属于本店同错：不给探测信号
            throw new CommonException(ExceptionEnum.ORDER_NOT_FOUND);
        }

        //2.状态推进：status 前置条件保证并发下只有一个请求能发货成功，重复调用报状态错误
        boolean shipped = lambdaUpdate()
                .eq(Order::getId, orderId)
                .eq(Order::getStatus, OrderStatus.PAID_UNSHIPPED)
                .set(Order::getStatus, OrderStatus.SHIPPED_UNCONFIRMED)
                .set(Order::getConsignTime, LocalDateTime.now())
                .update();
        if (!shipped) {
            throw new CommonException(ExceptionEnum.ORDER_STATUS_ERROR);
        }

        //2.物流单号写入收货记录（一对一，建单时已有行；这里只补两列）
        logisticsService.lambdaUpdate()
                .eq(OrderLogistics::getOrderId, orderId)
                .set(OrderLogistics::getLogisticsNumber, logisticsNumber)
                .set(OrderLogistics::getLogisticsCompany, logisticsCompany)
                .update();

        log.info("商家发货成功, orderId={}, shopId={}, number={}", orderId, shopId, logisticsNumber);
    }

    @Override
    public void confirmReceive(Long orderId) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        if (orderId == null) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        //状态推进带归属与前置条件：只有"自己的、已发货未确认"的单能确认收货。
        //affected=0 一律报状态错误（含重复点击 —— 第二次进来已是4，不该再动 endTime）
        boolean confirmed = lambdaUpdate()
                .eq(Order::getId, orderId)
                .eq(Order::getUserId, customerId)
                .eq(Order::getStatus, OrderStatus.SHIPPED_UNCONFIRMED)
                .set(Order::getStatus, OrderStatus.CONFIRMED)
                .set(Order::getEndTime, LocalDateTime.now())
                .update();
        if (!confirmed) {
            throw new CommonException(ExceptionEnum.ORDER_STATUS_ERROR);
        }
        log.info("顾客确认收货, orderId={}, customerId={}", orderId, customerId);
    }

    @Override
    public OrderVO.ShopOrderVO detailOfShop(Long orderId) {
        Long shopId = shopClient.getShopId().getData();
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        if (orderId == null) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        //1.归属校验走明细表：order_detail.shop_id 是建单时落的权威归属。
        //  ⚠️ 不用 order.shop_id —— 存量老单该列可能还是 NULL（回填前的窗口），靠它会把真单误拒；
        //  也不先查主表再判店：一条 SQL 同时完成"存在+属于本店"，查不到与不属于返回同一个错误，不给探测信号
        List<OrderDetail> myDetails = detailService.lambdaQuery()
                .eq(OrderDetail::getOrderId, orderId)
                .eq(OrderDetail::getShopId, shopId)
                .orderByAsc(OrderDetail::getId)
                .list();
        if (myDetails.isEmpty()) {
            throw new CommonException(ExceptionEnum.ORDER_NOT_FOUND);
        }
        Order order = getById(orderId);
        if (order == null) {
            throw new CommonException(ExceptionEnum.ORDER_NOT_FOUND);
        }

        OrderVO.ShopOrderVO vo = new OrderVO.ShopOrderVO();
        BeanUtil.copyProperties(order, vo);

        //2.明细转 VO + 实时刷图（裸 objectName 绝不外漏，口径与商家列表一致）
        List<OrderVO.OrderDetailVO> dvs = myDetails.stream().map(d -> {
            OrderVO.OrderDetailVO dv = new OrderVO.OrderDetailVO();
            BeanUtil.copyProperties(d, dv);
            return dv;
        }).collect(Collectors.toList());
        vo.setDetails(dvs);
        vo.setItemCount(dvs.size());
        vo.setFirstName(dvs.get(0).getName());
        Map<Long, String> picUrls = loadShopDetailPics(dvs);
        dvs.forEach(d -> d.setImage(picUrls.getOrDefault(d.getItemId(), null)));
        vo.setFirstImage(picUrls.get(dvs.get(0).getItemId()));

        //3.收货信息：详情给完整手机号 —— 商家发货必须能联系顾客；这是按单查看，不是整页批量泄露
        OrderLogistics l = logisticsService.getById(orderId);
        if (l != null) {
            OrderVO.ShopLogisticsVO lv = new OrderVO.ShopLogisticsVO();
            BeanUtil.copyProperties(l, lv);
            vo.setLogistics(lv);
            vo.setLogisticsNumber(l.getLogisticsNumber());
            vo.setLogisticsCompany(l.getLogisticsCompany());
        }

        //4.优惠明细：券的成本由商家承担，所以商家有权看到抵扣额。降级策略同顾客端详情
        if (order.getUserVoucherId() != null) {
            try {
                Result<UserVoucherSnapshotDTO> res = voucherClient.snapshot(order.getUserVoucherId());
                UserVoucherSnapshotDTO snap = res == null ? null : res.getData();
                if (snap != null) {
                    OrderVO.VoucherVO vv = new OrderVO.VoucherVO();
                    BeanUtil.copyProperties(snap, vv);
                    vo.setVoucher(vv);
                }
            } catch (Exception e) {
                log.warn("查询券快照失败，商家订单详情优惠留空, userVoucherId={}", order.getUserVoucherId(), e);
            }
        }

        return vo;
    }

    /** 商家详情的图片批量换取：整单一次调用，失败降级空 Map（图片置 null 走占位图） */
    private Map<Long, String> loadShopDetailPics(List<OrderVO.OrderDetailVO> dvs) {
        List<Long> itemIds = dvs.stream().map(OrderVO.OrderDetailVO::getItemId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        try {
            Result<List<ItemSnapshotDTO>> res = itemClient.listSnapshots(itemIds);
            List<ItemSnapshotDTO> items = res == null ? null : res.getData();
            if (CollUtil.isEmpty(items)) {
                return Map.of();
            }
            Map<Long, String> urls = new HashMap<>(items.size());
            items.forEach(i -> urls.put(i.getId(), i.getMainImage()));
            return urls;
        } catch (Exception e) {
            log.error("拉取商品快照失败，商家订单详情图片留空, itemIds={}", itemIds, e);
            return Map.of();
        }
    }

    /** 商家订单列表的图片：itemId → 完整 URL。数据源 /items/inner/snapshots（已放宽 ANY，
     * 商家身份可调），mainImage 由 item-service 出口拼好公网 URL —— trade 自己没配 OSS，
     * 不能在这里拼（OssTool bean 根本不存在）。失败降级空 Map，图片留 null 走占位图。
     */
    private Map<Long, String> loadShopItemPicUrls(List<OrderVO.ShopOrderVO> list) {
        List<Long> itemIds = list.stream()
                .filter(v -> CollUtil.isNotEmpty(v.getDetails()))
                .flatMap(v -> v.getDetails().stream())
                .map(OrderVO.OrderDetailVO::getItemId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        try {
            Result<List<ItemSnapshotDTO>> res = itemClient.listSnapshots(itemIds);
            List<ItemSnapshotDTO> items = res == null ? null : res.getData();
            if (CollUtil.isEmpty(items)) {
                return Map.of();
            }
            Map<Long, String> urls = new HashMap<>(items.size());
            items.forEach(i -> urls.put(i.getId(), i.getMainImage()));
            return urls;
        } catch (Exception e) {
            log.error("拉取商品快照失败，商家订单列表图片留空, itemIds={}", itemIds, e);
            return Map.of();
        }
    }

    /**
     * 把列表的 firstImage 换成当前商品的完整 URL。
     *
     * ⚠️ 与详情接口同理：商家换图时旧文件会被 cleanupRemovedImages 删掉，
     *    快照 key 是个死链，所以宁可实时取。
     *    查不到或调用失败一律置 null —— 保留裸 key 比 null 更糟：
     *    前端会当相对路径渲染成破图，且无法区分"没图"和"服务异常"。
     */
    private void refreshListImages(List<OrderVO> list, Map<Long, Long> firstItemIds) {
        List<Long> itemIds = firstItemIds.values().stream()
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (itemIds.isEmpty()) {
            list.forEach(vo -> vo.setFirstImage(null));
            return;
        }
        try {
            Result<List<ItemSnapshotDTO>> res = itemClient.listSnapshots(itemIds);
            List<ItemSnapshotDTO> items = res == null ? null : res.getData();
            Map<Long, String> urls = new HashMap<>();
            if (CollUtil.isNotEmpty(items)) {
                items.forEach(s -> urls.put(s.getId(), s.getMainImage()));
            }
            list.forEach(vo -> {
                Long itemId = firstItemIds.get(vo.getId());
                vo.setFirstImage(itemId == null ? null : urls.get(itemId));
            });
        } catch (Exception e) {
            log.error("拉取商品快照失败，订单列表图片留空, itemIds={}", itemIds, e);
            list.forEach(vo -> vo.setFirstImage(null));
        }
    }

    /**
     * 订单详情。归属靠 SQL 条件保证（WHERE id=? AND user_id=?），
     * 不是"先查出来再比"——后者一旦有人改成只查不判就静默越权。
     */
    @Override
    public OrderVO detailOfMine(Long orderId) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        if (orderId == null) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        //1.带归属条件的查询
        Order order = lambdaQuery()
                .eq(Order::getId, orderId)
                .eq(Order::getUserId, customerId)
                .one();
        if (order == null) {
            //不存在与不属于本人都走到这里，返回同一个错误：不给探测订单是否存在的信号
            throw new CommonException(ExceptionEnum.ORDER_NOT_FOUND);
        }

        OrderVO vo = new OrderVO();
        BeanUtil.copyProperties(order, vo);

        //2.明细（快照字段已在表里，无需回查 item-service）
        List<OrderDetail> details = detailService.lambdaQuery()
                .eq(OrderDetail::getOrderId, orderId)
                .list();
        List<OrderVO.OrderDetailVO> detailVos = details.stream().map(d -> {
            OrderVO.OrderDetailVO dv = new OrderVO.OrderDetailVO();
            BeanUtil.copyProperties(d, dv);
            return dv;
        }).collect(Collectors.toList());
        fillShopNames(detailVos);
        //图片走实时快照：库里的 image 是 objectName，而对应文件可能已被商家换图时删除
        fillItemImages(detailVos);
        vo.setDetails(detailVos);

        //3.收货信息（一对一）
        OrderLogistics logistics = logisticsService.getById(orderId);
        if (logistics != null) {
            OrderVO.OrderLogisticsVO lv = new OrderVO.OrderLogisticsVO();
            BeanUtil.copyProperties(logistics, lv);
            vo.setLogistics(lv);
        }

        //4.优惠明细：order.user_voucher_id → 券快照。查不到/服务抖动都只置 null，
        //  详情页主体（商品、金额、地址）不能被一个展示字段拖挂 —— 与 fillShopNames 同一降级策略
        if (order.getUserVoucherId() != null) {
            try {
                Result<UserVoucherSnapshotDTO> res = voucherClient.snapshot(order.getUserVoucherId());
                UserVoucherSnapshotDTO snap = res == null ? null : res.getData();
                if (snap != null) {
                    OrderVO.VoucherVO vv = new OrderVO.VoucherVO();
                    BeanUtil.copyProperties(snap, vv);
                    vo.setVoucher(vv);
                }
            } catch (Exception e) {
                log.warn("查询券快照失败，优惠明细留空, userVoucherId={}", order.getUserVoucherId(), e);
            }
        }

        return vo;
    }

    /**
     * 批量补商品图。复用 ItemClient.listSnapshots —— 它返回的 mainImage 已是完整 URL。
     *
     * ⚠️ 为什么不用 order_detail.image 的快照 key：商家换主图时 cleanupRemovedImages
     *    会删掉旧文件，那个 key 指向的是已经不存在的对象 —— 拼出来也是 404，
     *    "保留历史图片"其实是假象。所以图片只认 item-service 的当前值。
     *    name/price 仍用快照（它们不会因删文件而失效）。
     *
     * ⚠️ 商品被删除或 item-service 不可用时置 null，由前端显示占位图；
     *    不做"回退到快照 key"——那只会把一个破图换成另一个破图。
     */
    private void fillItemImages(List<OrderVO.OrderDetailVO> details) {
        List<Long> itemIds = details.stream().map(OrderVO.OrderDetailVO::getItemId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (itemIds.isEmpty()) {
            return;
        }
        try {
            Result<List<ItemSnapshotDTO>> res = itemClient.listSnapshots(itemIds);
            List<ItemSnapshotDTO> list = res == null ? null : res.getData();
            if (CollUtil.isEmpty(list)) {
                //查不到也要清空：BeanUtil 已从 order_detail 把裸 objectName 拷进 image，
                //留着它前端会当相对路径解析成破图，且比 null 更难判断（见下方 catch 分支同因）
                details.forEach(d -> d.setImage(null));
                return;
            }
            Map<Long, String> images = new HashMap<>(list.size());
            list.forEach(s -> images.put(s.getId(), s.getMainImage()));
            details.forEach(d -> d.setImage(images.get(d.getItemId())));
        } catch (Exception e) {
            log.error("拉取商品快照失败，订单详情图片留空, itemIds={}", itemIds, e);
            //同理：降级时不能保留快照里的裸 key，必须统一置 null 让前端走占位图
            details.forEach(d -> d.setImage(null));
        }
    }

    /**
     * 批量补店名。复用 ShopClient.listSnapshots（购物车已用过同一套降级策略）。
     * 拿不到就留空：详情页宁可少个店名，也不该整页报错。
     */
    private void fillShopNames(List<OrderVO.OrderDetailVO> details) {
        List<Long> shopIds = details.stream().map(OrderVO.OrderDetailVO::getShopId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (shopIds.isEmpty()) {
            return;
        }
        try {
            Result<List<ShopSnapshotDTO>> res = shopClient.listSnapshots(shopIds);
            List<ShopSnapshotDTO> list = res == null ? null : res.getData();
            if (CollUtil.isNotEmpty(list)) {
                Map<Long, String> names = new HashMap<>(list.size());
                list.forEach(s -> names.put(s.getId(), s.getShopName()));
                details.forEach(d -> d.setShopName(names.get(d.getShopId())));
            }
        } catch (Exception e) {
            log.error("拉取店铺快照失败，订单详情店名留空, shopIds={}", shopIds, e);
        }
    }

    private List<OrderDetail> buildDetails(Long orderId, List<ItemDTO> items, Map<Long, Integer> numMap) {
        List<OrderDetail> details = new ArrayList<>(items.size());
        for (ItemDTO item : items) {
            OrderDetail detail = new OrderDetail();
            detail.setOrderId(orderId);
            detail.setItemId(item.getId());
            //shop_id 是 NOT NULL，旧实现漏填会直接插入失败
            detail.setShopId(item.getShopId());
            detail.setNum(numMap.get(item.getId()));
            // ↓ 全部存快照，商品后续改名改价不影响历史订单
            detail.setName(item.getName());
            detail.setSubTitle(item.getSubTitle());
            detail.setPrice(item.getPrice());
            detail.setUnit(item.getUnit());
            //categoryId 列是 varchar（历史原因），这里按字符串存快照
            detail.setCategoryId(item.getCategoryId() == null ? null : String.valueOf(item.getCategoryId()));
            //主图直接存 item 给的原始值。
            // ⚠️ 不要在这里拼/剥 URL：queryItemByIds 走的是 BeanUtils.copyList，
            // 返回的就是 objectName（与库一致）。之前加 ossTool.toObjectName() 有两个问题：
            //   1) trade-service 没有 OSS 配置，注入 OssTool 直接启动失败；
            //   2) toObjectName 对"不是本桶前缀"的值返回 null —— 传进来的本来就是 key，会被抹成 null。
            detail.setImage(item.getMainImage());
            details.add(detail);
        }
        return details;
    }
}
