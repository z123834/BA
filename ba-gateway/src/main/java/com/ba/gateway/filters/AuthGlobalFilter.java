package com.ba.gateway.filters;

import com.ba.common.exception.UnauthorizedException;
import com.ba.common.properties.JwtProperties;
import com.ba.gateway.config.AuthProperties;
import com.ba.gateway.utils.JwtTool;
import lombok.RequiredArgsConstructor;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.ba.common.constant.RedisConstants.LOGIN_USER_KEY;
import static com.ba.common.constant.RedisConstants.LOGIN_USER_TTL;


@Component
@RequiredArgsConstructor
public class AuthGlobalFilter implements GlobalFilter, Ordered {
    private final AuthProperties authProperties;

    private final JwtTool jwtTool;

    private final AntPathMatcher antPathMatcher = new AntPathMatcher();

    private final ReactiveStringRedisTemplate redisTemplate;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        //1.获取request
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().toString();
        if (path.contains("/inner/")) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }

        //2.判断是否要登录拦截
        if (isExculde(path)) {
            //放行
            return chain.filter(exchange);
        }

        //3.获取token
        String token;
        List<String> headers = request.getHeaders().get("authorization");
        if (headers != null && !headers.isEmpty()) {
            token = headers.get(0);
        } else {
            token = null;
        }

        //4.校验并解析token（验签失败直接 401，不再查 Redis）
        JwtTool.Principal principal;
        try {
            principal = jwtTool.parse(token);
        } catch (UnauthorizedException e) {
            return unauthorized(exchange);
        }

        //5.检查 Redis 中该 token 是否仍有效（已登出/被踢则失效）
        final String userHeader = principal.id().toString();
        final String typeHeader = principal.kind().getValue();
        return redisTemplate.hasKey(LOGIN_USER_KEY + token)
                .flatMap(exists -> {
                    if (Boolean.FALSE.equals(exists)) {
                        return unauthorized(exchange);
                    }
                    // ★ 续期：每次访问都把 TTL 重置回 LOGIN_USER_TTL
                    return redisTemplate.expire(LOGIN_USER_KEY + token, Duration.ofSeconds(LOGIN_USER_TTL))
                            .then(Mono.defer(() -> {
                                ServerWebExchange swe = exchange.mutate()
                                        .request(b -> b.headers(h -> {
                                            //覆盖而非追加：防止客户端自带同名头伪造身份
                                            h.put(JwtProperties.INFO_HEADER, List.of(userHeader));
                                            h.put(JwtProperties.TYPE_HEADER, List.of(typeHeader));
                                        }))
                                        .build();
                                return chain.filter(swe);
                            }));
                });
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        return exchange.getResponse().setComplete();
    }

    private boolean isExculde(String path) {
        for (String pathPattern : authProperties.getExcludePaths()) {
            if (antPathMatcher.match(pathPattern, path)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
