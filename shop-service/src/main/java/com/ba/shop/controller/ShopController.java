package com.ba.shop.controller;


import com.ba.api.domain.ShopSnapshotDTO;
import com.ba.common.annotation.RequireIdentity;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.AccessKind;
import com.ba.common.enums.Status;
import com.ba.common.utils.Result;
import com.ba.common.utils.UserContext;
import com.ba.shop.domain.dto.ShopDTO;
import com.ba.shop.domain.vo.ShopPublicVO;
import com.ba.shop.domain.vo.ShopVO;
import com.ba.shop.service.IShopService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/**
 * <p>
 * 店铺表 前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-01
 */
@Tag(name = "店铺相关接口")
@RestController
@RequestMapping("/shop")
@RequiredArgsConstructor
@RequireIdentity(AccessKind.USER_ONLY)
public class ShopController {

    private final IShopService shopService;

    @Operation(summary = "入驻店铺")
    @PutMapping("enter")
    public Result<ShopVO> enterShop(@RequestBody @Validated ShopDTO shopDTO){
        Long userId = UserContext.getUserId();
        return Result.success(shopService.enter(shopDTO,userId));
    }

    @Operation(summary = "修改店铺信息", description = "只提交需要改动的字段，null 字段保持原值")
    @PutMapping("update")
    public Result<ShopVO> updateShop(@RequestBody @Validated ShopDTO shopDTO){
        Long userId = UserContext.getUserId();
        return Result.success(shopService.updateShop(shopDTO, userId));
    }

    @Operation(summary = "上传店铺logo")
    @PostMapping(value = "icon", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<String> uploadLogo(@RequestParam("file") MultipartFile file) {
        return Result.success(shopService.uploadLogo(file));
    }

    @Operation(summary = "获取店铺id")
    @GetMapping("shop")
    public Result<Long> getShopId(){
        Long userId = UserContext.getUserId();
        return Result.success(shopService.getShopId(userId));
    }

    @Operation(summary = "获取店铺详情")
    @GetMapping("detail")
    public Result<ShopVO> detail() {
        Long userId = UserContext.getUserId();
        ShopVO vo = shopService.getShopDetailById(userId);
        return Result.success(vo);
    }

    @Operation(summary = "顾客端店铺公开信息", description = "按 shopId 查，只返回展示字段（不含联系电话等）")
    @GetMapping("public")
    @RequireIdentity(AccessKind.ANY)   //覆盖类级限制：预览接口游客可访问
    public Result<ShopPublicVO> publicDetail(@RequestParam("shopId") Long shopId) {
        return Result.success(shopService.getPublicShop(shopId));
    }

    @Operation(summary = "搜索店铺", description = "按商品关键词返回拥有该商品的营业中店铺；keyword 1~30 字")
    @GetMapping("search")
    @RequireIdentity(AccessKind.ANY)   //游客可搜，与 /shop/list 一致
    public Result<PageResult<ShopPublicVO>> searchShops(
            @RequestParam("keyword") String keyword, PageQuery query) {
        return Result.success(shopService.searchShopsByItem(keyword, query));
    }



    @Operation(summary = "店铺名称快照批量查询（内部）", description = "供购物车/订单标注店名；需顾客身份，且不要加入网关白名单")
    @PostMapping("inner/snapshots")
    @RequireIdentity(AccessKind.CUSTOMER_ONLY)
    public Result<List<ShopSnapshotDTO>> snapshots(@RequestBody List<Long> ids) {
        return Result.success(shopService.listSnapshotsByIds(ids));
    }


    @Operation(summary = "顾客端店铺列表", description = "分页返回营业中的店铺，仅含展示字段；categoryId 不传为全部")
    @GetMapping("list")
    @RequireIdentity(AccessKind.ANY)   //覆盖类级限制：预览接口游客可访问
    public Result<PageResult<ShopPublicVO>> publicList(PageQuery query,
                                                       @RequestParam(value = "categoryId", required = false) Long categoryId) {
        return Result.success(shopService.pagePublicShops(query, categoryId));
    }

    @Operation(summary = "营业/打烊", description = "传目标状态而非翻转：重复提交结果一致。返回变更后的状态")
    @PutMapping("status")
    public Result<Status> changeStatus(@RequestParam("open") boolean open) {
        return Result.success(shopService.changeStatus(open));
    }

}
