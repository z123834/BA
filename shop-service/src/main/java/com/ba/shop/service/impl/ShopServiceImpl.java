package com.ba.shop.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ba.api.client.ItemClient;
import com.ba.api.domain.ShopSnapshotDTO;
import com.ba.common.constant.OssConstants;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.Status;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.ImageSpec;
import com.ba.common.utils.OssTool;
import com.ba.common.utils.Result;
import com.ba.common.utils.UserContext;
import com.ba.shop.domain.dto.ShopDTO;
import com.ba.shop.domain.po.Shop;
import com.ba.shop.domain.vo.ShopPublicVO;
import com.ba.shop.domain.vo.ShopVO;
import com.ba.shop.mapper.ShopMapper;
import com.ba.shop.service.IShopService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.ba.common.constant.RedisConstants.*;

/**
 * <p>
 * 店铺表 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-01
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    private final StringRedisTemplate redisTemplate;

    private final OssTool ossTool;

    /** 搜索能力在 item-service（只有它知道哪个商品命中），本服务只负责组装店铺展示 */
    private final ItemClient itemClient;

    /** logo 规则：仅 1 张、≤10MB、常见图片格式（与 application.yaml 的 max-file-size 配套） */
    private static final ImageSpec LOGO_SPEC = new ImageSpec(
            1, ImageSpec.megabytes(10), ImageSpec.commonExtensions());


    @Override
    public Long getShopId(Long userId) {
        String key = CACHE_USER_SHOP_KEY + userId;

        //1.先查映射缓存
        String cached = redisTemplate.opsForValue().get(key);
        if (StrUtil.isNotBlank(cached)) {
            return Long.valueOf(cached);
        }
        //空值标记：上次确认过该用户没有店铺，短期内不必再查库
        if (CACHE_NULL_VALUE.equals(cached)) {
            return null;
        }

        //2.未命中才查库
        Shop shop = lambdaQuery().eq(Shop::getUserId, userId).one();
        if (shop == null) {
            //空值缓存 TTL 短（防穿透用，入驻后能较快感知）
            redisTemplate.opsForValue().set(key, CACHE_NULL_VALUE, CACHE_NULL_TTL, TimeUnit.MINUTES);
            return null;
        }

        redisTemplate.opsForValue().set(key, String.valueOf(shop.getId()),
                CACHE_USER_SHOP_TTL, TimeUnit.MINUTES);
        return shop.getId();
    }

    @Override
    public ShopVO getShopDetailById(Long userId) {
        //key 维度是 shopId，依赖 getShopId 的映射缓存；未入驻时 shopId 为 null，直接判定无店铺
        Long shopId = getShopId(userId);
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        String key = CACHE_SHOP_KEY + shopId;

        // 1.先查缓存（缓存中存的是 objectName，出口统一转 URL）
        String cacheJson = redisTemplate.opsForValue().get(key);
        if (cacheJson != null) {
            return toPublicUrl(JSONUtil.toBean(cacheJson, ShopVO.class));
        }

        // 2.缓存没有，查数据库
        Shop shop = getById(shopId);
        if (shop == null) {
            //映射已过期或数据不一致：清掉映射，避免下次继续用错 key
            redisTemplate.delete(CACHE_USER_SHOP_KEY + userId);
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        ShopVO vo = BeanUtil.copyProperties(shop, ShopVO.class);

        // 3.写入缓存（存原始 objectName，不存 URL）
        redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(vo), CACHE_SHOP_TTL, TimeUnit.MINUTES);

        return toPublicUrl(vo);
    }

    /**
     * 顾客端店铺公开信息。
     * 只缓存展示字段，且与商家侧 cache:shop:{shopId} 分开：
     * 两者字段集不同（这里没有 phone/categoryId/status），混用会互相污染。
     */
    @Override
    public ShopPublicVO getPublicShop(Long shopId) {
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        String key = CACHE_SHOP_PUBLIC_KEY + shopId;

        //1.先查缓存
        String cacheJson = redisTemplate.opsForValue().get(key);
        if (cacheJson != null) {
            return toPublicShopUrl(JSONUtil.toBean(cacheJson, ShopPublicVO.class));
        }

        //2.未命中查库
        Shop shop = getById(shopId);
        if (shop == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        ShopPublicVO vo = BeanUtil.copyProperties(shop, ShopPublicVO.class);

        //3.写缓存（logo 存 objectName，出口再拼 URL）
        redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(vo), CACHE_SHOP_TTL, TimeUnit.MINUTES);

        return toPublicShopUrl(vo);
    }
    private ShopPublicVO toPublicShopUrl(ShopPublicVO vo) {
        if (vo != null) {
            vo.setShopLogo(ossTool.urlOf(vo.getShopLogo()));
        }
        return vo;
    }

    /**
     * 顾客端店铺列表：只返回营业中的店，且字段收窄到 ShopPublicVO。
     *
     * 缓存口径：存 objectName（与库一致），出口再拼 URL —— 这样换桶/换区域时
     * 旧缓存依然正确，不必清缓存。与 getPublicShop 保持一致。
     */
    @Override
    public PageResult<ShopPublicVO> pagePublicShops(PageQuery query, Long categoryId) {
        String key = listCacheKey(categoryId, query);

        //1.先查缓存
        String cacheJson = redisTemplate.opsForValue().get(key);
        if (cacheJson != null) {
            PageResult<ShopPublicVO> cached = readListCache(cacheJson);
            if (cached != null) {
                cached.getList().forEach(this::toPublicShopUrl);
                return cached;
            }
            //解析失败说明缓存结构与当前 VO 不匹配（发版改了字段等）：删掉重查，不让脏数据反复命中
            redisTemplate.delete(key);
        }

        //2.未命中查库
        Page<Shop> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery()
                //硬编码营业中：不接受外部 status，避免顾客翻到已关店的店铺
                .eq(Shop::getStatus, Status.ENABLED)
                //categoryId 为 null 即「全部」，不加条件；不能写成 eq(...,null) —— 那会生成 category_id IS NULL
                .eq(categoryId != null, Shop::getCategoryId, categoryId)
                .page(page);

        PageResult<ShopPublicVO> result = PageResult.of(page, po -> toPublic(po));

        //3.写缓存：存 objectName 而不是 URL。
        //  ⚠️ 必须用独立副本 —— toPublic 已经把 result 里的 logo 拼成 URL 了，
        //  若就地改回 objectName，本方法返回给前端的就成了相对路径（本次反馈的问题）。
        redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(toCacheForm(result)),
                CACHE_SHOP_LIST_TTL, TimeUnit.MINUTES);

        return result;
    }

    /**
     * 列表缓存 key。
     *
     * ⚠️ 三段都要参与：少一段就会出现"A 分类的第 1 页被 B 分类命中"这种串数据。
     * categoryId 用 normalizeListKeyPart 归一化 —— 直接拼 Long 会把 null 变成字面量 "null"，
     * 虽然不会撞 key，但可读性差且将来换成字符串 id 就会歧义。
     */
    private String listCacheKey(Long categoryId, PageQuery query) {
        return CACHE_SHOP_LIST + currentListVersion() + ":"
                + (categoryId == null ? "all" : categoryId) + ":"
                + query.getPageNo() + ":" + query.getPageSize();
    }

    /** 取当前列表版本号；不存在则初始化为 1（INCR 语义下首次返回 1，这里只做读） */
    private long currentListVersion() {
        String ver = redisTemplate.opsForValue().get(CACHE_SHOP_LIST_VER);
        if (ver == null) {
            return 1L;
        }
        try {
            return Long.parseLong(ver);
        } catch (NumberFormatException e) {
            log.warn("列表缓存版本号异常: {}，按 1 处理", ver);
            return 1L;
        }
    }

    /**
     * 反序列化分页缓存。
     *
     * ⚠️ 必须用 TypeReference：JSONUtil.toBean(json, PageResult.class) 因泛型擦除
     * 会把 list 元素还原成 JSONObject，随后 getList().forEach(vo -> vo.getXxx()) 直接
     * ClassCastException（已实测）。
     */
    private PageResult<ShopPublicVO> readListCache(String json) {
        try {
            PageResult<ShopPublicVO> result = JSONUtil.toBean(json,
                    new TypeReference<PageResult<ShopPublicVO>>() {}, false);
            return result == null || result.getList() == null ? null : result;
        } catch (Exception e) {
            log.warn("解析店铺列表缓存失败", e);
            return null;
        }
    }

    /**
     * 生成用于写缓存的副本：把 URL 还原成 objectName（本项目统一约定：库存 key、出口拼 URL）。
     *
     * ⚠️ 必须深拷贝，不能就地改。之前直接改传入的 result，而调用方紧接着就把 result
     * 返回给前端 —— 首次请求（未命中缓存）返回的是相对路径，第二次（命中缓存）反而是完整 URL。
     * 这种"第一次和后面不一样"的 bug 最难复现，因为看起来一切正常。
     */
    private PageResult<ShopPublicVO> toCacheForm(PageResult<ShopPublicVO> result) {
        List<ShopPublicVO> copies = result.getList().stream().map(vo -> {
            ShopPublicVO c = new ShopPublicVO();
            BeanUtil.copyProperties(vo, c);
            c.setShopLogo(ossTool.toObjectName(vo.getShopLogo()));
            return c;
        }).toList();

        PageResult<ShopPublicVO> cache = new PageResult<>();
        cache.setPage(result.getPage());
        cache.setSize(result.getSize());
        cache.setTotal(result.getTotal());
        cache.setList(copies);
        return cache;
    }

    /**
     * 使顾客端店铺列表缓存整体失效。
     *
     * 只 INCR 版本号：新请求立刻落到新 key，旧 key 无人访问、靠 TTL 自行回收。
     * 比 SCAN 删除便宜得多，也不会漏删（分页组合是开放的，枚举不完）。
     */
    private void bumpListVersion() {
        redisTemplate.opsForValue().increment(CACHE_SHOP_LIST_VER, 1L);
    }

    /**
     * 批量取店铺名称快照。一次 IN 查询完成，避免调用方逐行查造成 N 次 Feign 往返。
     *
     * ⚠️ 不过滤 status：购物车里可能有已关店店铺的商品，若这里过滤掉，
     * 前端那行的店名会凭空消失，用户以为商品丢了 —— 展示名字与店铺当前状态无关。
     */
    @Override
    public List<ShopSnapshotDTO> listSnapshotsByIds(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return List.of();
        }
        //只 select 需要的两列：宽表整行拉回来再丢字段是白费 IO
        List<Shop> shops = lambdaQuery()
                .select(Shop::getId, Shop::getShopName)
                .in(Shop::getId, new HashSet<>(ids))
                .list();

        return shops.stream().map(s -> {
            ShopSnapshotDTO dto = new ShopSnapshotDTO();
            dto.setId(s.getId());
            dto.setShopName(s.getShopName());
            return dto;
        }).toList();
    }

    /**
     * 顾客搜索店铺：向 item-service 要命中的 shopIds，再组装成公开信息。
     *
     * ⚠️ 三个必须处理的点：
     * 1) 保持 item 返回的顺序 —— 那是 DISTINCT + ORDER BY shop_id 的结果，
     *    用 IN 查回来后直接 map 会因 DB 返回顺序不同而乱序，所以显式按 ids 重排。
     * 2) total 沿用 item 侧的值。这里不能再过滤 status —— item 已经只统计"有上架商品"的店，
     *    若某店在两次查询之间被打烊，本页可能少一条；这是可接受的最终一致，
     *    反过来自己减 total 会让翻页错位（用户永远看不到后面几页）。
     * 3) item-service 不可用时返回空分页而不是抛错：搜索页给个"暂无结果"比白屏报错友好。
     */
    @Override
    public PageResult<ShopPublicVO> searchShopsByItem(String keyword, PageQuery query) {
        PageResult<Long> idsPage;
        try {
            Result<PageResult<Long>> res = itemClient.searchShopIds(
                    keyword, query.getPageNo(), query.getPageSize());
            idsPage = res == null ? null : res.getData();
        } catch (Exception e) {
            log.error("搜索商品失败，返回空结果, keyword={}", keyword, e);
            idsPage = null;
        }
        if (idsPage == null || CollUtil.isEmpty(idsPage.getList())) {
            PageResult<ShopPublicVO> empty = new PageResult<>();
            //PageQuery 的 pageNo/pageSize 是 Integer，PageResult 用 Long，需显式转换
            empty.setPage(query.getPageNo() == null ? 1L : query.getPageNo().longValue());
            empty.setSize(query.getPageSize() == null ? 0L : query.getPageSize().longValue());
            empty.setTotal(idsPage == null ? 0L : idsPage.getTotal());
            empty.setList(List.of());
            return empty;
        }

        List<Long> shopIds = idsPage.getList();
        //一次 IN 查回本页店铺，不逐条查
        List<Shop> shops = lambdaQuery().in(Shop::getId, new HashSet<>(shopIds)).list();
        Map<Long, Shop> byId = new HashMap<>(shops.size());
        shops.forEach(s -> byId.put(s.getId(), s));

        //按 item 给的顺序重排，缺失的（刚被删除/关店）跳过而不是补 null
        List<ShopPublicVO> list = shopIds.stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .map(this::toPublic)
                .toList();

        PageResult<ShopPublicVO> result = new PageResult<>();
        result.setPage(idsPage.getPage());
        result.setSize(idsPage.getSize());
        result.setTotal(idsPage.getTotal());
        result.setList(list);
        return result;
    }

    /** Shop(PO) -> 顾客侧展示 VO，顺带把 logo 拼成公网 URL */
    private ShopPublicVO toPublic(Shop shop) {
        ShopPublicVO vo = BeanUtil.copyProperties(shop, ShopPublicVO.class);
        vo.setShopLogo(ossTool.urlOf(shop.getShopLogo()));
        return vo;
    }

    @Override
    public ShopVO enter(ShopDTO shopDTO, Long userId) {
        boolean exists = lambdaQuery().eq(Shop::getUserId, userId).exists();
        if(exists){
            throw new CommonException(ExceptionEnum.SHOP_IS_EXIST);
        }
        Shop shop = BeanUtil.copyProperties(shopDTO, Shop.class);
        //logo 统一存 objectName（与 item 侧一致）：前端提交的是上传接口返回的完整 URL，
        //存 key 才能做到换桶/换区域不动数据，也让删除时可直接 ossTool.delete
        shop.setShopLogo(ossTool.toObjectName(shopDTO.getShopLogo()));
        shop.setUserId(userId);
        shop.setStatus(Status.FROZEN);
        save(shop);
        //新店虽然默认 FROZEN 不进顾客列表，但版本号仍要推进：
        //将来它转营业、或列表里出现"共 N 家店"这类统计时，旧缓存必须已作废。
        bumpListVersion();
        return toPublicUrl(BeanUtil.copyProperties(shop, ShopVO.class));
    }


    @Transactional
    @Override
    public ShopVO updateShop(ShopDTO dto, Long userId) {
        //1.归属定位：getShopId 已按 user_id 查，拿到的必然是本人店铺
        Long shopId = getShopId(userId);
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }

        //2.logo 剥成 objectName（前端回传的是详情接口给的完整 URL）
        String newLogo = ossTool.toObjectName(dto.getShopLogo());

        //3.只覆盖非 null 字段：BeanUtil 默认会把 null 也写进目标，必须显式忽略，
        //  否则"只改简介"会把名称/地址清空（已实测：不加该选项时 name/addr/logo 全变 null）
        Shop shop = getById(shopId);
        //先留存旧 logo：copyProperties 会就地覆盖 shop，之后再读就拿到新值了
        String oldLogo = shop.getShopLogo();

        CopyOptions options = CopyOptions.create().setIgnoreNullValue(true);
        BeanUtil.copyProperties(dto, shop, options);
        if (StrUtil.isNotBlank(newLogo)) {
            shop.setShopLogo(newLogo);
        }
        //空串不是 null，ignoreNullValue 拦不住：前端误传 "" 会把名称/地址抹成空值。
        //这两个字段业务上不允许为空，被抹掉后只能靠再次编辑恢复，故显式拒绝而非静默接受。
        if (StrUtil.isBlank(shop.getShopName()) || StrUtil.isBlank(shop.getAddress())) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        //userId / status / score 不接受外部提交，copyProperties 不会碰到它们（DTO 里没这些字段）
        updateById(shop);

        //4.缓存失效：商家侧、顾客侧详情与分页列表三份都要清，否则顾客看到的仍是旧名称/旧 logo
        invalidateShopCaches(shopId, userId);

        //5.换了 logo 才删旧文件 —— 放在 DB 更新成功之后，避免图没了但数据没改
        if (StrUtil.isNotBlank(newLogo) && !newLogo.equals(oldLogo)) {
            ossTool.delete(oldLogo);
        }

        return toPublicUrl(BeanUtil.copyProperties(shop, ShopVO.class));
    }

    private ShopVO toPublicUrl(ShopVO vo) {
        if (vo != null) {
            vo.setShopLogo(ossTool.urlOf(vo.getShopLogo()));
        }
        return vo;
    }

    @Override
    public String uploadLogo(MultipartFile file) {
        return ossTool.uploadImage(file, OssConstants.LOGO_DIR, LOGO_SPEC);
    }

    @Override
    public Status changeStatus(boolean open) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            //不能落到 SHOP_NOT_FOUND：未登录和未入驻是两回事，混在一起前端就修不到点上
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }

        Long shopId = getShopId(userId);
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }

        Status target = open ? Status.ENABLED : Status.FROZEN;
        //带 user_id 条件：即使有人伪造别人的 shopId 也改不动（归属由这一条保证）
        lambdaUpdate()
                .eq(Shop::getId, shopId)
                .eq(Shop::getUserId, userId)
                .set(Shop::getStatus, target)
                .update();

        invalidateShopCaches(shopId, userId);
        return target;
    }

    /**
     * 店铺变更后要清的缓存集中在这里。
     * 散在各个方法里写就容易漏 —— changeStatus 之前正是漏了列表版本号那一步。
     */
    private void invalidateShopCaches(Long shopId, Long userId) {
        redisTemplate.delete(CACHE_SHOP_KEY + shopId);           //商家侧详情（key 维度是 shopId）
        redisTemplate.delete(CACHE_SHOP_PUBLIC_KEY + shopId);    //顾客侧详情
        bumpListVersion();                                       //顾客侧分页列表整体作废
    }

}
