package com.ba.shop.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ba.api.client.TradeClient;
import com.ba.api.domain.ShopMetricsDTO;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.Result;
import com.ba.common.utils.UserContext;
import com.ba.shop.config.AiProperties;
import com.ba.shop.service.IAiAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 经营分析实现。数据 → 提示词 → 模型，三段职责分开写清楚：
 *
 *   metricsOf()  取数（Feign 调 trade，唯一事实来源）
 *   buildSystem() 定角色与硬约束（不许编数字、只谈经营）
 *   ask/report   组装 messages 调模型
 *
 * ⚠️ 关键取舍：喂给模型的只有聚合指标，没有订单明细/顾客信息 ——
 * 第三方模型服务会留存 prompt，少传一个隐私字段就少一分泄露面。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAnalysisServiceImpl implements IAiAnalysisService {

    private final TradeClient tradeClient;

    private final AiChatService aiChatService;

    private final com.ba.shop.service.IShopService shopService;

    private final AiProperties props;

    /** 历史最多带几轮：越多越贵，且早期轮次对当前问题帮助有限 */
    private static final int MAX_HISTORY_ROUNDS = 6;

    @Override
    public String report(int days) {
        ShopMetricsDTO m = metricsOf(days);
        List<AiChatService.Msg> msgs = new ArrayList<>();
        msgs.add(AiChatService.Msg.system(buildSystem(m)));
        msgs.add(AiChatService.Msg.user(
                "请基于以上数据出一份经营分析报告，按【现状概览】【亮点】【问题与风险】【可执行建议】"
                        + "四部分组织，建议要具体到能直接动手做，控制在 500 字内。"));
        return aiChatService.chat(msgs);
    }

    @Override
    public String ask(String question, List<String[]> history, int days) {
        if (StrUtil.isBlank(question)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        //每次追问都重取数据：报告可能是半小时前生成的，期间库存/订单都在变，
        //拿旧快照回答会让模型说"你还有 5 单待发货"而实际早已发完
        ShopMetricsDTO m = metricsOf(days);

        List<AiChatService.Msg> msgs = new ArrayList<>();
        msgs.add(AiChatService.Msg.system(buildSystem(m)));
        if (CollUtil.isNotEmpty(history)) {
            //只保留最近 N 轮，且丢弃空内容 —— 前端可能把未渲染完的气泡也传回来
            int from = Math.max(0, history.size() - MAX_HISTORY_ROUNDS * 2);
            for (String[] h : history.subList(from, history.size())) {
                if (h != null && h.length >= 2 && StrUtil.isAllNotBlank(h[0], h[1])) {
                    msgs.add(new AiChatService.Msg(h[0], h[1]));
                }
            }
        }
        msgs.add(AiChatService.Msg.user(question));
        return aiChatService.chat(msgs);
    }

    /** 取本店指标。shopId 由登录态反查，取不到说明这个账号还没入驻店铺 */
    private ShopMetricsDTO metricsOf(int days) {
        Long shopId = shopService.getShopId(UserContext.getUserId());
        if (shopId == null) {
            throw new CommonException(ExceptionEnum.SHOP_NOT_FOUND);
        }
        Result<ShopMetricsDTO> res = tradeClient.shopMetrics(shopId, Math.max(1, Math.min(days, 365)));
        ShopMetricsDTO m = res == null ? null : res.getData();
        if (m == null) {
            log.warn("拉取经营指标为空, shopId={}, days={}", shopId, days);
            throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
        }
        return m;
    }

    /**
     * system 提示词：先给身份和硬约束，再把数据以 JSON 原样附上。
     *
     * 三条约束都是踩过的坑：
     *   1) "不得编造数字" —— 不写这条，模型会给不存在的商品补销量；
     *   2) "数据缺失要明说" —— voucherDiscountAmount 本期恒为 null，不提醒它会自己圆一个数；
     *   3) "只谈本店经营" —— 否则它会被追问带偏去写代码、聊时事，白烧 token。
     */
    private String buildSystem(ShopMetricsDTO m) {
        //Top 商品截断到配置上限：极端情况下模型输入越长越贵，展示层也用不到几十条
        if (m.getTopItems() != null && m.getTopItems().size() > props.getMaxContextItems()) {
            m.setTopItems(m.getTopItems().subList(0, props.getMaxContextItems()));
        }
        return "你是电商平台的商家经营顾问。下面是一家店铺近 " + daysOf(m) + " 天的真实经营数据（JSON）：\n"
                + JSONUtil.toJsonPrettyStr(m)
                + "\n\n规则：\n"
                + "1. 所有结论必须来自上述数据，禁止编造或推测未出现的数字；\n"
                + "2. 字段为 null 表示该维度暂缺，需要时明确说明\"暂无该数据\"，不要自行填补；\n"
                + "3. 只回答与本店经营相关的问题，其它话题礼貌拒绝；\n"
                + "4. 金额单位是元；建议按优先级排序，每条给出可执行的下一步动作；\n"
                + "5. 用中文回答，简洁专业。\n"
                + "\n补充判断线索：" + hints(m);
    }

    /** 统计天数从 from/to 反推，避免模型自己算日期 */
    private long daysOf(ShopMetricsDTO m) {
        try {
            return java.time.temporal.ChronoUnit.DAYS.between(
                    java.time.LocalDate.parse(m.getFrom()), java.time.LocalDate.parse(m.getTo())) + 1;
        } catch (Exception e) {
            return 30;
        }
    }

    /**
     * 把几个"数字背后的信号"点出来。模型看得懂 JSON，但不一定知道什么算异常 ——
     * 这些阈值是业务经验，写在这里比塞进 prompt 让它自己猜更可靠。
     */
    private String hints(ShopMetricsDTO m) {
        List<String> tips = new ArrayList<>();
        BigDecimal sales = nz(m.getSalesAmount());
        if (nzInt(m.getOrderCount()) == 0) {
            tips.add("区间内无成交订单");
        }
        if (nzInt(m.getUnpaidCount()) > nzInt(m.getOrderCount())) {
            tips.add("未付款订单数高于成交订单数，可能存在下单流失");
        }
        if (nzInt(m.getPendingShipCount()) >= 5) {
            tips.add("待发货积压 " + m.getPendingShipCount() + " 单，履约时效有风险");
        }
        if (sales.compareTo(BigDecimal.ZERO) > 0 && nzInt(m.getOrderCount()) > 0
                && nz(m.getAvgOrderFee()).compareTo(new BigDecimal("20")) < 0) {
            tips.add("客单价偏低（<20 元），可考虑满减凑单或搭售");
        }
        if (nzInt(m.getVoucherOrderCount()) == 0 && nzInt(m.getOrderCount()) > 0) {
            tips.add("有成交但无人用券，优惠券曝光或门槛设置可能不合理");
        }
        return tips.isEmpty() ? "无明显异常信号" : String.join("；", tips);
    }

    private BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private int nzInt(Integer v) {
        return v == null ? 0 : v;
    }
}
