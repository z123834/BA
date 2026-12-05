package com.ba.trade.controller;


import com.ba.api.domain.CheckoutOrderDTO;
import com.ba.api.domain.ShopMetricsDTO;
import com.ba.api.dto.OrderDetailDTO;
import com.ba.common.annotation.RequireIdentity;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.AccessKind;
import com.ba.common.enums.OrderStatus;
import com.ba.common.utils.BeanUtils;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.Result;
import com.ba.trade.domain.dto.OrderFormDTO;
import com.ba.trade.domain.vo.OrderVO;
import com.ba.trade.service.IOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.apache.ibatis.annotations.Param;
import org.checkerframework.checker.units.qual.C;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * <p>
 *  前端控制器
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
@Tag(name = "订单相关接口")
@RestController
@RequestMapping("/order")
@RequiredArgsConstructor
public class OrderController {

    private final IOrderService orderService;

    @Operation(summary = "订单详情", description = "含商品明细与收货信息；只能查自己的订单")
    @GetMapping("{id}")
    public Result<OrderVO> queryOrderById(@PathVariable("id") Long orderId) {
        //归属校验在 service 里做（SQL 条件），不在这里 getById —— 否则漏判就是隐私泄露
        return Result.success(orderService.detailOfMine(orderId));
    }

    @Operation(summary = "我的订单列表", description = "倒序分页；status 不传为全部，可配合待付款/待发货等 tab 筛选")
    @GetMapping("list")
    public Result<PageResult<OrderVO>> queryOrderList(PageQuery query,
                                                      @RequestParam(value = "status", required = false) Integer status) {
        return Result.success(orderService.pageMyOrders(query, OrderStatus.of(status)));
    }

    @Operation(summary = "创建订单", description = "购物车含多个店铺时按店拆单，返回订单 id 列表")
    @PostMapping
    public Result<List<Long>> createOrder(@RequestBody OrderFormDTO orderFormDTO){
        return Result.success(orderService.createOrder(orderFormDTO));
    }

    @Operation(summary = "创建抢购订单")
    @PostMapping("seckill")
    public Result<Long> createSeckillOrder(@RequestParam Long addressId, @RequestParam Long itemId){
        return Result.success(orderService.createSeckillOrder(addressId,itemId));
    }

    @Operation(summary = "商家端本店订单列表",
            description = "店铺由登录态反查；status 不传为全部，可配合待发货等 tab 筛选。明细只含本店条目，不含顾客身份字段")
    @GetMapping("shop/list")
    @RequireIdentity(AccessKind.USER_ONLY)
    public Result<PageResult<OrderVO.ShopOrderVO>> shopOrderList(
            PageQuery query, @RequestParam(value = "status", required = false) Integer status) {
        return Result.success(orderService.pageShopOrders(query, OrderStatus.of(status)));
    }

    @Operation(summary = "商家端本店订单详情",
            description = "归属校验：该单明细里必须有本店条目，否则与'不存在'同错。手机号完整返回（发货用）；他店拆单信息不可见")
    //路径必须避开 "/order/{id}" 的匹配域：顾客端详情是 GET /order/{id}，任何两段式的
    //shop/{id} 都会和它同段数竞争（实测被 {id} 抢走后返回 404"静态资源不存在"）。
    //单段的 shopDetail 与 {id} 虽然也同段数，但 Spring 模式串字面量优先于占位符，稳定归本方法；
    //且 "shopDetail".equals("shop") 为 false，不会被误吞。
    @GetMapping("shopDetail/{id}")
    @RequireIdentity(AccessKind.USER_ONLY)
    public Result<OrderVO.ShopOrderVO> shopOrderDetail(@PathVariable("id") Long orderId) {
        return Result.success(orderService.detailOfShop(orderId));
    }

    @Operation(summary = "商家发货", description = "仅待发货(2)的单可发；物流单号与公司必填并写入收货记录。重复调用报状态错误")
    //路径与 GET /order/{id} 同段数，但本方法是 PUT —— HTTP 方法参与映射匹配，字面量 "ship"
    //不会被 "{orderId}/paid"(PUT) 抢走（两者段结构不同），也不会影响任何 GET 路由
    @PutMapping("shop/{id}/ship")
    @RequireIdentity(AccessKind.USER_ONLY)
    public Result<Void> ship(@PathVariable("id") Long orderId,
                             @RequestParam("logisticsNumber") String logisticsNumber,
                             @RequestParam("logisticsCompany") String logisticsCompany) {
        orderService.ship(orderId, logisticsNumber, logisticsCompany);
        return Result.success();
    }

    @Operation(summary = "确认收货", description = "顾客端；仅已发货(3)的单可确认，重复点击报状态错误")
    @PutMapping("{id}/receive")
    @RequireIdentity(AccessKind.CUSTOMER_ONLY)
    public Result<Void> confirmReceive(@PathVariable("id") Long orderId) {
        orderService.confirmReceive(orderId);
        return Result.success();
    }

    @Operation(summary = "标记订单已支付（内部）", description = "支付成功后由 pay-service 调用；幂等，重复通知只生效一次。不要加入网关白名单")
    @Parameter(name = "orderId", description = "订单id", required = true, in = ParameterIn.PATH)
    @PutMapping("{orderId}/paid")
    @RequireIdentity(AccessKind.CUSTOMER_ONLY)
    public Result<Void> markOrderPaySuccess(@PathVariable("orderId") Long orderId) {
        orderService.markOrderPaySuccess(orderId);
        return Result.success();
    }

    @Operation(summary = "查询订单应付总额（内部）", description = "支付前核算用，避免采信前端金额")
    @GetMapping("inner/fee")
    @RequireIdentity(AccessKind.CUSTOMER_ONLY)
    public Result<java.math.BigDecimal> sumFee(@RequestParam("orderIds") List<Long> orderIds) {
        return Result.success(orderService.sumTotalFee(orderIds));
    }

    @Operation(summary = "店铺经营指标（内部）", description = "AI 分析取数用；shopId 由调用方从登录态反查后传入。不要加入网关白名单")
    @GetMapping("inner/shop-metrics")
    @RequireIdentity(AccessKind.USER_ONLY)
    public Result<ShopMetricsDTO> shopMetrics(@RequestParam("shopId") Long shopId,
                                              @RequestParam(value = "days", defaultValue = "30") Integer days) {
        return Result.success(orderService.shopMetrics(shopId, days));
    }

    @Operation(summary = "结算试算（内部）", description = "确认订单页按购物项现算各店金额与构成，供券服务判定可用券；不落库。不要加入网关白名单")
    @PostMapping("inner/try-calculate")
    @RequireIdentity(AccessKind.CUSTOMER_ONLY)
    public Result<List<CheckoutOrderDTO>> tryCalculate(@RequestBody List<OrderDetailDTO> details) {
        return Result.success(orderService.tryCalculate(details));
    }
}
