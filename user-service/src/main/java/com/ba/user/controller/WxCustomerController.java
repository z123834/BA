package com.ba.user.controller;

import com.ba.common.annotation.RequireIdentity;
import com.ba.common.enums.AccessKind;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import com.ba.user.domain.dto.AddressDTO;
import com.ba.user.domain.dto.WxLoginDTO;
import com.ba.user.domain.dto.WxUserUpdateDTO;
import com.ba.user.domain.po.Address;
import com.ba.user.domain.po.WxUser;
import com.ba.user.service.IAddressService;
import com.ba.user.service.IWxUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;

/**
 * 微信顾客接口。
 *
 * 与 UserController 分开：那边是商家/账号体系（user 表 + UserContext），
 * 这边是顾客体系（wx_user 表 + CustomerContext）。混在一起最容易出的事故是
 * 拿 wx_user.id 去查 user 表 —— 两张表 id 都是自增，会静默命中错误记录。
 */
@Tag(name = "微信顾客相关接口")
@RestController
@RequestMapping("/wx")
@RequiredArgsConstructor
@RequireIdentity(AccessKind.CUSTOMER_ONLY)
public class WxCustomerController {

    private final IWxUserService wxUserService;

    private final IAddressService addressService;

    @Operation(summary = "微信登录", description = "用 wx.login() 的 code 换取 token；首次登录自动建档")
    @PostMapping("login")
    @RequireIdentity(AccessKind.ANY)   //登录前没有身份，必须放行
    public Result<String> login(@RequestBody @Validated WxLoginDTO dto) {
        return Result.success(wxUserService.login(dto.getCode()));
    }

    @Operation(summary = "当前顾客资料", description = "未登录返回 null，供前端判断是否需要引导登录")
    @GetMapping("me")
    public Result<WxUser> me() {
        return Result.success(wxUserService.current());
    }

    @Operation(summary = "修改昵称/头像", description = "只传要改的字段，null 表示保持原值")
    @PutMapping("update")
    public Result<Void> update(@RequestBody WxUserUpdateDTO dto, HttpServletRequest request) {
        wxUserService.updateInfo(dto, request.getHeader("authorization"));
        return Result.success();
    }

    @Operation(summary = "上传头像", description = "与商家侧同一套规格（1张/≤10MB/常见图片格式），返回完整URL供 update 回传")
    @PostMapping(value = "icon", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<String> uploadIcon(@RequestParam("file") MultipartFile file) {
        return Result.success(wxUserService.uploadIcon(file));
    }

    /* ---------------- 收货地址 ---------------- */

    @Operation(summary = "我的地址列表", description = "默认地址排在最前")
    @GetMapping("address/list")
    public Result<List<Address>> addressList() {
        return Result.success(addressService.listMine());
    }

    @Operation(summary = "保存地址", description = "id 为空即新增，否则修改；isDefault=1 时自动取消其他默认")
    @PostMapping("address/save")
    public Result<Void> saveAddress(@RequestBody @Validated AddressDTO dto) {
        addressService.saveOrEdit(dto);
        return Result.success();
    }

    @Operation(summary = "删除地址")
    @DeleteMapping("address/{id}")
    public Result<Boolean> removeAddress(@PathVariable Long id) {
        return Result.success(addressService.removeOne(id));
    }

    @Operation(summary = "设为默认地址", description = "其余地址自动置为非默认")
    @PutMapping("address/{id}/default")
    public Result<Void> setDefaultAddress(@PathVariable Long id) {
        addressService.setDefault(id);
        return Result.success();
    }

    @Operation(summary = "地址快照（内部）", description = "供下单复制收货信息；返回体含 userId 由调用方校验归属。不要加入网关白名单")
    //ANY：本端点同时被 HTTP 请求线程（普通下单，带顾客 token）和 MQ 消费线程（秒杀落单，无登录态）调用。
    //挂 CUSTOMER_ONLY 曾导致异步链路收到 code=9998、data=null，故障表现成"地址不存在"极难排查 ——
    //内部接口的安全边界是"归属校验在业务层 + 不入网关白名单"，不是身份类型注解；
    //MQ 消息只携带业务事实(customerId/addressId)，不再为消费线程伪造登录态。
    @RequireIdentity(AccessKind.ANY)   //覆盖类级：id 可枚举性低，且 data 不含跨用户信息之外的字段
    @GetMapping("address/inner/{id}")
    public Result<Address> innerAddress(@PathVariable Long id) {
        return Result.success(addressService.snapshotForOrder(id));
    }

    /* ---------------- 余额（模拟支付，内部） ---------------- */

    @Operation(summary = "扣余额（内部）", description = "模拟支付扣款；余额不足返回 data=false。不要加入网关白名单")
    //ANY：调用方是 pay-service（Feign 透传顾客 token 时可用，服务线程直连时也需可用）。
    //customerId 由调用方传入并作为扣款对象 —— 归属信任建立在"内网+不入白名单"上，
    //与 deductStock 等库存写接口同一口径；绝不能反过来要求调用线程持有登录态。
    @RequireIdentity(AccessKind.ANY)
    @PutMapping("balance/inner/deduct")
    public Result<Boolean> deductBalance(@RequestParam("customerId") Long customerId,
                                         @RequestParam("amount") BigDecimal amount) {
        return Result.success(wxUserService.deductBalance(customerId, amount));
    }

    @Operation(summary = "退回余额（内部）", description = "订单取消/退款时回补；与 deduct 对称")
    @RequireIdentity(AccessKind.ANY)   //同上：系统触发的退款链路没有"登录用户"
    @PutMapping("balance/inner/refund")
    public Result<Boolean> refundBalance(@RequestParam("customerId") Long customerId,
                                         @RequestParam("amount") BigDecimal amount) {
        return Result.success(wxUserService.refundBalance(customerId, amount));
    }

    @Operation(summary =  "充值余额")
    @PutMapping("balance/add")
    public Result<Boolean> addBalance(@RequestParam("amount") BigDecimal amount) {
        Long customerId = CustomerContext.getCustomerId();
        return Result.success(wxUserService.addBalance(customerId,amount));
    }


}
