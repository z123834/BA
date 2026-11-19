package com.ba.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 网关鉴权白名单。字段定义复用 ba-common 的 AuthProperties，
 * 与 UserInfoInterceptor 共用同一份 Nacos 配置（ba-exclude.yaml），避免两边各维护一套清单。
 */
@Component
@ConfigurationProperties(prefix = "ba.auth")
public class AuthProperties extends com.ba.common.properties.AuthProperties {
}
