package com.ba.gateway.utils;

import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.IdentityKind;
import com.ba.common.exception.UnauthorizedException;
import com.ba.common.properties.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.security.PublicKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

@Component
public class JwtTool {
    private JwtParser jwtParser;

    @PostConstruct
    public void init() throws Exception {
        // 加载 resources 下的 ba-public.cer
        InputStream in = getClass().getClassLoader().getResourceAsStream("ba-public.cer");
        if (in == null) {
            throw new RuntimeException("网关未找到公钥文件 ba-public.cer");
        }

        // 解析证书获取公钥
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        Certificate cert = cf.generateCertificate(in);
        PublicKey publicKey = cert.getPublicKey();

        // 构建验签解析器
        this.jwtParser = Jwts.parser()
                .verifyWith(publicKey)
                .build();
    }

    /**
     * 解析 Token 并返回用户 ID
     */
    public Long parseToken(String token) {
        return parse(token).id();
    }

    /**
     * 解析出 id 与身份类型。type claim 缺失时按 USER 处理（存量 token 兼容）。
     */
    public Principal parse(String token) {
        try {
            Claims claims = jwtParser.parseSignedClaims(token).getPayload();
            Long id = Long.valueOf(claims.getSubject());
            IdentityKind kind = IdentityKind.of(claims.get(JwtProperties.TYPE_CLAIM, String.class));
            return new Principal(id, kind);
        } catch (NumberFormatException e) {
            //subject 不是数字：属于非法/伪造 token，必须拒绝而不是当成未知类型放行
            throw new UnauthorizedException(ExceptionEnum.USER_NOT_LOGIN);
        } catch (Exception e) {
            throw new UnauthorizedException(ExceptionEnum.USER_NOT_LOGIN);
        }
    }

    /** 网关鉴权后的调用方身份 */
    public record Principal(Long id, IdentityKind kind) {
    }
}
