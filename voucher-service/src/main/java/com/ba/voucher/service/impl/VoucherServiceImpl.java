package com.ba.voucher.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ba.api.client.ItemClient;
import com.ba.api.client.ShopClient;
import com.ba.api.domain.CategorySnapshotDTO;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import com.ba.voucher.domain.dto.VoucherDTO;
import com.ba.voucher.domain.po.UserVoucher;
import com.ba.voucher.domain.po.Voucher;
import com.ba.voucher.domain.vo.VoucherVO;
import com.ba.voucher.mapper.VoucherMapper;
import com.ba.voucher.service.IVoucherService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.ba.common.constant.RedisConstants.CACHE_VOUCHER_KEY;
import static com.ba.common.constant.RedisConstants.CACHE_VOUCHER_TTL;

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
public class VoucherServiceImpl extends ServiceImpl<VoucherMapper, Voucher> implements IVoucherService {

    /** 列表/详情上的时间文案格式：到分钟即可，秒对用户没有意义还占宽度 */
    private static final DateTimeFormatter DESC_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final String SCOPE_ALL = "ALL";
    private static final String SCOPE_CATEGORY = "CATEGORY";
    private static final String SCOPE_ITEM = "ITEM";

    private final ShopClient shopClient;

    private final StringRedisTemplate redisTemplate;

    private final ItemClient itemClient;

    @Override
    public void insert(VoucherDTO dto) {
        //1.获取店铺id
        Long shopId = shopClient.getShopId().getData();

        String key = CACHE_VOUCHER_KEY + shopId;

        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }

        //2.检验是否合规
        if (dto.getThreshold().compareTo(BigDecimal.ZERO) < 0
                || dto.getActualValue().compareTo(BigDecimal.ZERO) <= 0) {
            throw new CommonException(ExceptionEnum.AMOUNT_NOT_NEGATIVE);
        }

        //3.时间校验
        if (Integer.valueOf(1).equals(dto.getValidType())) {
            // 固定日期模式下，必须传开始和结束时间
            if (dto.getStartTime() == null || dto.getEndTime() == null) {
                throw new CommonException(ExceptionEnum.TIME_IS_NULL);
            }
            // 额外校验：结束时间必须大于开始时间
            if (dto.getEndTime().isBefore(dto.getStartTime())) {
                throw new CommonException(ExceptionEnum.END_BEFORE_START);
            }
            // 额外校验：结束时间不能早于当前时间（防止建一个已经过期的券）
            if (dto.getEndTime().isBefore(LocalDateTime.now())) {
                throw new CommonException(ExceptionEnum.END_BEFORE_NOW);
            }

            // 强制把 valid_day 置空，防止脏数据
            dto.setValidDay(null);
        } else {
            //选择RELATIVE，有效天数不能为空
            if (dto.getValidDay() == null || dto.getValidDay() <= 0) {
                throw new CommonException(ExceptionEnum.VALID_IS_NULL);
            }
            // 强制把开始/结束时间置空，防止脏数据
            dto.setStartTime(null);
            dto.setEndTime(null);
        }

        //拷贝
        Voucher voucher = BeanUtil.copyProperties(dto, Voucher.class);
        //新增默认下架
        voucher.setStatus(2);
        voucher.setShopId(shopId);
        save(voucher);
        //删除缓存
        redisTemplate.delete(key);
    }

    @Override
    public PageResult<VoucherVO> list(PageQuery query) {
        //1.获取店铺id
        Long shopId = shopClient.getShopId().getData();
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        //2.查询
        Page<Voucher> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery().eq(Voucher::getShopId, shopId).page(page);

        //3.构造展示文案（分类名一次批量取，别在循环里逐张调 Feign）
        Map<Long, String> categoryNames = loadCategoryNames(page.getRecords());
        LocalDateTime now = LocalDateTime.now();
        List<VoucherVO> vos = page.getRecords().stream()
                .map(po -> toVO(po, categoryNames, now))
                .toList();

        return new PageResult<>(page.getCurrent(), page.getSize(), page.getTotal(), vos);
    }

    @Override
    public Void changeStatusById(Long id) {
        Long shopId = shopClient.getShopId().getData();
        String key = CACHE_VOUCHER_KEY + shopId;
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        Voucher voucher = getById(id);
        if (voucher == null) {
            throw new CommonException(ExceptionEnum.VOUCHER_NOT_FOUND);
        }
        if (!voucher.getShopId().equals(shopId)) {
            throw new CommonException(ExceptionEnum.NO_PERMISSIONS);
        }
        //1上架 / 2下架。不要写成 0：表定义与 VO 只有 1/2/3，写 0 后所有按状态过滤的查询都会漏掉这批券
        Integer newStatus = Integer.valueOf(1).equals(voucher.getStatus()) ? 2 : 1;
        lambdaUpdate().set(Voucher::getStatus, newStatus).eq(Voucher::getId, id).update();
        redisTemplate.delete(key);
        return null;
    }

    @Override
    public List<VoucherVO> getVoucherListByShopId(Long shopId) {
        String key = CACHE_VOUCHER_KEY + shopId;
        //1.查缓存
        String json = redisTemplate.opsForValue().get(key);
        if (StrUtil.isNotBlank(json)) {
            return JSONUtil.toList(json, VoucherVO.class);
        }
        //2.查数据库。过期券不该出现在店铺页：status=3 没有任何定时任务会写，
        //  只按 status=1 过滤会把已经过期的固定日期券露给顾客。
        LocalDateTime now = LocalDateTime.now();
        List<Voucher> vouchers = lambdaQuery()
                .eq(Voucher::getShopId, shopId)
                .eq(Voucher::getStatus, 1)
                .and(w -> w.eq(Voucher::getValidType, 2)
                        .or(q -> q.eq(Voucher::getValidType, 1).gt(Voucher::getEndTime, now)))
                .list();

        //3.构造展示文案后写缓存（缓存里也带文案，读缓存就不再调 Feign）
        Map<Long, String> categoryNames = loadCategoryNames(vouchers);
        List<VoucherVO> list = vouchers.stream()
                .map(po -> toVO(po, categoryNames, now))
                .toList();
        redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(list), CACHE_VOUCHER_TTL, TimeUnit.MINUTES);
        return list;
    }

    /** PO → VO，并补上两个纯展示字段 */
    private VoucherVO toVO(Voucher po, Map<Long, String> categoryNames, LocalDateTime now) {
        VoucherVO vo = BeanUtil.copyProperties(po, VoucherVO.class);
        vo.setScopeDesc(buildScopeDesc(po, categoryNames));
        vo.setValidTimeDesc(buildValidTimeDesc(po, now));
        return vo;
    }

    /**
     * 适用范围文案：
     *   ALL      → 适用于全部商品
     *   CATEGORY → 适用于奶茶、咖啡分类（名字取自 item-service，取不到时降级）
     *   ITEM     → 适用于部分商品
     */
    private String buildScopeDesc(Voucher po, Map<Long, String> categoryNames) {
        String type = po.getScopeType();
        if (SCOPE_CATEGORY.equalsIgnoreCase(type)) {
            List<Long> ids = parseScopeIds(po.getScopeRef());
            String names = ids.stream()
                    .map(categoryNames::get)
                    .filter(StrUtil::isNotBlank)
                    .collect(Collectors.joining("、"));
            //分类被删、或 item-service 调不通时退化成通用文案，不能因为一个展示字段让整页 500
            return StrUtil.isBlank(names) ? "适用于部分分类" : "适用于" + names + "分类";
        }
        if (SCOPE_ITEM.equalsIgnoreCase(type)) {
            return "适用于部分商品";
        }
        //ALL 与未知脏值：宁可按"部分商品"保守展示，也不要误导用户以为全场通用
        return SCOPE_ALL.equalsIgnoreCase(type) ? "适用于全部商品" : "适用于部分商品";
    }

    /**
     * 有效期文案。模板页只能给"领取后 N 天"；用户真正关心的到期时间在 user_voucher.expire_time 快照里。
     */
    private String buildValidTimeDesc(Voucher po, LocalDateTime now) {
        if (Integer.valueOf(2).equals(po.getValidType())) {
            //存量数据可能是 valid_type=2 但 valid_day 为空，别拼出"领取后 null 天"
            return po.getValidDay() == null ? "有效期以券面为准" : "领取后 " + po.getValidDay() + " 天内有效";
        }
        LocalDateTime start = po.getStartTime();
        LocalDateTime end = po.getEndTime();
        if (start == null || end == null) {
            return "有效期以券面为准";
        }
        if (now.isAfter(end)) {
            return "已过期";
        }
        if (now.isBefore(start)) {
            return start.format(DESC_FMT) + " 起可用";
        }
        return "有效期至 " + end.format(DESC_FMT);
    }

    /** scope_ref 是 json 数组字符串，如 "[12,13]" */
    private List<Long> parseScopeIds(String scopeRef) {
        if (StrUtil.isBlank(scopeRef)) {
            return List.of();
        }
        try {
            List<Long> ids = JSONUtil.toList(scopeRef, Long.class);
            return ids == null ? List.of() : ids;
        } catch (Exception e) {
            //列本身是 json 类型，理论上不会是脏数据；真脏了也不能让展示接口挂掉
            log.warn("解析 scope_ref 失败: {}", scopeRef, e);
            return List.of();
        }
    }

    /**
     * 批量取"适用分类"的名字。只处理 scopeType=CATEGORY 的券，一次请求搞定整页，
     * 失败时返回空 Map 由调用方降级，不影响券列表本身。
     */
    private Map<Long, String> loadCategoryNames(List<Voucher> vouchers) {
        Set<Long> ids = vouchers.stream()
                .filter(v -> SCOPE_CATEGORY.equalsIgnoreCase(v.getScopeType()))
                .flatMap(v -> parseScopeIds(v.getScopeRef()).stream())
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Result<List<CategorySnapshotDTO>> res = itemClient.listCategoryNames(ids);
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
}
