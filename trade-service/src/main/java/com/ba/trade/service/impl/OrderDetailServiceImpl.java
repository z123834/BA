package com.ba.trade.service.impl;

import com.ba.trade.domain.po.OrderDetail;
import com.ba.trade.mapper.OrderDetailMapper;
import com.ba.trade.service.IOrderDetailService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 订单明细（商品快照） 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
@Service
public class OrderDetailServiceImpl extends ServiceImpl<OrderDetailMapper, OrderDetail> implements IOrderDetailService {

}
