package com.ba.item.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ba.api.client.ShopClient;
import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.dto.ItemDTO;
import com.ba.common.constant.OssConstants;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.Status;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.BeanUtils;
import com.ba.common.utils.OssTool;
import com.ba.item.constants.ItemConstants;
import com.ba.item.domain.dto.ItemSaveDTO;
import com.ba.item.domain.dto.OrderDetailDTO;
import com.ba.item.domain.po.Item;
import com.ba.item.domain.vo.ItemBriefVO;
import com.ba.item.domain.vo.ItemVO;
import com.ba.item.mapper.ItemMapper;
import com.ba.item.service.IItemService;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.ba.common.constant.RedisConstants.*;

/**
 * <p>
 * 商品表 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-03
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ItemServiceImpl extends ServiceImpl<ItemMapper, Item> implements IItemService {

    private final OssTool ossTool;

    private final StringRedisTemplate redisTemplate;

    /** 限量商品预扣脚本：文件在 resources/scripts 下，ClassPathResource 按 target/classes 相对路径找 */
    private static final org.springframework.data.redis.core.script.DefaultRedisScript<Long> SECKILL_SCRIPT;
    static {
        SECKILL_SCRIPT = new org.springframework.data.redis.core.script.DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new org.springframework.core.io.ClassPathResource("scripts/seckill.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);
    }
    /** 回补脚本：SREM 判重成功才 INCR，消费者重试不会还两次库存 */
    private static final org.springframework.data.redis.core.script.DefaultRedisScript<Long> SECKILL_RESTORE_SCRIPT;
    static {
        SECKILL_RESTORE_SCRIPT = new org.springframework.data.redis.core.script.DefaultRedisScript<>();
        SECKILL_RESTORE_SCRIPT.setLocation(new org.springframework.core.io.ClassPathResource("scripts/seckill_restore.lua"));
        SECKILL_RESTORE_SCRIPT.setResultType(Long.class);
    }
    private final ShopClient shopClient;

    @Override
    public PageResult<ItemBriefVO> pageItemsByShop(Long shopId, PageQuery query, Long category_id, Integer status) {
        //分页查询
        Page<Item> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery()
                .eq(Item::getShopId, shopId)
                .eq(category_id != null, Item::getCategoryId, category_id)
                .eq(status != null, Item::getStatus, status)
                .page(page);

        //records 是 Item(PO)，由 of(IPage, Function) 负责转 VO；顺带在出口拼 URL
        return PageResult.of(page, po -> {
            ItemBriefVO vo = BeanUtil.copyProperties(po, ItemBriefVO.class);
            vo.setMainImage(ossTool.urlOf(po.getMainImage()));
            return vo;
        });
    }

    /**
     * 顾客端商品列表：强制只返回上架商品。
     */
    @Override
    public PageResult<ItemBriefVO> pagePublicItems(Long shopId, PageQuery query, Long categoryId) {
        Page<Item> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery()
                .eq(Item::getShopId, shopId)
                //硬编码上架过滤：不接受外部 status 参数，避免顾客传 status=0 看到未发布商品
                .eq(Item::getStatus, Status.ENABLED)
                .eq(categoryId != null, Item::getCategoryId, categoryId)
                .page(page);

        return PageResult.of(page, po -> {
            ItemBriefVO vo = BeanUtil.copyProperties(po, ItemBriefVO.class);
            vo.setMainImage(ossTool.urlOf(po.getMainImage()));
            return vo;
        });
    }

    /**
     * 商品详情。
     * 缓存里存的是 objectName（与库一致），出口处才拼 URL ——
     * 这样换桶/换区域时旧缓存依然正确，不必清缓存。
     */
    @Override
    public ItemVO getItemById(Long id) {
        String key = CACHE_ITEM_KEY + id;

        // 1.先查缓存
        String json = redisTemplate.opsForValue().get(key);
        if (StrUtil.isNotBlank(json)) {
            return toPublicUrls(JSONUtil.toBean(json, ItemVO.class));
        }

        // 2.缓存未命中，查库（下架商品也允许查看详情，只拦截"不存在"）
        Item item = getById(id);
        if (item == null) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }

        // 3.PO → VO（images 两边都是 List<String>，直接拷贝）
        ItemVO vo = BeanUtil.copyProperties(item, ItemVO.class);

        // 4.回填缓存（存原始 objectName，不存 URL）
        redisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(vo), CACHE_ITEM_TTL, TimeUnit.MINUTES);

        return toPublicUrls(vo);
    }

    /**
     * 把 VO 里的图片 objectName 就地换成公网 URL。仅用于返回给前端之前。
     */
    private ItemVO toPublicUrls(ItemVO vo) {
        vo.setMainImage(ossTool.urlOf(vo.getMainImage()));
        if (CollUtil.isNotEmpty(vo.getImages())) {
            vo.setImages(vo.getImages().stream().map(ossTool::urlOf).toList());
        }
        return vo;
    }

    @Override
    public Void changeStatusById(Long id, Long shopId) {
        Item item = lambdaQuery().eq(Item::getId, id).eq(Item::getShopId, shopId).one();
        if (item == null) {
            // 处理不存在
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }
        Status newStatus = item.getStatus() == Status.ENABLED ? Status.FROZEN : Status.ENABLED;
        lambdaUpdate().eq(Item::getId, id).eq(Item::getShopId,shopId).set(Item::getStatus, newStatus).update();
        redisTemplate.delete(CACHE_ITEM_KEY + id);
        return null;
    }

    @Transactional
    @Override
    public void update(ItemVO itemVO, Long shopId) {
        //1.归属校验
        Item old = lambdaQuery()
                .eq(Item::getShopId,shopId)
                .eq(Item::getId,itemVO.getId())
                .one();
        if (old == null) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }

        //2.前端回传的是详情接口给的完整 URL，统一剥成 objectName 再落库（库里只存 key）
        itemVO.setMainImage(ossTool.toObjectName(itemVO.getMainImage()));
        requireMainImage(itemVO.getMainImage());
        if (itemVO.getImages() != null) {
            itemVO.setImages(cleanKeys(
                    itemVO.getImages().stream().map(ossTool::toObjectName).toList()));
        }

        //3.更新前先留存旧图片 key：copyProperties 会就地覆盖 old，之后再取就拿到新值了
        List<String> oldImageKeys = old.getImages();
        String oldMainImage = old.getMainImage();

        //stock 不参与编辑覆盖：编辑页拿到的库存可能是几分钟前的快照，直接覆盖会把并发下单扣掉的量冲回去（超卖）。
        //库存只能走 /items/stock/* 专用接口（带 stock >= num 条件），这里一律忽略表单里的 stock
        BeanUtil.copyProperties(itemVO, old, "id", "shopId", "sales", "stock");
        updateById(old);
        // 4. 缓存失效（漏了这个，详情页 5 小时内还是旧数据）
        redisTemplate.delete(CACHE_ITEM_KEY + itemVO.getId());

        // 5. 删除被移除的旧图 —— 放在 DB 更新成功之后
        cleanupRemovedImages(oldImageKeys, oldMainImage, itemVO.getImages(), itemVO.getMainImage());
    }

    @Override
    public Long saveItem(ItemSaveDTO dto, Long shopId) {
        //图片统一剥成 objectName 落库，并校验主图必填
        dto.setMainImage(ossTool.toObjectName(dto.getMainImage()));
        requireMainImage(dto.getMainImage());
        if (dto.getImages() != null) {
            dto.setImages(cleanKeys(
                    dto.getImages().stream().map(ossTool::toObjectName).toList()));
        }
        Item item = new Item();
        BeanUtil.copyProperties(dto, item);
        item.setId(null);           // 防前端传 id 变成覆盖别人的记录
        item.setShopId(shopId);
        item.setStatus(Status.FROZEN);          // 新增默认下架，需手动上架
        item.setSales(0);
        item.setDeleted(0);

        boolean saved = save(item);
        if (!saved || item.getId() == null) {
            throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
        }
        return item.getId();
    }

    private void requireMainImage(String mainImage) {
        //主图不能为空
        if (StrUtil.isBlank(mainImage)) {
            throw new CommonException(ExceptionEnum.FILE_EMPTY);
        }
    }

    /**
     * 图集去空白、去重。
     * 注意：调用方在 images == null 时不要传进来——换成空列表会让 update
     * 把库里图集覆盖成 []，进而删光所有图片。
     */
    private List<String> cleanKeys(List<String> raw) {
        List<String> cleaned = new ArrayList<>(raw.size());
        for (String key : raw) {
            if (StrUtil.isNotBlank(key) && !cleaned.contains(key)) {
                cleaned.add(key);
            }
        }
        return cleaned;
    }

    /**
     * 商品图片上传：校验与 OSS 交互都在 OssTool.uploadImages，本方法只声明规则与目录。
     * 返回 URL（不是 objectName）：前端 uni.uploadFile 拿到的值要能直接给 <image src> 预览。
     * 提交表单时后端会用 ossTool.toObjectName 把 URL 还原成 objectName 再落库，所以库里仍是 key。
     */
    @Override
    public List<String> uploadImages(List<MultipartFile> files) {
        return ossTool.uploadImages(files, OssConstants.ITEM_DIR, ItemConstants.IMAGE_SPEC);
    }

    /**
     * 删除商品（逻辑删除）。
     * removeById 会走 @TableLogic，实际执行 UPDATE item SET deleted=1，数据可恢复。
     * 图片不删：商家从回收站彻底删除时才清理 OSS，此处保留文件以便恢复。
     */
    @Transactional
    @Override
    public void deleteByItemId(Long id, Long shopId) {
        //1.查询商品是否存在（@TableLogic 自动过滤已删除的）
        Item item = getById(id);
        if(item == null){
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }
        //2.只能删除自己店铺的
        if(!Objects.equals(shopId, item.getShopId())){
            throw new CommonException(ExceptionEnum.NO_PERMISSIONS);
        }
        //3.上架中的商品不允许直接删除，避免顾客浏览/下单时商品突然消失
        if (item.getStatus() == Status.ENABLED) {
            throw new CommonException(ExceptionEnum.ITEM_ON_SALE_NOT_DELETABLE);
        }
        //4.逻辑删除 + 清详情缓存
        removeById(id);
        redisTemplate.delete(CACHE_ITEM_KEY + id);
    }

    /**
     * 彻底删除商品（回收站操作）：物理删行 + 清理 OSS 图片。
     * 与 deleteByItemId 的区别：那个是逻辑删除可恢复、保留图片；这个不可逆。
     */
    @Override
    public void delete(Long id, Long shopId) {
        //1.存在性 + 归属校验：自定义 SQL 绕过 @TableLogic，否则回收站里的商品查不到
        Integer exists = baseMapper.selectCountByIdWithDeleted(id, shopId);
        if (exists == null || exists == 0) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }

        //2.先收集图片 objectName：物理删行之后就再也查不到了
        //  images 用 String 取 JSON 原文再手动解析——自定义 SQL 不套用 autoResultMap 的 typeHandler
        List<String> toDelete = new ArrayList<>();
        addKey(toDelete, baseMapper.selectMainImage(id, shopId));
        String imagesJson = baseMapper.selectImagesJson(id, shopId);
        if (StrUtil.isNotBlank(imagesJson)) {
            try {
                for (String key : JSONUtil.toList(imagesJson, String.class)) {
                    addKey(toDelete, key);
                }
            } catch (Exception e) {
                //脏数据不能让删除接口整体失败：记日志，跳过图集清理
                log.error("解析商品图集JSON失败, itemId={}, json={}", id, imagesJson, e);
            }
        }

        //3.物理删除（放在清图之前：DB 失败就不动 OSS，避免图没了但商品还在）
        baseMapper.deletePhysically(id, shopId);

        //4.清详情缓存
        redisTemplate.delete(CACHE_ITEM_KEY + id);

        //5.逐个清理 OSS 图片；单个失败只在 deleteQuietly 内记日志，不影响其余
        toDelete.forEach(this::deleteQuietly);
    }

    /**
     * 恢复逻辑删除的商品。
     * SQL 里限定 deleted = 1，所以未删除的商品、别人的商品、不存在的商品都会返回 0 行。
     */
    @Override
    public void restoreById(Long id, Long shopId) {
        //1.自定义 SQL：@TableLogic 使 getById 查不到 deleted=1 的行，updateById 也改不动 deleted 字段
        int rows = baseMapper.restoreByIdAndShopId(id, shopId);
        if (rows == 0) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }

        //2.清详情缓存：删除时已清过一次，这里再清一次兜住"删除后又被别的请求回填"的情况
        redisTemplate.delete(CACHE_ITEM_KEY + id);
    }

    /**
     * 回收站分页。走自定义 SQL（见 ItemMapper.selectRecyclePage），
     * 因为 lambdaQuery/page 会被 @TableLogic 强制附加 deleted = 0，查不到已删商品。
     */
    @Override
    public PageResult<ItemBriefVO> pageRecycleBin(Long shopId, PageQuery query) {
        Page<ItemBriefVO> page = query.toMpPageDefaultSortByCreateTimeDesc();
        IPage<ItemBriefVO> result = baseMapper.selectRecyclePage(page, shopId);
        //records 已是 ItemBriefVO，直接包装；主图同样在出口拼 URL
        return PageResult.of(result, vo -> {
            vo.setMainImage(ossTool.urlOf(vo.getMainImage()));
            return vo;
        });
    }

    /**
     * 顾客端分类过滤用：一次 group-by 风格的 distinct 查询，避免逐分类 count。
     */
    @Override
    public java.util.Set<Long> listOnSaleCategoryIds(Long shopId) {
        return new java.util.HashSet<>(baseMapper.selectOnSaleCategoryIds(shopId));
    }

    /**
     * 分类占用计数。必须走自定义 SQL（见 ItemMapper.countItemsInCategory）：
     * MP 的 count 会被 @TableLogic 附加 deleted = 0，漏掉回收站里的商品。
     */
    @Override
    public int countItemsInCategory(Long shopId, Long categoryId) {
        return baseMapper.countItemsInCategory(shopId, categoryId);
    }

    private void addKey(List<String> collector, String objectName) {
        if (StrUtil.isNotBlank(objectName) && !collector.contains(objectName)) {
            collector.add(objectName);
        }
    }

    /**
     * 删除被移除的旧图。主图与图集分目录存放、互不重叠，所以各算各的差集即可。
     */
    private void cleanupRemovedImages(List<String> oldUrls, String oldMainImage,
                                      List<String> newUrls, String newMainImage) {
        //图集：新列表里没有的旧图删掉
        if (CollUtil.isNotEmpty(oldUrls)) {
            Set<String> keep = CollUtil.isEmpty(newUrls)
                    ? Set.of() : new HashSet<>(newUrls);
            oldUrls.stream()
                    .filter(StrUtil::isNotBlank)
                    .filter(key -> !keep.contains(key))
                    .forEach(this::deleteQuietly);
        }
        //主图：换了一张就删旧的（图集不会引用它，无需交叉判断）
        if (StrUtil.isNotBlank(oldMainImage) && !oldMainImage.equals(newMainImage)) {
            deleteQuietly(oldMainImage);
        }
    }

    /**
     * 关键词搜店：返回去重后的店铺 id 分页。
     *
     * ⚠️ 三条必要处理：
     * 1) keyword 必须非空 —— LIKE '%%' 会匹配全表，白跑一次全表扫描且结果无意义。
     * 2) 转义 % 和 _ —— 否则用户输入 "%" 就等于"搜一切"，输入 "_" 会误匹配单字符。
     * 3) 分页作用在 DISTINCT 之后的行上（见 ItemMapper.searchShopIds），
     *    total 也用 COUNT(DISTINCT shop_id)，两者条件必须完全一致。
     */
    @Override
    public PageResult<Long> searchShopIds(String keyword, PageQuery query) {
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.isEmpty() || kw.length() > 30) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        String safe = kw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");

        //借用 toMpPage 走一遍 normalize()，拿到被钳制过的 pageNo/pageSize
        //（normalize 是私有方法，不重复实现一套上限逻辑）
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<Object> p = query.toMpPage();
        long total = baseMapper.countSearchShops(safe);
        List<Long> shopIds = total == 0
                ? List.of()
                : baseMapper.searchShopIds(safe, (int) p.getSize(), (p.getCurrent() - 1) * p.getSize());

        PageResult<Long> result = new PageResult<>();
        result.setPage(p.getCurrent());
        result.setSize(p.getSize());
        result.setTotal(total);
        result.setList(shopIds);
        return result;
    }

    @Override
    public List<ItemBriefVO> getHotItem() {
        Long shopId = shopClient.getShopId().getData();
        List<Item> items = lambdaQuery()
                .eq(Item::getShopId, shopId)
                .orderByDesc(Item::getSales).last("LIMIT 4").list();
        List<ItemBriefVO> voList = BeanUtils.copyToList(items, ItemBriefVO.class);
        voList.forEach(vo->{
            vo.setMainImage(ossTool.urlOf(vo.getMainImage()));
        });
        return voList;
    }

    @Override
    public void addLimitItem(List<Item> Items) {
        Long shopId = shopClient.getShopId().getData();
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        if (CollUtil.isEmpty(Items)) {
            throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
        }

        //收集id
        List<Long> ids = new ArrayList<>();
        for (Item item : Items) {
            if (item == null || item.getId() == null) {
                throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
            }
            ids.add(item.getId());
        }
        ids = ids.stream().distinct().collect(Collectors.toList());
        // 校验归属
        List<Item> orignItems = lambdaQuery()
                .in(Item::getId, ids)
                .eq(Item::getShopId, shopId)
                .list();

        if (orignItems.size() != ids.size()) {
            throw new CommonException(ExceptionEnum.NO_PERMISSIONS); // 有不属于该店铺的，或者不存在
        }
        // 把旧数据转成 Map，方便后续根据 id 快速提取对比
        Map<Long, Item> ItemMap = orignItems.stream()
                .collect(Collectors.toMap(Item::getId, item -> item));

        List<Item> updateList = new ArrayList<>();
        for (Item item : Items) {
            Item orignItem = ItemMap.get(item.getId());
            if(orignItem.getPrice().compareTo(item.getSeckillPrice()) < 0) {
                throw new CommonException(ExceptionEnum.PRICE_NOT_RIGHT);
            }
            if(orignItem.getStock()<item.getSeckillStock()){
                throw new CommonException(ExceptionEnum.STOCK_NOT_RIGHT);
            }
            //划拨：活动名额从普通库存里"扣出来"，一条原子 UPDATE 同时完成
            //归属复查 + stock>=num 防并发超拨 + 设置限量价。之后秒杀只动 seckill_stock，不再双扣。
            //⚠️ 必须先于 setIfAbsent 预热成功再算数 —— 见方法末尾的补偿顺序说明
            int moved = baseMapper.allocateSeckill(item.getId(), shopId, item.getSeckillStock(), item.getSeckillPrice());
            if (moved == 0) {
                //并发下别的请求刚把库存买走/划拨走了：当场拒绝，顾客侧永远不会"有名额落不了单"
                throw new CommonException(ExceptionEnum.STOCK_NOT_RIGHT);
            }
            Item update = new Item();
            update.setId(item.getId());
            update.setSeckillPrice(item.getSeckillPrice());
            update.setSeckillStock(item.getSeckillStock());
            updateList.add(update);
        }

        boolean updated = updateBatchById(updateList);

        //Redis 预热的时机很关键：DB 划拨+写入成功后才灌缓存（setIfAbsent 防覆盖正在扣的余量）。
        //若此处 Redis 失败而 DB 已成功 → 活动页显示售罄但 DB 有名额：可接受方向（少卖不误卖），
        //商家重新提交一次活动即可修复；反向（Redis 有 DB 无）才是超卖方向，被上面的先决顺序挡住。
        if (updated) {
            for (Item item : Items) {
                redisTemplate.opsForValue().setIfAbsent(
                        SECKILL_STOCK_KEY + item.getId(), item.getSeckillStock().toString());
                log.info("写入秒杀库存: key={}, value={}", SECKILL_STOCK_KEY + item.getId(), item.getSeckillStock());
            }
        }
    }

    @Override
    public PageResult<ItemVO> pageLimitItems(Long shopId, PageQuery query) {
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        //只查设置过限时价的商品；seckill_stock 已抢完(0)的也返回 —— 商家要看到"已结束"的活动，
        //过滤掉反而让商家以为活动消失了。deleted=0 由 @TableLogic 自动附加
        Page<Item> page = query.toMpPageDefaultSortByCreateTimeDesc();
        lambdaQuery()
                .eq(Item::getShopId, shopId)
                .isNotNull(Item::getSeckillPrice)
                .page(page);

        return PageResult.of(page, po -> {
            ItemVO vo = BeanUtil.copyProperties(po, ItemVO.class);
            vo.setMainImage(ossTool.urlOf(po.getMainImage()));
            return vo;
        });
    }

    @Override
    public int seckillPreDeduct(Long itemId, Long customerId) {
        //keys 必须走 KEYS[]（cluster 路由要求），脚本内用 KEYS[1]/KEYS[2] 引用
        Long r = redisTemplate.execute(SECKILL_SCRIPT,
                List.of(SECKILL_STOCK_KEY + itemId, SECKILL_ORDER_KEY + itemId),
                String.valueOf(customerId));
        //execute 理论不返回 null（脚本必回数字），null 按售罄兜底而不是 NPE
        return r == null ? 1 : r.intValue();
    }

    @Override
    public int seckillRestore(Long itemId, Long customerId) {
        Long r = redisTemplate.execute(SECKILL_RESTORE_SCRIPT,
                List.of(SECKILL_STOCK_KEY + itemId, SECKILL_ORDER_KEY + itemId),
                String.valueOf(customerId));
        //null 视为"未发生回补"返回 0，与幂等空转同语义 —— 宁可少还不许多还
        return r == null ? 0 : r.intValue();
    }

    @Override
    public int deductSeckillStock(Long itemId) {
        return baseMapper.deductSeckillStock(itemId);
    }

    @Override
    public void cancelSeckill(Long itemId, Long shopId) {
        //原子"回拨+清空"：affected=0 说明没有进行中的活动（或不属于本店），幂等空转不报错
        if (baseMapper.cancelSeckill(itemId, shopId) == 0) {
            return;
        }
        //删 Redis 名额与已购集合 —— 活动没了，一人一份的名单也该作废（重开活动时重新划拨重新计）
        redisTemplate.delete(List.of(SECKILL_STOCK_KEY + itemId, SECKILL_ORDER_KEY + itemId));
        log.info("取消限量活动, itemId={}, shopId={}", itemId, shopId);
    }

    /**
     * 顾客端限时购列表：按店铺查全部秒杀品，不分页、不过滤库存。
     * ⚠️ 刻意不加 seckill_stock > 0 —— 售罄商品要留在列表里显示"已抢光"，整排消失反而像数据丢了；
     * "是否还能买"由前端按 seckillStock<=0 判断（抢购接口侧仍会做权威校验，前端判断只为展示）。
     */
    @Override
    public List<ItemBriefVO> listPublicLimitItems(Long shopId) {
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        //status 硬编码上架：不接受外部参数，防顾客看到未发布商品的秒杀信息
        List<Item> items = lambdaQuery()
                .eq(Item::getShopId, shopId)
                .eq(Item::getStatus, Status.ENABLED)
                .isNotNull(Item::getSeckillPrice)
                .list();
        return items.stream().map(po -> {
            ItemBriefVO vo = BeanUtil.copyProperties(po, ItemBriefVO.class);
            vo.setMainImage(ossTool.urlOf(po.getMainImage()));
            return vo;
        }).toList();
    }

    /**
     * 批量取商品快照。购物车/订单展示用，一次查完避免 N+1。
     *
     * 不过滤 status：下架商品仍要出现在购物车里（标灰+"已下架"），
     * 静默丢掉会让用户的购物车莫名少东西、且对不上金额。缺失只发生在商品被彻底删除时。
     */
    @Override
    public List<ItemSnapshotDTO> listSnapshotsByIds(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return List.of();
        }
        //去重：前端可能传重复 id，IN 列表里有重复不影响结果，但先去重更省
        List<Item> items = lambdaQuery()
                .in(Item::getId, new HashSet<>(ids))
                .list();

        return items.stream().map(po -> {
            ItemSnapshotDTO dto = new ItemSnapshotDTO();
            dto.setId(po.getId());
            dto.setName(po.getName());
            dto.setPrice(po.getPrice());
            dto.setUnit(po.getUnit());
            dto.setStock(po.getStock());
            dto.setStatus(po.getStatus());
            //主图存的是 objectName，出口统一拼公网 URL
            dto.setMainImage(ossTool.urlOf(po.getMainImage()));
            return dto;
        }).toList();
    }

    /**
     * 批量扣库存。任一商品不足则整批失败并回滚已扣部分。
     *
     * ⚠️ 原实现是空方法体 —— 调用方以为扣了，实际什么都没做，等于无限超卖。
     * 这里刻意不用 @Transactional：跨多个 UPDATE 的"部分成功"必须靠反向补偿还原，
     * 而本方法的调用方（trade-service）在它自己的事务之外，回滚语义只能由我们自己做干净。
     *
     * @throws CommonException ITEM_NOT_ENOUGH 库存不足（消息里带具体商品）
     */
    @Override
    public void deductStock(List<OrderDetailDTO> items) {
        if (CollUtil.isEmpty(items)) {
            return;
        }
        List<OrderDetailDTO> deducted = new ArrayList<>(items.size());
        for (OrderDetailDTO item : items) {
            if (item.getItemId() == null || item.getNum() == null || item.getNum() <= 0) {
                rollbackDeducted(deducted);
                throw new CommonException(ExceptionEnum.FORMAT_ERROR);
            }
            int affected = baseMapper.deductStock(item.getItemId(), item.getNum());
            if (affected == 0) {
                //抢不到就回滚前面已扣的，否则那些商品的库存凭空消失
                rollbackDeducted(deducted);
                log.warn("库存不足, itemId={}, num={}", item.getItemId(), item.getNum());
                throw new CommonException(ExceptionEnum.ITEM_NOT_ENOUGH);
            }
            deducted.add(item);
        }
    }

    /**
     * 反向补偿。本身失败只记日志：此时数据已不一致，需要人工/对账介入，
     * 继续抛异常只会把真正的原因（库存不足）盖掉。
     */
    private void rollbackDeducted(List<OrderDetailDTO> deducted) {
        for (int i = deducted.size() - 1; i >= 0; i--) {
            OrderDetailDTO d = deducted.get(i);
            try {
                baseMapper.restoreStock(d.getItemId(), d.getNum());
            } catch (Exception e) {
                log.error("库存回滚失败, itemId={}, num={} —— 需人工核对", d.getItemId(), d.getNum(), e);
            }
        }
    }

    @Override
    public List<ItemDTO> queryItemByIds(List<Long> ids) {
        return BeanUtils.copyList(listByIds(ids), ItemDTO.class);
    }

    @Override
    public Integer stockOf(Long itemId, Long shopId) {
        Item item = getById(itemId);
        //不存在与不属于本店同错：不给探测别人商品的信号
        if (item == null || item.getShopId() == null || !item.getShopId().equals(shopId)) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }
        return item.getStock();
    }

    @Override
    public void increaseStock(Long itemId, Integer num, Long shopId) {
        if (num == null || num <= 0) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        if (baseMapper.increaseStock(itemId, shopId, num) == 0) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }
        //详情缓存里带 stock，改完必须失效，否则详情页 5 小时内还是旧库存
        redisTemplate.delete(CACHE_ITEM_KEY + itemId);
    }

    @Override
    public void setStock(Long itemId, Integer stock, Long shopId) {
        //允许设 0（卖完了），但不允许负数；null 直接拒，别让 "没传" 变成 "清空库存"
        if (stock == null || stock < 0) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        if (baseMapper.setStock(itemId, shopId, stock) == 0) {
            throw new CommonException(ExceptionEnum.ITEM_NOT_FOUND);
        }
        redisTemplate.delete(CACHE_ITEM_KEY + itemId);
    }

    @Override
    public void decreaseStock(Long itemId, Integer num, Long shopId) {
        if (num == null || num <= 0) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        if (baseMapper.decreaseStock(itemId, shopId, num) == 0) {
            //affected=0 有两种原因：商品不存在/不归本店，或库存不足。
            //再查一次区分开——把"库存不足"报成"商品不存在"会让商家以为商品丢了
            boolean exists = lambdaQuery().eq(Item::getId, itemId).eq(Item::getShopId, shopId).exists();
            throw new CommonException(exists ? ExceptionEnum.ITEM_NOT_ENOUGH : ExceptionEnum.ITEM_NOT_FOUND);
        }
        redisTemplate.delete(CACHE_ITEM_KEY + itemId);
    }

    /** 清理失败只记日志：DB 已提交，孤立文件可后续用生命周期规则回收 */
    private void deleteQuietly(String objectName) {
        try {
            ossTool.delete(objectName);
        } catch (Exception e) {
            log.error("删除OSS图片失败, objectName={}", objectName, e);
        }
    }
}
