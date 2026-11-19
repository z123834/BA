package com.ba.voucher.controller;

import com.ba.common.annotation.RequireIdentity;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.AccessKind;
import com.ba.common.utils.Result;
import com.ba.common.utils.UserContext;
import com.ba.voucher.domain.dto.VoucherDTO;
import com.ba.voucher.domain.po.Voucher;
import com.ba.voucher.domain.vo.VoucherVO;
import com.ba.voucher.service.IVoucherService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-15
 */
@Tag(name = "优惠券相关接口")
@RestController
@RequestMapping("/voucher")
@RequiredArgsConstructor
public class VoucherController {

    private final IVoucherService voucherService;

    @Operation(summary = "新增优惠券", description = "店铺 id 由登录态经 shop-service 反查，前端传的 shopId 不参与")
    @PostMapping("insert")
    public Result insert(@RequestBody @Validated VoucherDTO dto) {
        voucherService.insert(dto);
        return Result.success();
    }


    @Operation(summary = "优惠券列表")
    @GetMapping("list")
    public Result<PageResult<VoucherVO>> list(PageQuery query){
        return Result.success(voucherService.list(query));
    }

    @Operation(summary = "上下架")
    @PostMapping("status/{id}")
    public Result changeStatus(@PathVariable Long id) {
        return Result.success(voucherService.changeStatusById(id));
    }

    @Operation(summary = "每家商店下显示的优惠券列表")
    @GetMapping("list_shop/{shopId}")
    public Result<List<VoucherVO>> listShop(@PathVariable Long shopId){
        return Result.success(voucherService.getVoucherListByShopId(shopId));
    }

}
