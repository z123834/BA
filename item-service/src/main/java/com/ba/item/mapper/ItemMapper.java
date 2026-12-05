package com.ba.item.mapper;

import com.ba.item.domain.po.Item;
import com.ba.item.domain.vo.ItemBriefVO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * <p>
 * 商品表 Mapper 接口
 * </p>
 *
 * @author zjw
 * @since 2026-11-03
 */
public interface ItemMapper extends BaseMapper<Item> {

    /**
     * 回收站分页：查已逻辑删除（deleted = 1）的商品。
     *
     * 必须自定义 SQL：BaseMapper 的分页查询会被 @TableLogic 强制附加 deleted = 0，永远查不到已删数据。
     * 实测 PaginationInnerInterceptor 对这种「IPage 作为第一个参数」的注解 SQL 生效，会自动生成 COUNT。
     *
     * SQL 里不写 ORDER BY：排序由 IPage 的 OrderItem 提供（PageQuery 已做列白名单校验），
     * 若此处再写会与拦截器追加的排序叠加成两个 ORDER BY 列。
     *
     * 返回 ItemBriefVO 而非 Item：自定义 SQL 不套用 autoResultMap 的 typeHandler，
     * Item.images（JSON 列）会静默映射成 null；ItemBriefVO 没有 images 字段，规避该问题。
     */
    @Select("SELECT id, name, sub_title, category_id, main_image, price, sales, status " +
            "FROM item WHERE shop_id = #{shopId} AND deleted = 1")
    IPage<ItemBriefVO> selectRecyclePage(IPage<ItemBriefVO> page, @Param("shopId") Long shopId);

    /**
     * 扣库存 + 加销量，单条原子 SQL。
     *
     * ⚠️ `stock >= #{num}` 是防超卖的关键：并发下两个请求同时读到 stock=1 都去扣，
     * 没有这个条件就会扣成 -1。靠 affected rows 判断是否抢到（0 = 库存不足）。
     * deleted = 0 必须显式写：自定义 SQL 不走 @TableLogic。
     */
    @Update("UPDATE item SET stock = stock - #{num}, sales = sales + #{num} " +
            "WHERE id = #{itemId} AND stock >= #{num} AND deleted = 0")
    int deductStock(@Param("itemId") Long itemId, @Param("num") Integer num);

    /**
     * 秒杀落库扣减：只扣活动库存。
     *
     * ⚠️ 库存模型（与商家设置活动时对齐）：seckill_stock 是创建活动时从普通 stock
     *   "划拨"出来的独立名额池 —— 划拨那一刻普通库存已经扣过，这里再动 stock 就是双扣。
     *   sales +1 保留：销量以真实落单计，Redis 预扣阶段不计。
     *   affected=0 只剩一种含义：活动库存耗尽（Redis 丢数据后的漂移防线）。
     */
    @Update("UPDATE item SET seckill_stock = seckill_stock - 1, sales = sales + 1 " +
            "WHERE id = #{itemId} AND seckill_stock > 0 AND deleted = 0")
    int deductSeckillStock(@Param("itemId") Long itemId);

    /**
     * 活动创建时的库存划拨：stock - num、seckill_stock/seckill_price 同步写入。
     * 条件 UPDATE 原子完成三件事：归属校验(shop_id)、防超拨(stock>=num)、防覆盖进行中活动
     * （seckill_stock IS NULL OR =0 —— 活动有剩余名额时要求商家先取消再重设，避免两笔活动混账）。
     */
    @Update("UPDATE item SET stock = stock - #{num}, seckill_stock = #{num}, seckill_price = #{price} " +
            "WHERE id = #{itemId} AND shop_id = #{shopId} AND deleted = 0 AND stock >= #{num} " +
            "AND (seckill_stock IS NULL OR seckill_stock = 0)")
    int allocateSeckill(@Param("itemId") Long itemId, @Param("shopId") Long shopId,
                        @Param("num") Integer num, @Param("price") java.math.BigDecimal price);

    /**
     * 取消限量活动：未售出的活动名额回拨给普通库存（一条 UPDATE 原子完成两列迁移）。
     * seckill_stock/seckill_price 置 NULL 同时表示"非限时商品"——列表页的 IS NOT NULL
     * 过滤依赖这个语义，所以不能留着余量不清。WHERE 带 shop_id 做归属校验。
     */
    @Update("UPDATE item SET stock = stock + COALESCE(seckill_stock, 0), " +
            "seckill_stock = NULL, seckill_price = NULL " +
            "WHERE id = #{itemId} AND shop_id = #{shopId} AND deleted = 0 AND seckill_stock IS NOT NULL")
    int cancelSeckill(@Param("itemId") Long itemId, @Param("shopId") Long shopId);

    /**
     * 回滚库存（下单失败补偿、订单取消/超时）。与 deductStock 对称。
     * 不做上限校验：加回去不会超过原始库存。
     */
    @Update("UPDATE item SET stock = stock + #{num}, sales = GREATEST(sales - #{num}, 0) " +
            "WHERE id = #{itemId} AND deleted = 0")
    int restoreStock(@Param("itemId") Long itemId, @Param("num") Integer num);

    /**
     * 商家补货：库存 + N。店铺条件写进 WHERE，一条 SQL 同时完成"归属校验 + 加库存"，
     * affected=0 即"不存在/不是本店商品/已删除"。不动 sales —— 补货不是销量。
     */
    @Update("UPDATE item SET stock = stock + #{num} WHERE id = #{itemId} AND shop_id = #{shopId} AND deleted = 0")
    int increaseStock(@Param("itemId") Long itemId, @Param("shopId") Long shopId, @Param("num") Integer num);

    /**
     * 商家盘库：直接把库存设成绝对值（表单编辑已不再允许改库存，盘点必须走这里）。
     * 与增减相比它是"覆盖"，语义上以商家盘点的实物数为准，所以不做 stock >= 判断。
     */
    @Update("UPDATE item SET stock = #{stock} WHERE id = #{itemId} AND shop_id = #{shopId} AND deleted = 0")
    int setStock(@Param("itemId") Long itemId, @Param("shopId") Long shopId, @Param("stock") Integer stock);

    /**
     * 商家减库存（报损/盘点）。与补货对称，但多一个 `stock >= #{num}`：
     * 并发下两个减库存请求同时读到 stock=1，没有这个条件会减成负数。
     * affected=0 有两种原因（不存在/非本店 vs 库存不足），由 service 再区分后报错。
     */
    @Update("UPDATE item SET stock = stock - #{num} " +
            "WHERE id = #{itemId} AND shop_id = #{shopId} AND deleted = 0 AND stock >= #{num}")
    int decreaseStock(@Param("itemId") Long itemId, @Param("shopId") Long shopId, @Param("num") Integer num);

    /**
     * 按关键词搜索，返回拥有匹配商品的店铺 id（去重 + 分页）。
     *
     * ⚠️ DISTINCT 必须在 LIMIT 之前完成 —— 这是本查询的关键。
     *    如果先查商品再在内存里 distinct + 分页，会出现"命中 500 条商品分布在 30 家店，
     *    但 LIMIT 10 只取到 3 家店"的错误结果：用户看到共 3 家，实际有 30 家。
     *    所以分页作用在去重后的行上，total 也用 COUNT(DISTINCT shop_id)。
     *
     * ⚠️ deleted = 0 与 status = 1 都要显式写：自定义 SQL 不走 @TableLogic，
     *    且顾客不该搜到已下架商品所属的店。
     *
     * ⚠️ LIKE '%kw%' 无法走索引，是全表扫描。当前数据量可接受；
     *    若将来量大，应改全文索引或 ES，而不是继续加 LIKE。
     */
    @Select("SELECT DISTINCT shop_id FROM item " +
            "WHERE deleted = 0 AND status = 1 " +
            "AND (name LIKE CONCAT('%', #{keyword}, '%') OR sub_title LIKE CONCAT('%', #{keyword}, '%')) " +
            "ORDER BY shop_id LIMIT #{limit} OFFSET #{offset}")
    java.util.List<Long> searchShopIds(@Param("keyword") String keyword,
                                       @Param("limit") int limit,
                                       @Param("offset") long offset);

    /** 满足条件的去重店铺数，作为分页 total。条件必须与 searchShopIds 完全一致，否则页数对不上。 */
    @Select("SELECT COUNT(DISTINCT shop_id) FROM item " +
            "WHERE deleted = 0 AND status = 1 " +
            "AND (name LIKE CONCAT('%', #{keyword}, '%') OR sub_title LIKE CONCAT('%', #{keyword}, '%'))")
    long countSearchShops(@Param("keyword") String keyword);

    /**
     * 该店铺下有上架商品的分类 id。
     * deleted = 0 显式写出：自定义 SQL 不走 @TableLogic 自动附加（已由 countItemsInCategory 的
     * 「故意不过滤」用法反向印证——同一种自定义写法能保留已删行，说明框架没帮忙加条件）。
     */
    @Select("SELECT DISTINCT category_id FROM item " +
            "WHERE shop_id = #{shopId} AND status = 1 AND deleted = 0 AND category_id IS NOT NULL")
    java.util.List<Long> selectOnSaleCategoryIds(@Param("shopId") Long shopId);

    /**
     * 统计某分类下的商品数，**包含已逻辑删除的**（回收站里的商品将来可能被恢复，它的分类此刻仍不能删）。
     *
     * 必须自定义 SQL：BaseMapper.selectCount / lambdaQuery().count() 会被 @TableLogic 附加
     * deleted = 0，只统计在售商品，导致"商品进回收站后分类就能被删掉"，
     * 之后恢复商品会得到一个指向不存在分类的悬空 category_id。
     */
    @Select("SELECT COUNT(*) FROM item WHERE shop_id = #{shopId} AND category_id = #{categoryId}")
    int countItemsInCategory(@Param("shopId") Long shopId, @Param("categoryId") Long categoryId);

    /**
     * 按 id + shopId 统计行数，**不过滤 deleted**（回收站里的商品也要算存在）。
     * 返回非 0 即代表该商品属于这个店铺；用 COUNT 而非实体查询，避免 JSON 列的映射问题。
     */
    @Select("SELECT COUNT(*) FROM item WHERE id = #{id} AND shop_id = #{shopId}")
    Integer selectCountByIdWithDeleted(@Param("id") Long id, @Param("shopId") Long shopId);

    /**
     * 取商品主图 URL（可为 null）。用于彻底删除前收集待清理的 OSS 文件。
     *
     * 为什么返回 String 而不是 Item：images 是 JSON 列，靠 @TableField(JacksonTypeHandler)
     * + @TableName(autoResultMap=true) 才能映射成 List<String>，而 autoResultMap 只作用于
     * MyBatis-Plus 自动生成的方法，自定义 SQL 不走它。这里只取字符串列，由调用方手动解析。
     *
     * shop_id 条件兼作归属校验；不加 deleted 过滤，回收站里的商品也要能查到。
     */
    @Select("SELECT main_image FROM item WHERE id = #{id} AND shop_id = #{shopId}")
    String selectMainImage(@Param("id") Long id, @Param("shopId") Long shopId);

    /**
     * 取商品图集的 JSON 原文（形如 ["https://...","https://..."]），可为 null。
     * 用 JSONUtil.toList 解析，绕开 typeHandler 在自定义 SQL 上不生效的问题。
     */
    @Select("SELECT images FROM item WHERE id = #{id} AND shop_id = #{shopId}")
    String selectImagesJson(@Param("id") Long id, @Param("shopId") Long shopId);

    /**
     * 恢复逻辑删除的商品：deleted 1 → 0。
     *
     * 必须自定义 SQL：@TableLogic 会把 deleted 排除在可更新字段之外，
     * updateById/lambdaUpdate 生成的 SET 子句里没有 deleted（实测会退化成空 SET 的语法错误），
     * selectById 也查不到 deleted=1 的行。框架层无法完成恢复，只能显式 UPDATE。
     */
    @Update("UPDATE item SET deleted = 0 WHERE id = #{id} AND shop_id = #{shopId} AND deleted = 1")
    int restoreByIdAndShopId(@Param("id") Long id, @Param("shopId") Long shopId);

    /**
     * 物理删除：直接 DELETE 行，绕过 @TableLogic（框架默认只会 UPDATE deleted=1）。
     */
    @Delete("DELETE FROM item WHERE id = #{id} AND shop_id = #{shopId}")
    int deletePhysically(@Param("id") Long id, @Param("shopId") Long shopId);
}
