package com.ba.item.service;

import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.dto.ItemDTO;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.item.domain.dto.ItemSaveDTO;
import com.ba.item.domain.dto.OrderDetailDTO;
import com.ba.item.domain.po.Item;
import com.ba.item.domain.vo.ItemBriefVO;
import com.ba.item.domain.vo.ItemVO;
import com.baomidou.mybatisplus.extension.service.IService;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * <p>
 * 商品表 服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-03
 */
public interface IItemService extends IService<Item> {

    PageResult<ItemBriefVO> pageItemsByShop(Long shopId, PageQuery query, Long category_id, Integer status);

    ItemVO getItemById(Long id);

    Void changeStatusById(Long id,Long shopId);

    void update(ItemVO itemVO,Long shopId);

    /**
     * 新增商品，返回新商品 id。
     * @param shopId 服务端从登录态换取，不接受前端传入
     */
    Long saveItem(ItemSaveDTO dto, Long shopId);

    /**
     * 上传商品图片到 OSS，返回公网 URL 列表（可直接给 &lt;image src&gt; 预览）。
     * 一次调用可传 1~5 张；哪张作主图由前端决定，与上传顺序无关。
     * 提交表单时后端会把 URL 还原成 objectName 落库。
     */
    List<String> uploadImages(List<MultipartFile> files);

    void deleteByItemId(Long id, Long shopId);

    void delete(Long id, Long shopId);

    void restoreById(Long id, Long shopId);

    /**
     * 回收站分页：查询当前店铺已逻辑删除的商品。
     * @param shopId 服务端从登录态换取，不接受前端传入
     */
    PageResult<ItemBriefVO> pageRecycleBin(Long shopId, PageQuery query);

    /**
     * 顾客端商品列表：按 shopId 查，只返回上架（status=1）的商品。
     *
     * 与 pageItemsByShop 的区别：那个用登录态推导 shopId（商家看自己的店，含下架品），
     * 这个的 shopId 由调用方指定且强制过滤上架 —— 顾客不该看到别人未发布的商品。
     * 归属安全由 shopId 对应的店铺自行决定可见范围，本方法不做登录校验。
     */
    PageResult<ItemBriefVO> pagePublicItems(Long shopId, PageQuery query, Long categoryId);

    /**
     * 统计某分类下的商品数，含回收站中已逻辑删除的商品。
     * 供删除分类前判断"该分类是否仍被占用"——恢复出来的商品需要它的分类还在。
     */
    int countItemsInCategory(Long shopId, Long categoryId);

    /**
     * 该店铺「有上架商品」的分类 id 集合。
     * 供顾客端分类列表过滤空分类；用一次 group by 完成，替代逐分类 count 的 N+1。
     */
    java.util.Set<Long> listOnSaleCategoryIds(Long shopId);

    /**
     * 按 id 批量取商品快照，供购物车/订单等下游服务展示。
     * 返回顺序不保证与入参一致，调用方按 id 建 Map 取用；已删除的商品不会出现在结果里。
     */
    List<ItemSnapshotDTO> listSnapshotsByIds(java.util.Collection<Long> ids);

    void deductStock(List<OrderDetailDTO> items);

    /** 商家端查本店某商品的当前库存；不存在或不属于本店抛 ITEM_NOT_FOUND */
    Integer stockOf(Long itemId, Long shopId);

    /** 商家补货：库存 + num（num 必须 > 0）。归属校验在 SQL 的 WHERE 里 */
    void increaseStock(Long itemId, Integer num, Long shopId);

    /** 商家减库存：库存 - num，不允许减成负数，不足抛 ITEM_NOT_ENOUGH */
    void decreaseStock(Long itemId, Integer num, Long shopId);

    /** 商家盘库：把库存设为绝对值（>=0）。编辑表单已不允许改库存，盘点/纠错走这里 */
    void setStock(Long itemId, Integer stock, Long shopId);

    List<ItemDTO> queryItemByIds(List<Long> ids);

    /**
     * 按关键词搜商品，返回拥有匹配上架商品的店铺 id（去重分页）。
     * 供 shop-service 组装搜索结果 —— item 才知道哪个商品命中，shop 只负责展示。
     */
    PageResult<Long> searchShopIds(String keyword, PageQuery query);

    List<ItemBriefVO> getHotItem();

    void addLimitItem(List<Item> Items);

    /** 商家端：本店限时商品分页（seckill_price 已设置即视为参与过，含已抢完的） */
    PageResult<ItemVO> pageLimitItems(Long shopId, PageQuery query);

    /**
     * 顾客端：指定店铺的在售限时商品，全量返回不分页（单店秒杀品天然有上限）。
     * 不做库存过滤与排序 —— "已卖完"由前端按 seckillStock<=0 判断展示，
     * 列表要保留售罄商品（显示"已抢光"比整排消失体验好），也不接受外部 status/sortBy。
     */
    List<ItemBriefVO> listPublicLimitItems(Long shopId);

    /**
     * 限量商品预扣（Lua 原子：判库存+一人一份+扣减+打标）。
     * 返回 0 成功 / 1 售罄或未预热 / 2 重复抢购 —— 由调用方（trade）翻译成业务错误，
     * 本方法不抛异常：三种结果都是正常业务态，不是故障。
     */
    int seckillPreDeduct(Long itemId, Long customerId);

    /**
     * 限量商品回补（Lua 原子：SREM 判重成功才 INCR，重复调用不会还两次库存）。
     * 返回 1 回补成功 / 0 本就不在已购集合（幂等空转）。
     */
    int seckillRestore(Long itemId, Long customerId);

    /**
     * 秒杀落库专用扣减：普通 stock 与 seckill_stock 同一条 UPDATE 各扣 1，
     * 双条件（stock>=1 AND seckill_stock>0）保证任一不足即 affected=0。
     * sales 只在这里 +1 —— Redis 预扣不算销量，避免双计。
     * @return affected rows，0 = 库存不足/无活动/已删除 → 消费者据此抛异常走回补
     */
    int deductSeckillStock(Long itemId);

    /**
     * 商家取消限量活动：未售名额回拨普通库存、seckill_* 置 NULL，并删除 Redis 预热 key。
     * 与创建时的划拨对称 —— 名额从哪来回哪去，账不留悬空。
     */
    void cancelSeckill(Long itemId, Long shopId);
}
