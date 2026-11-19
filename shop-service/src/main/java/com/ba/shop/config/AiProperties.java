package com.ba.shop.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 经营分析配置。值来自本模块 application.yaml（不走 Nacos）；
 * api-key 用 ${DEEPSEEK_API_KEY} 占位符从环境变量注入 —— yaml 会提交进 git，
 * 明文 key 绝不能写进去（.env 已在 .gitignore，IDEA 运行配置加载它）。
 *
 * <pre>
 * ba:
 *   ai:
 *     enable: true
 *     base-url: https://api.deepseek.com
 *     model: deepseek-chat
 *     api-key: ${DEEPSEEK_API_KEY}
 * </pre>
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "ba.ai")
public class AiProperties {

    /** 关掉时接口直接返回"AI 分析未启用"，不影响其它功能 —— 没 key 的同事也能启动服务 */
    private boolean enable = false;

    /** OpenAI 兼容基址，DeepSeek 为 https://api.deepseek.com */
    private String baseUrl = "https://api.deepseek.com";

    private String apiKey;

    private String model = "deepseek-chat";

    /** 单次请求超时（秒）。模型响应慢，默认给足 60s；网关侧超时需大于此值 */
    private int timeoutSeconds = 60;

    /** 采样温度：经营分析要稳定、少发挥，取低值 */
    private double temperature = 0.4;

    /** 送进模型的店铺数据条数上限，防提示词无限膨胀（费用与截断风险都来自这里） */
    private int maxContextItems = 20;
}
