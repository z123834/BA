package com.ba.item.controller;


import cn.hutool.core.thread.ThreadUtil;
import com.ba.api.client.ShopClient;
import com.ba.api.client.UserClient;
import com.ba.api.domain.ItemSnapshotDTO;
import com.ba.api.dto.ItemDTO;
import com.ba.common.annotation.RequireIdentity;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.AccessKind;
import com.ba.common.utils.Result;
import com.ba.item.domain.dto.ItemSaveDTO;
import com.ba.item.domain.dto.OrderDetailDTO;
import com.ba.item.domain.po.Item;
import com.ba.item.domain.vo.ItemBriefVO;
import com.ba.item.domain.vo.ItemVO;
import com.ba.item.service.IItemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * <p>
 * 商品表 前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-03
 */
@Slf4j
@Tag(name = "商品相关接口")
@RestController
@RequestMapping("/items")
@RequiredArgsConstructor
@RequireIdentity(AccessKind.USER_ONLY)
public class ItemController {

    private final IItemService itemService;

    private final ShopClient shopClient;

    @Operation(summary = "获取店铺商品")
    @GetMapping("info")
    public Result<PageResult<ItemBriefVO>> itemsInfo(PageQuery query, Long category_id,
                                                     @RequestParam(value = "status", required = false) Integer status) {
        Long shopId = shopClient.getShopId().getData();
        return Result.success(itemService.pageItemsByShop(shopId, query, category_id, status));
    }

    @Operation(summary = "顾客端商品列表", description = "按店铺查已上架商品，无需登录；status 固定为上架，不接受外部指定")
    @GetMapping("public")
    @RequireIdentity(AccessKind.ANY)   //预览接口，游客可访问
    public Result<PageResult<ItemBriefVO>> publicItems(@RequestParam("shopId") Long shopId,
                                                       PageQuery query,
                                                       @RequestParam(value = "categoryId", required = false) Long categoryId) {
        return Result.success(itemService.pagePublicItems(shopId, query, categoryId));
    }

    @Operation(summary = "获取店铺商品详情")
    @GetMapping("detail/{id}")
    @RequireIdentity(AccessKind.ANY)   //service 层无归属校验，顾客与商家读同一份公开数据
    public Result<ItemVO> itemsInfo(@PathVariable Long id) {
        return Result.success(itemService.getItemById(id));
    }

    @Operation(summary = "批量获取信息", description = "内部接口：下单/结算按 id 取商品。返回裸 List（非 Result），故不要加入网关白名单")
    @GetMapping
    //⚠️ 必须 ANY：顾客下单链路（trade-service）用 CUSTOMER token 经 Feign 调它。
    //  类级 USER_ONLY 会把它拦成 {code:9998,...}，而本方法签名是 List<ItemDTO> ——
    //  Feign 解不开这个对象，报 MismatchedInputException，真实原因被掩盖成反序列化错误。
    @RequireIdentity(AccessKind.ANY)
    public List<ItemDTO> queryItemByIds(@RequestParam("ids") List<Long> ids){
        return itemService.queryItemByIds(ids);
    }

    @Operation(summary = "上下架")
    @PostMapping("status/{id}")
    public Result changeStatus(@PathVariable Long id) {
        Long shopId = shopClient.getShopId().getData();
        return Result.success(itemService.changeStatusById(id,shopId));
    }

    @Operation(summary = "更新商品")
    @PutMapping("update")
    public Result updateItem(@RequestBody ItemVO itemVO) {
        Long shopId = shopClient.getShopId().getData();
        itemService.update(itemVO,shopId);
        return Result.success();
    }

    @Operation(summary = "新增商品")
    @PostMapping("save")
    public Result<Long> saveItem(@RequestBody @Validated ItemSaveDTO dto) {
        Long shopId = shopClient.getShopId().getData();
        return Result.success(itemService.saveItem(dto, shopId));
    }

    @Operation(summary = "上传商品图片", description = "一次可传1~5张，返回URL数组；主图/图集由前端分别放入 mainImage 与 images")
    @PostMapping(value = "images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<List<String>> uploadImages(@RequestParam("files") List<MultipartFile> files) {
        return Result.success(itemService.uploadImages(files));
    }

    @Operation(summary = "查询库存", description = "商家端查本店商品当前库存；只读，不加缓存")
    @GetMapping("stock/{id}")
    public Result<Integer> stock(@PathVariable Long id) {
        return Result.success(itemService.stockOf(id, shopClient.getShopId().getData()));
    }

    @Operation(summary = "盘库/设置库存", description = "把库存直接设为 stock（>=0）。编辑商品已不允许改库存，盘点纠错走这里")
    @PutMapping("stock/{id}")
    public Result setStock(@PathVariable Long id, @RequestParam("stock") Integer stock) {
        itemService.setStock(id, stock, shopClient.getShopId().getData());
        return Result.success();
    }

    @Operation(summary = "增加库存（补货）", description = "库存 + num，num 必须大于 0；不动销量")
    @PutMapping("stock/{id}/increase")
    public Result increaseStock(@PathVariable Long id, @RequestParam("num") Integer num) {
        itemService.increaseStock(id, num, shopClient.getShopId().getData());
        return Result.success();
    }

    @Operation(summary = "减少库存", description = "库存 - num，不会减成负数；库存不足报 6008。报损/盘点用，不动销量")
    @PutMapping("stock/{id}/decrease")
    public Result decreaseStock(@PathVariable Long id, @RequestParam("num") Integer num) {
        itemService.decreaseStock(id, num, shopClient.getShopId().getData());
        return Result.success();
    }

    @Operation(summary = "商品快照批量查询（内部）", description = "供购物车/订单展示用；不要加入网关白名单")
    @PostMapping("inner/snapshots")
    //ANY：顾客链路之外，商家端订单列表也要按 itemId 批量取图。CUSTOMER_ONLY 会把商家 token
    //拦成 {code:9998,data:null}，故障表现是"图片静默全空"而不是报错，排查代价极高。
    //返回字段均为顾客端公开可见的商品信息，放宽身份不扩大数据面。
    @RequireIdentity(AccessKind.ANY)
    public Result<List<ItemSnapshotDTO>> snapshots(@RequestBody List<Long> ids) {
        return Result.success(itemService.listSnapshotsByIds(ids));
    }

    @Operation(summary = "逻辑删除商品")
    @DeleteMapping("deleteItem/{id}")
    public Result deleteItem(@PathVariable Long id) {
        Long shopId = shopClient.getShopId().getData();
        itemService.deleteByItemId(id,shopId);
        return Result.success();
    }

    @Operation(summary = "回收站商品列表", description = "分页查询当前店铺已逻辑删除的商品")
    @GetMapping("recycle")
    public Result<PageResult<ItemBriefVO>> recycleItems(PageQuery query) {
        Long shopId = shopClient.getShopId().getData();
        return Result.success(itemService.pageRecycleBin(shopId, query));
    }

    @Operation(summary = "恢复商品")
    @PostMapping("restore/{id}")
    public Result restore(@PathVariable Long id) {
        Long shopId = shopClient.getShopId().getData();
        itemService.restoreById(id,shopId);
        return Result.success();
    }

    @Operation(summary = "完全删除商品")
    @DeleteMapping("delete/{id}")
    public Result delete(@PathVariable Long id) {
        Long shopId = shopClient.getShopId().getData();
        itemService.delete(id,shopId);
        return Result.success();
    }

    @Operation(summary = "关键词搜店铺id（内部）", description = "返回拥有匹配上架商品的店铺 id 分页；不要加入网关白名单")
    @GetMapping("/inner/search/shop-ids")
    @RequireIdentity(AccessKind.ANY)   //顾客搜索不必登录，与 /items/public 一致
    public Result<PageResult<Long>> searchShopIds(@RequestParam("keyword") String keyword, PageQuery query) {
        return Result.success(itemService.searchShopIds(keyword, query));
    }

    @Operation(summary = "限量商品预扣（内部）", description = "Lua 原子判库存+一人一份+扣减；返回码 0成功/1售罄/2重复，不抛业务异常。不要加入网关白名单")
    @PutMapping("/inner/seckill/pre-deduct")
    //ANY：顾客 token 经 trade Feign 透传过来，身份校验在 trade 入口已完成，这里只认资源归属参数
    @RequireIdentity(AccessKind.ANY)
    public Result<Integer> seckillPreDeduct(@RequestParam("itemId") Long itemId,
                                            @RequestParam("customerId") Long customerId) {
        return Result.success(itemService.seckillPreDeduct(itemId, customerId));
    }

    @Operation(summary = "限量商品回补（内部）", description = "落单失败时由 trade 消费者调用；Lua 内 SREM 判重成功才 INCR，重复调用幂等。不要加入网关白名单")
    @PutMapping("/inner/seckill/restore")
    @RequireIdentity(AccessKind.ANY)   //调用方是 trade 服务线程，无用户上下文，靠内部路径+不入白名单控制暴露面
    public Result<Integer> seckillRestore(@RequestParam("itemId") Long itemId,
                                          @RequestParam("customerId") Long customerId) {
        return Result.success(itemService.seckillRestore(itemId, customerId));
    }

    @Operation(summary = "秒杀DB双扣（内部）", description = "stock 与 seckill_stock 同条 UPDATE 各扣1、sales+1；affected=0 表示任一不足或活动已失效")
    @PutMapping("/inner/seckill/deduct-db")
    @RequireIdentity(AccessKind.ANY)
    public Result<Integer> deductSeckillStock(@RequestParam("itemId") Long itemId) {
        return Result.success(itemService.deductSeckillStock(itemId));
    }

    @Operation(summary = "批量扣减库存（内部）", description = "任一商品不足则整批失败并回滚已扣部分；不要加入网关白名单")
    @PutMapping("/inner/stock/deduct")
    //返回 Result 而不是 void：Feign 调用方要靠 code 区分"库存不足"和其它异常。
    //裸 void + 异常经 GlobalExceptionHandler 也包成 Result，但反序列化到 List<ItemDTO> 那种签名上会错位
    @RequireIdentity(AccessKind.CUSTOMER_ONLY)
    public Result<Void> deductStock(@RequestBody List<OrderDetailDTO> items){
        itemService.deductStock(items);
        return Result.success();
    }

    @Operation(summary = "热销商品")
    @GetMapping("hot")
    public Result<List<ItemBriefVO>> getHotItem(){
        return Result.success(itemService.getHotItem());
    }

    @Operation(summary = "添加限量商品")
    @PutMapping("limit")
    public Result addLimitItem(@RequestBody List<Item> Items){
        itemService.addLimitItem(Items);
        return Result.success();
    }

    @Operation(summary = "取消限量活动", description = "未售名额回拨普通库存并清除 Redis 预热；无进行中活动时静默成功")
    @DeleteMapping("limit/{id}")
    public Result cancelLimitItem(@PathVariable Long id) {
        itemService.cancelSeckill(id, shopClient.getShopId().getData());
        return Result.success();
    }

    @Operation(summary = "查询限量商品(商家)", description = "本店设置过限时价的商品分页，含已抢完的（活动已结束）")
    @GetMapping("limit")
    public Result<PageResult<ItemVO>> selectLimitItems(PageQuery query){
        Long shopId = shopClient.getShopId().getData();
        return Result.success(itemService.pageLimitItems(shopId, query));
    }

    @Operation(summary = "查询限量商品(顾客)", description = "按店铺返回全部秒杀品（含已抢光的），不分页；是否售罄由前端按 seckillStock<=0 判断")
    @GetMapping("public/limit")
    @RequireIdentity(AccessKind.ANY)   //与 /items/public 同口径：浏览免登录
    public Result<List<ItemBriefVO>> publicLimitItems(@RequestParam("shopId") Long shopId){
        return Result.success(itemService.listPublicLimitItems(shopId));
    }


}
