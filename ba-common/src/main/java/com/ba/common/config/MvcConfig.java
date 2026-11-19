package com.ba.common.config;

import com.ba.common.imterceptor.UserInfoInterceptor;
import com.ba.common.properties.AuthProperties;
import com.ba.common.properties.JwtProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@ConditionalOnClass(DispatcherServlet.class)
@EnableConfigurationProperties(JwtProperties.class)
public class MvcConfig implements WebMvcConfigurer {

    /**
     * 白名单来自 Nacos 的 ba-exclude.yaml（key: ba.auth.exclude-paths），
     * 与网关共用同一份配置，新增免登录接口只需改那一处。
     * bean 由 AuthPropertiesAutoConfiguration 提供，这里只注入使用。
     */
    private final AuthProperties authProperties;

    public MvcConfig(AuthProperties authProperties) {
        this.authProperties = authProperties;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new UserInfoInterceptor())
                .addPathPatterns("/**")
                .excludePathPatterns(authProperties.getExcludePaths());
    }
}
