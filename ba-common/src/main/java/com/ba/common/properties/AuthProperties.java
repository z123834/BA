package com.ba.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 免登录路径白名单，配置 key：ba.auth.exclude-paths。
 * 网关的 AuthGlobalFilter 与各服务的 UserInfoInterceptor 共用这一份清单，
 * 实际值来自 Nacos 的 ba-exclude.yaml，新增免登录接口只需改那一处。
 */
@Data
public class AuthProperties {

    /** Ant 风格路径，如 /users/login、/webjars/**、/v3/api-docs/** */
    private List<String> excludePaths = new ArrayList<>();
}
