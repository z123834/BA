package com.ba.trade.domain.po;

import lombok.Data;

//限量订单
@Data
public class SeckillMsg {
    //订单id
    private Long orderId;
    //顾客id
    private Long customerId;
    //商品id
    private Long itemId;
    //地址id
    private Long addressId;
}