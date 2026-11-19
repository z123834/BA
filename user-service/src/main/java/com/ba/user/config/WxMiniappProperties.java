package com.ba.user.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 微信小程序凭据。配置前缀 wx.miniapp，值来自环境变量（不要写死在 yaml）。
 *
 * ⚠️ secret 缺失时 enabled 为 false，登录接口直接返回明确错误而不是发起注定失败的请求 ——
 * 否则报错会是微信侧的 41002/40013，排查成本高。
 */
@Data
@Component
@ConfigurationProperties(prefix = "wx.miniapp")
public class WxMiniappProperties {

    private String appId;

    private String appSecret;

    /** code2session 地址，一般无需改 */
    private String jscode2sessionUrl = "https://api.weixin.qq.com/sns/jscode2session";

    /** 凭据齐备才允许走微信登录 */
    public boolean isEnabled() {
        return appId != null && !appId.isBlank()
                && appSecret != null && !appSecret.isBlank();
    }
}
