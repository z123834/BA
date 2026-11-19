package com.ba.shop.service;

import java.util.List;

/**
 * AI 经营分析：把本店订单事实交给大模型，产出建议 / 回答追问。
 */
public interface IAiAnalysisService {

    /**
     * 生成经营分析报告（近 days 天）。每次全量重算、不带历史 ——
     * 数据在变，复用旧上下文会让模型基于过期数字给建议。
     */
    String report(int days);

    /**
     * 就本店数据追问。question 必填；history 是前端带来的最近若干轮问答（可空，
     * 每项 [role, content]），服务端不存会话状态 —— 多轮上下文由前端回传，
     * 省一张表和一个缓存，代价是换设备后历史丢失（商家工具场景可接受）。
     */
    String ask(String question, List<String[]> history, int days);
}
