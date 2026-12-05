package com.ba.trade.listener;

import com.ba.api.client.ItemClient;
import com.ba.trade.domain.po.SeckillMsg;
import com.ba.trade.service.IOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SeckillOrderListener {

    private final ItemClient itemClient;

    private final IOrderService orderService;

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name = "trade.seckill.order.queue", durable = "true"),
            exchange = @Exchange(name = "seckillOrder.direct"),
            key = "createOrder"
    ))
    public void handleSeckill(SeckillMsg msg) {
        //消费线程不重建任何登录态（此前手工 setCustomer/removeCustomer 的做法已删）：
        //消息体里的 customerId 是业务事实（订单归谁、扣谁的地址），不是身份凭证；
        //下游 inner 接口统一为 ANY + 归属参数校验，异步链路不再依赖身份头。
        try {
            orderService.SeckillOrder(msg);
        } catch (Exception e) {
            log.error("秒杀落单失败, orderId={},addressId={}", msg.getOrderId(), msg.getAddressId(), e);
            //反向 Lua：还 Redis 名额 + 删标记（脚本内 SREM 判重，重复调用幂等）。
            //注意 DB 侧 deductSeckillStock 若已执行成功，其扣减不会因本方法回滚 ——
            //跨服务伪事务的已知缺口，由对账任务兜底（见 SeckillOrder 第2步注释）
            try {
                itemClient.seckillRestore(msg.getItemId(), msg.getCustomerId());
            } catch (Exception re) {
                //回补也失败：吞掉并告警级日志。这里再抛会让消息无限重投，
                //把一次性故障升级成队列堵塞；名额卡在 Redis 等对账处理更安全
                log.error("秒杀回补失败，名额滞留待对账, itemId={}, customerId={}",
                        msg.getItemId(), msg.getCustomerId(), re);
            }
            //TODO 失败原因落库/推送，供前端轮询显示
        }
    }
}
