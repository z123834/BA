package com.ba.voucher.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ba.api.client.ItemClient;
import com.ba.api.client.TradeClient;
import com.ba.api.domain.CategorySnapshotDTO;
import com.ba.api.domain.CheckoutOrderDTO;
import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.domain.UserVoucherSnapshotDTO;
import com.ba.api.dto.OrderDetailDTO;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import com.ba.voucher.domain.po.UserVoucher;
import com.ba.voucher.domain.po.Voucher;
import com.ba.voucher.domain.vo.UserVoucherVO;
import com.ba.voucher.mapper.UserVoucherMapper;
import com.ba.voucher.mapper.VoucherMapper;
import com.ba.voucher.service.IUserVoucherService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.ba.common.constant.RedisConstants.CACHE_VOUCHER_KEY;
import static com.ba.common.constant.RedisConstants.VOUCHER_RECEIVED_KEY;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-15
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserVoucherServiceImpl extends ServiceImpl<UserVoucherMapper, UserVoucher> implements IUserVoucherService {

    private final VoucherMapper voucherMapper;

    private final StringRedisTemplate redisTemplate;

    private final ItemClient itemClient;

    private final TradeClient tradeClient;

    /** 有效期文案格式：到分钟即可，秒对用户没有意义还占宽度 */
    private static final DateTimeFormatter DESC_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Transactional(rollbackFor = Exception.class)
    @Override
    public Void receive(Long id) {
        Long customerId = CustomerContext.getCustomerId();

        //0.已领取标记：领过的人后续请求在 Redis 就被挡掉，一条 SQL 都不执行。
        //  customerId 为 null（拦截器被跳过等异常路径）时不查也不写标记，让它原样落到 DB 报错，
        //  否则 "null" 会被当成一个成员写进 Set 里污染挡板。
        String receivedKey = VOUCHER_RECEIVED_KEY + id;
        if (customerId != null
                && Boolean.TRUE.equals(redisTemplate.opsForSet().isMember(receivedKey, String.valueOf(customerId)))) {
            throw new CommonException(ExceptionEnum.VOUCHER_IS_RECEIVED);
        }

        Voucher voucher = voucherMapper.selectById(id);
        if(voucher == null){
            throw new CommonException(ExceptionEnum.VOUCHER_NOT_FOUND);
        }

        if(Integer.valueOf(1).equals(voucher.getValidType()) && LocalDateTime.now().isAfter(voucher.getEndTime())){
            throw new CommonException(ExceptionEnum.VOUCHER_IS_EXPIRED);
        }
        if(voucher.getStatus() != 1){
            throw new CommonException(ExceptionEnum.TIME_NOT_TRUE);
        }

        //原子扣减：并发下由行锁串行化，最后一张只有一个能成功
        if (voucherMapper.deductStock(id) == 0) {
            throw new CommonException(ExceptionEnum.VOUCHER_NOT_ENOUGH);
        }
        Long shopId = voucher.getShopId();
        String key = CACHE_VOUCHER_KEY + shopId;
        //拷贝
        UserVoucher userVoucher = BeanUtil.copyProperties(voucher, UserVoucher.class);
        //填充字段
        userVoucher.setId(null);//id置空
        userVoucher.setCreateTime(null);
        userVoucher.setUpdateTime(null);
        userVoucher.setStatus(1);
        userVoucher.setUserId(customerId);
        userVoucher.setShopId(shopId);
        userVoucher.setVoucherId(id);
        userVoucher.setReceiveTime(LocalDateTime.now());
        calculation(voucher,userVoucher);
        try {
            save(userVoucher);
        } catch (DuplicateKeyException e) {
            // 绝不能吞掉：吞掉事务就提交了，库存白扣一张。
            // 抛出去让 @Transactional 回滚，刚才扣的库存自动还回去。
            throw new CommonException(ExceptionEnum.VOUCHER_IS_RECEIVED );
        }

        //领取成功才写标记（失败路径走异常 → 事务回滚 → 不会执行到这里）。
        //TTL = max(券到期时间, 7天)：固定日期券过期后标记没意义；RELATIVE 券没有模板截止时间，兜底 7 天自然衰减。
        if (customerId != null) {
            markReceived(receivedKey, customerId, voucher.getEndTime());
        }

        redisTemplate.delete(key);
        return null;
    }

    /**
     * 写已领取标记。Redis 抖动不能连累已经落库成功的领取，所以这里吞异常只记日志 ——
     * 漏写一次的后果只是该用户下次请求多走一遍 DB，由唯一索引继续保证不重复。
     */
    private void markReceived(String key, Long customerId, LocalDateTime endTime) {
        try {
            redisTemplate.opsForSet().add(key, String.valueOf(customerId));
            Duration ttl = (endTime != null && endTime.isAfter(LocalDateTime.now()))
                    ? Duration.between(LocalDateTime.now(), endTime)
                    : Duration.ofDays(7);
            redisTemplate.expire(key, ttl);
        } catch (Exception e) {
            log.warn("写入已领取标记失败, key={}, customerId={}", key, customerId, e);
        }
    }

    private UserVoucher calculation(Voucher voucher,UserVoucher userVoucher) {
        //固定日期的过期时间
        if(voucher.getValidType() == 1){
            userVoucher.setExpireTime(voucher.getEndTime());
        }else if(voucher.getValidType() == 2){
            //计算过期时间
            Integer validDay = voucher.getValidDay();
            userVoucher.setExpireTime(userVoucher.getReceiveTime().plusDays(validDay));
        }
        return userVoucher;
    }

    @Override
    public PageResult<UserVoucherVO> listMine(Integer status, PageQuery query) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }

        //1.查持券。排序刻意不用 PageQuery.toMpPage：sortBy 白名单里没有 expire_time，
        //  传了会被静默忽略；这里用显式 OrderItem，未使用(1)在前、快过期的在前。
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<UserVoucher> page =
                query.toMpPage(
                        com.baomidou.mybatisplus.core.metadata.OrderItem.asc("status"),
                        com.baomidou.mybatisplus.core.metadata.OrderItem.asc("expire_time"));
        lambdaQuery()
                .eq(UserVoucher::getUserId, customerId)
                .eq(status != null, UserVoucher::getStatus, status)
                .page(page);

        List<UserVoucher> records = page.getRecords();
        if (CollUtil.isEmpty(records)) {
            return PageResult.empty();
        }

        //2.批量解析适用范围名字：一次 CATEGORY 名 + 一次 ITEM 快照，绝不在循环里逐张调 Feign
        Map<Long, String> categoryNames = loadCategoryNames(records);
        Map<Long, String> itemNames = loadItemNames(records);

        //3.组装 VO（copyToList 之外补文案与名字列表）
        LocalDateTime now = LocalDateTime.now();
        List<UserVoucherVO> vos = records.stream()
                .map(po -> toVO(po, categoryNames, itemNames, now))
                .toList();

        return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), vos);
    }

    @Override
    public List<UserVoucherVO> getAvailable(List<OrderDetailDTO> details) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        //1.结算试算：金额与商品构成由 trade 按购物项现算（服务端定价），前端传来的任何金额都不可采信。
        //  空入参必须当场报错而不是返回空列表 —— 否则调用方会把"没传商品"误当成"没有可用券"
        if (CollUtil.isEmpty(details)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        Result<List<CheckoutOrderDTO>> res = tradeClient.tryCalculate(details);
        List<CheckoutOrderDTO> orders = res == null ? null : res.getData();
        if (CollUtil.isEmpty(orders)) {
            return List.of();
        }

        //2.取该顾客所有"未使用且没过期"的持券。已锁定(2)的不列 —— 那表示券被别的待支付单占着，
        //  本次结算不该再看到它（防双花在展示层的体现）
        LocalDateTime now = LocalDateTime.now();
        List<UserVoucher> held = lambdaQuery()
                .eq(UserVoucher::getUserId, customerId)
                .eq(UserVoucher::getStatus, 1)
                .gt(UserVoucher::getExpireTime, now)
                .list();
        if (held.isEmpty()) {
            return List.of();
        }

        //3.逐张判定可用性并算抵扣额（纯内存计算，不再发 SQL/Feign）
        List<UserVoucherVO> result = new ArrayList<>(held.size());
        for (UserVoucher uv : held) {
            UserVoucherVO vo = BeanUtil.copyProperties(uv, UserVoucherVO.class);
            judge(vo, uv, orders, now);
            result.add(vo);
        }
        //可用在前、抵扣大的在前 —— 前端可直接把第一条设为默认选中
        result.sort(Comparator
                .comparing((UserVoucherVO v) -> v.getDisabledReason() != null)
                .thenComparing(UserVoucherVO::getDiscountAmount,
                        Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }

    /**
     * 提交订单时锁券（trade 经 Feign 调用）。身份用 user-info 头里的顾客 id ——
     * DefaultFeignConfig 透传了 authorization + user-info，网关不参与这条链路。
     *
     * ⚠️ 前置条件更新 status 1→2 是防双花的正主：并发两笔订单同时锁同一张券，
     * 只有一个 UPDATE 能命中（另一个 affected=0 → 报错回滚）。查询侧的挡板只是省流量。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<CheckoutOrderDTO> lock(Long userVoucherId, List<CheckoutOrderDTO> orders) {
        Long customerId = CustomerContext.getCustomerId();
        if (customerId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        if (CollUtil.isEmpty(orders)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        UserVoucher uv = getById(userVoucherId);
        if (uv == null || !customerId.equals(uv.getUserId())) {
            throw new CommonException(ExceptionEnum.VOUCHER_NOT_FOUND);
        }

        //复用 available 的判定逻辑：造一个临时 VO 装结果，不可用就抛业务异常（下单直接失败，别静默不抵扣）
        UserVoucherVO probe = new UserVoucherVO();
        judge(probe, uv, orders, LocalDateTime.now());
        if (probe.getDiscountAmount() == null) {
            throw new CommonException(ExceptionEnum.VOUCHER_UNUSABLE,
                    StrUtil.blankToDefault(probe.getDisabledReason(), "优惠券不可用"));
        }

        //原子锁定：status 前置条件，抢不到说明这张券已被别的并发请求占用
        boolean locked = lambdaUpdate()
                .eq(UserVoucher::getId, userVoucherId)
                .eq(UserVoucher::getStatus, 1)
                .set(UserVoucher::getStatus, 2)
                .update();
        if (!locked) {
            throw new CommonException(ExceptionEnum.VOUCHER_IS_RECEIVED);
        }

        //记账：抵扣记在判定选中的那一店（平台券=最大金额店），一次 UPDATE 落齐 applied_*。
        //lock_order_id 此时还没有订单 id（trade 先锁券后建单），由核销时补
        lambdaUpdate()
                .eq(UserVoucher::getId, userVoucherId)
                .set(UserVoucher::getAppliedAmount, probe.getDiscountAmount())
                .update();

        //回传每单抵扣额，trade 据此把对应 totalFee 减成应付
        for (CheckoutOrderDTO o : orders) {
            if (o.getShopId().equals(probe.getAppliedShopId())) {
                o.setDiscountAmount(probe.getDiscountAmount());
                o.setUserVoucherId(userVoucherId);
            } else {
                o.setDiscountAmount(BigDecimal.ZERO);
            }
        }
        return orders;
    }

    @Override
    public void use(Long userVoucherId, Long orderId) {
        //条件更新即幂等：只有"锁定中(2)"的券能变已使用(3)。
        //affected=0 有两种情况——重复回调（已是3，什么都不该做）或券已被退回(1)/过期(4)，
        //都不该让支付成功流程失败，只记日志留痕。
        boolean used = lambdaUpdate()
                .eq(UserVoucher::getId, userVoucherId)
                .eq(UserVoucher::getStatus, 2)
                .set(UserVoucher::getStatus, 3)
                .set(UserVoucher::getUseTime, LocalDateTime.now())
                .set(UserVoucher::getLockOrderId, orderId)
                .update();
        if (!used) {
            log.warn("券核销未生效（重复回调或状态已变）, userVoucherId={}, orderId={}", userVoucherId, orderId);
        }
    }

    @Override
    public UserVoucherSnapshotDTO snapshot(Long userVoucherId) {
        UserVoucher uv = getById(userVoucherId);
        if (uv == null) {
            return null;
        }
        //逐字段取而不是 BeanUtil.copy：快照只有 5 个展示字段，
        //整体拷贝会把 scopeRef/expireTime 等内部结构一起漏给交易域
        UserVoucherSnapshotDTO dto = new UserVoucherSnapshotDTO();
        dto.setUserVoucherId(uv.getId());
        dto.setTitle(uv.getTitle());
        dto.setThreshold(uv.getThreshold());
        dto.setActualValue(uv.getActualValue());
        dto.setAppliedAmount(uv.getAppliedAmount());
        return dto;
    }

    /**
     * 判定一张券对本次结算是否可用、抵扣多少。规则与 sql/voucher.sql 头部注释一致：
     *   - 单店券：只作用于 shop_id 匹配的那一单；本批没有该店的单 → 不可用
     *   - 平台券(shopId=null)：门槛按"本次下单总额"判断；抵扣整笔记到金额最大的那一单，
     *     金额相同取 shopId 小的（保证确定性，不随查询顺序漂移）
     *   - discountAmount = min(面额, 目标单金额)，不会出现负账单
     *   - scopeType=CATEGORY/ITEM：订单商品构成里必须至少命中一项
     */
    private void judge(UserVoucherVO vo, UserVoucher uv, List<CheckoutOrderDTO> orders, LocalDateTime now) {
        vo.setValidTimeDesc(buildValidTimeDesc(uv, now));

        Set<Long> scopeIds = new HashSet<>(parseScopeIds(uv.getScopeRef()));
        String scopeType = StrUtil.blankToDefault(uv.getScopeType(), "").toUpperCase();

        List<CheckoutOrderDTO> candidates = new ArrayList<>();
        for (CheckoutOrderDTO o : orders) {
            if (uv.getShopId() != null && !uv.getShopId().equals(o.getShopId())) {
                continue;   //单店券：不是这家店的单
            }
            if ("CATEGORY".equals(scopeType) && Collections.disjoint(scopeIds, safeList(o.getCategoryIds()))) {
                continue;
            }
            if ("ITEM".equals(scopeType) && Collections.disjoint(scopeIds, safeList(o.getItemIds()))) {
                continue;
            }
            candidates.add(o);
        }
        if (candidates.isEmpty()) {
            vo.setDisabledReason(switch (scopeType) {
                case "CATEGORY" -> "本单没有适用分类的商品";
                case "ITEM" -> "本单没有适用商品";
                default -> "不适用于本单店铺";
            });
            return;
        }

        //门槛判断：平台券看总额，单店券看那一单
        BigDecimal threshold = uv.getThreshold() == null ? BigDecimal.ZERO : uv.getThreshold();
        CheckoutOrderDTO target;
        BigDecimal baseAmount;
        if (uv.getShopId() == null) {
            baseAmount = orders.stream().map(CheckoutOrderDTO::getTotalFee)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            //平台券记账单：金额最大，相同取 shopId 小（shopId 为 null 的单排后，保证确定性）
            target = candidates.stream()
                    .max(Comparator.comparing(CheckoutOrderDTO::getTotalFee)
                            .thenComparing(o -> o.getShopId() == null ? Long.MAX_VALUE : -o.getShopId()))
                    .orElseThrow();
        } else {
            target = candidates.get(0);
            baseAmount = target.getTotalFee();
        }
        if (baseAmount.compareTo(threshold) < 0) {
            vo.setDisabledReason("再买 " + threshold.subtract(baseAmount).stripTrailingZeros().toPlainString()
                    + " 元可使用");
            return;
        }

        vo.setAppliedShopId(target.getShopId());
        vo.setDiscountAmount(uv.getActualValue().min(target.getTotalFee())
                .setScale(2, RoundingMode.HALF_UP));
    }

    private List<Long> safeList(List<Long> list) {
        return list == null ? List.of() : list;
    }

    private UserVoucherVO toVO(UserVoucher po, Map<Long, String> categoryNames,
                               Map<Long, String> itemNames, LocalDateTime now) {
        UserVoucherVO vo = BeanUtil.copyProperties(po, UserVoucherVO.class);
        List<Long> ids = parseScopeIds(po.getScopeRef());
        String scopeType = StrUtil.blankToDefault(po.getScopeType(), "").toUpperCase();
        switch (scopeType) {
            case "CATEGORY" -> {
                List<String> names = ids.stream()
                        .map(categoryNames::get)
                        .filter(StrUtil::isNotBlank)
                        .toList();
                vo.setCategoryNames(names);
                vo.setScopeDesc(names.isEmpty() ? "适用于部分分类" : "适用于" + String.join("、", names) + "分类");
            }
            case "ITEM" -> {
                //商品可能已被商家删除，名字表里查不到就跳过；一个都不剩时退化成通用文案
                List<String> names = ids.stream()
                        .map(itemNames::get)
                        .filter(StrUtil::isNotBlank)
                        .toList();
                vo.setItemNames(names);
                vo.setScopeDesc(names.isEmpty() ? "适用于部分商品" : "适用于" + String.join("、", names));
            }
            default -> vo.setScopeDesc("ALL".equals(scopeType) ? "适用于全部商品" : "适用于部分商品");
        }
        vo.setValidTimeDesc(buildValidTimeDesc(po, now));
        return vo;
    }

    /**
     * 有效期文案。持券视角和模板视角不同：到期时间在领取时就固化成 expire_time，
     * 所以这里只讲两件事 —— 什么时候能用（receive_time 起）、什么时候作废（expire_time）。
     */
    private String buildValidTimeDesc(UserVoucher po, LocalDateTime now) {
        if (po.getExpireTime() == null) {
            return "有效期以券面为准";
        }
        if (now.isAfter(po.getExpireTime())) {
            return "已于 " + po.getExpireTime().format(DESC_FMT) + " 过期";
        }
        //FIXED 券的生效时间（模板 start_time）没有存进 user_voucher 快照，列表里无法精确判断"还没到可用期"。
        //当前先给"有效期至 X"；若产品要求显示"X 起可用"，需要给 user_voucher 加 start_time 快照列（DDL 变更，需确认）
        return "有效期至 " + po.getExpireTime().format(DESC_FMT);
    }

    /** scope_ref 是 json 数组字符串，如 "[12,13]"；脏数据不能让列表页 500 */
    private List<Long> parseScopeIds(String scopeRef) {
        if (StrUtil.isBlank(scopeRef)) {
            return List.of();
        }
        try {
            List<Long> ids = JSONUtil.toList(scopeRef, Long.class);
            return ids == null ? List.of() : ids;
        } catch (Exception e) {
            log.warn("解析 scope_ref 失败: {}", scopeRef, e);
            return List.of();
        }
    }

    private Set<Long> collectScopeIds(List<UserVoucher> records, String scopeType) {
        return records.stream()
                .filter(v -> scopeType.equalsIgnoreCase(StrUtil.blankToDefault(v.getScopeType(), "")))
                .flatMap(v -> parseScopeIds(v.getScopeRef()).stream())
                .collect(Collectors.toSet());
    }

    private Map<Long, String> loadCategoryNames(List<UserVoucher> records) {
        Set<Long> ids = collectScopeIds(records, "CATEGORY");
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            var res = itemClient.listCategoryNames(ids);
            if (res == null || res.getData() == null) {
                log.warn("查询分类名称返回空, ids={}", ids);
                return Map.of();
            }
            return res.getData().stream()
                    .filter(d -> d.getId() != null && StrUtil.isNotBlank(d.getName()))
                    .collect(Collectors.toMap(CategorySnapshotDTO::getId, CategorySnapshotDTO::getName, (a, b) -> a));
        } catch (Exception e) {
            log.warn("查询分类名称失败，适用范围降级为通用文案, ids={}", ids, e);
            return Map.of();
        }
    }

    /**
     * 商品名走 /items/inner/snapshots：它要求 CUSTOMER_ONLY，而本接口正是顾客登录态，
     * DefaultFeignConfig 会把 authorization 头透传过去，身份能对上。
     */
    private Map<Long, String> loadItemNames(List<UserVoucher> records) {
        Set<Long> ids = collectScopeIds(records, "ITEM");
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            var res = itemClient.listSnapshots(List.copyOf(ids));
            if (res == null || res.getData() == null) {
                log.warn("查询商品快照返回空, ids={}", ids);
                return Map.of();
            }
            return res.getData().stream()
                    .filter(d -> d.getId() != null && StrUtil.isNotBlank(d.getName()))
                    .collect(Collectors.toMap(ItemSnapshotDTO::getId, ItemSnapshotDTO::getName, (a, b) -> a));
        } catch (Exception e) {
            log.warn("查询商品名称失败，适用范围降级为通用文案, ids={}", ids, e);
            return Map.of();
        }
    }

}
