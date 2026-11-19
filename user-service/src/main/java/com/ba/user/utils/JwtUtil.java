package com.ba.user.utils;

import com.ba.common.enums.IdentityKind;
import com.ba.common.properties.JwtProperties;
import io.jsonwebtoken.Jwts;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.util.Date;

@Component
@RequiredArgsConstructor
public class JwtUtil {

    private final JwtProperties jwtProperties;

    private PrivateKey privateKey;

    @PostConstruct
    public void init() throws Exception {
        KeyStore ks = KeyStore.getInstance("JKS");

        // 2. 从配置类中读取 jks 文件位置并获取流
        try (InputStream in = jwtProperties.getPriKeyLocation().getInputStream()) {
            // 3. 从配置类中读取密码
            ks.load(in, jwtProperties.getPassword().toCharArray());
        }

        // 4. 从配置类中读取别名和密码获取私钥
        this.privateKey = (PrivateKey) ks.getKey(
                jwtProperties.getAlias(),
                jwtProperties.getPassword().toCharArray()
        );
    }

    /**
     * 签发商家/账号身份 token（等价于 createToken(userId, IdentityKind.USER)）。
     */
    public String createToken(Long userId) {
        return createToken(userId, IdentityKind.USER);
    }

    /**
     * 签发带身份类型的 token。
     *
     * type claim 必须显式写入：subject 只是裸 id，而 user.id 与 wx_user.id 都是自增，
     * 光看数字无法判断该去哪张表取人。缺这个 claim 会导致顾客 id 被当成商家 id 使用。
     *
     * @param id   对应表的主键
     * @param kind 身份类型
     */
    public String createToken(Long id, IdentityKind kind) {
        return Jwts.builder()
                .subject(id.toString())
                .claim(JwtProperties.TYPE_CLAIM, (kind == null ? IdentityKind.USER : kind).getValue())
                // 使用配置类中的 tokenTTL
                .expiration(new Date(System.currentTimeMillis() + jwtProperties.getTokenTTL().toMillis()))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }
}
