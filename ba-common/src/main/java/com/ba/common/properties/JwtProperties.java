package com.ba.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

import java.time.Duration;

@Data
@ConfigurationProperties(prefix = "ba.jwt")
public class JwtProperties {

    /**
     * JWT 中标识身份类型的 claim 名。签发方（user-service）与验签方（gateway）必须用同一个常量，
     * 硬编码字符串分头修改会导致类型读不到、静默退化成 USER。
     */
    public static final String TYPE_CLAIM = "idKind";

    /** 网关透传给下游的请求头：身份类型 */
    public static final String TYPE_HEADER = "user-type";

    /** 网关透传给下游的请求头：id */
    public static final String INFO_HEADER = "user-info";

    /** 私钥库（只有签发方需要配） */
    private Resource priKeyLocation;
    /** 公钥证书（网关和各服务需要配） */
    private Resource pubKeyLocation;
    private String alias;
    private String password;
    private Duration tokenTTL;
}
