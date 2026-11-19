package com.ba.shop.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ba.shop.config.AiProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 大模型调用封装（OpenAI 兼容 /chat/completions）。
 *
 * 刻意用 hutool HttpRequest 而不是引 spring-ai/openai-sdk：项目里已有 hutool，
 * 一个 HTTP POST 的事不值得为它加一套依赖与自动装配（且会牵动网关/序列化配置）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatService {

    private final AiProperties props;

    /** 一轮对话的条目。role: system / user / assistant */
    public record Msg(String role, String content) {
        public static Msg system(String c) { return new Msg("system", c); }
        public static Msg user(String c)   { return new Msg("user", c); }
        public static Msg ai(String c)     { return new Msg("assistant", c); }
    }

    /**
     * 发起一次对话补全，返回助手回复正文。
     *
     * ⚠️ 失败一律抛 IllegalStateException 由上层转成业务错误码 —— 不静默返回空串，
     * 否则前端显示"AI 没建议"而没人知道是没配 key、超时还是被限流。
     */
    public String chat(List<Msg> messages) {
        if (!props.isEnable() || StrUtil.isBlank(props.getApiKey())) {
            throw new IllegalStateException("AI 分析未启用：请配置 ba.ai.enable=true 与 ba.ai.api-key");
        }

        JSONArray arr = new JSONArray();
        for (Msg m : messages) {
            arr.add(JSONUtil.createObj().set("role", m.role()).set("content", m.content()));
        }
        JSONObject body = JSONUtil.createObj()
                .set("model", props.getModel())
                .set("messages", arr)
                .set("temperature", props.getTemperature())
                .set("stream", false);

        long start = System.currentTimeMillis();
        try (HttpResponse resp = HttpRequest.post(props.getBaseUrl() + "/chat/completions")
                .header("Authorization", "Bearer " + props.getApiKey())
                .header("Content-Type", "application/json")
                .body(body.toString())
                //经营分析是同步长请求，超时给足；单位毫秒
                .timeout(props.getTimeoutSeconds() * 1000)
                .execute()) {

            int status = resp.getStatus();
            String text = resp.body();
            if (status != 200) {
                //只记状态码与响应前 500 字：完整响应可能含 prompt 回显，别整段落日志
                log.error("AI 调用失败, status={}, body={}", status, StrUtil.maxLength(text, 500));
                throw new IllegalStateException("AI 服务返回异常（" + status + "），请稍后重试");
            }
            JSONObject json = JSONUtil.parseObj(text);
            String content = json.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getStr("content");
            log.info("AI 调用成功, model={}, cost={}ms, tokens={}", props.getModel(),
                    System.currentTimeMillis() - start,
                    json.getJSONObject("usage") == null ? "?" : json.getJSONObject("usage").getStr("total_tokens"));
            return content;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("AI 调用异常, baseUrl={}", props.getBaseUrl(), e);
            throw new IllegalStateException("AI 服务不可达：" + e.getMessage(), e);
        }
    }
}
