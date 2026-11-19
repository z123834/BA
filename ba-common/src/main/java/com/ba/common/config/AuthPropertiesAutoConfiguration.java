package com.ba.common.config;

import com.ba.common.properties.AuthProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 绑定 ba.auth.exclude-paths（servlet 侧）。
 *
 * AuthProperties 本身是纯 POJO、不带 @ConfigurationProperties：
 * - 网关由 com.ba.gateway.config.AuthProperties 子类加注解绑定；
 * - servlet 服务由这里这个带注解的 @Bean 方法绑定。
 *
 * 必须独立成类：若把该 @Bean 放在 MvcConfig 里再让 MvcConfig 构造器注入它，
 * 会形成 bean 自引用循环（"Requested bean is currently in creation"）导致启动失败。
 */
@AutoConfiguration
public class AuthPropertiesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AuthProperties authProperties() {
        return new AuthProperties();
    }
}
