package com.ba.api.config;

import cn.hutool.core.util.StrUtil;
import com.ba.common.enums.IdentityKind;
import com.ba.common.properties.JwtProperties;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.UserContext;
import feign.Logger;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public class DefaultFeignConfig {

    @Bean
    public Logger.Level feignLoggerLevel() {
        return Logger.Level.FULL;
    }

    @Bean
    public RequestInterceptor userInfoRequestInterceptor() {
        return template -> {
            // 把当前线程的 userId 透传给被调服务
            Long userId = UserContext.getUserId();
            if (userId != null) {
                template.header("user-info", userId.toString());
            }
            //MQ 消费线程等无请求上下文的场景：HTTP 入口拦截器不会运行，CustomerContext 由
            //listener 手工重建（见 SeckillOrderListener），但这里不读它的话身份头就发不出去，
            //下游 CUSTOMER_ONLY 接口收到裸请求 → code=9998、data=null，故障表现成"地址不存在"。
            //商家抢购链路同样可能走异步，两个 Context 都兜。
            Long customerId = CustomerContext.getCustomerId();
            if (customerId != null) {
                template.header(JwtProperties.INFO_HEADER, customerId.toString());
                template.header(JwtProperties.TYPE_HEADER, IdentityKind.CUSTOMER.getValue());
            }
            forwardAuthHeaders(template);
        };
    }

    /**
     * 原样转发身份相关的请求头。
     *
     * 为什么必须有：Feign 走 Nacos 直连、不经过网关，所以没有任何人会替它重建
     * user-info / user-type / authorization。只靠上面的 UserContext 分支时，
     * 顾客身份（CustomerContext）根本不会被写出 —— 下游的 CUSTOMER_ONLY 接口会一律拒绝。
     * 直接透传入站原始头最可靠：身份由发出方验证过，中间不再二次推断。
     *
     * ⚠️ 异步线程里 RequestContextHolder 拿不到上下文，届时需改用可传递的 ThreadLocal
     * 或装饰过的 Executor，否则这里会静默不带头。
     */
    private void forwardAuthHeaders(RequestTemplate template) {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return;
        }
        HttpServletRequest request = attrs.getRequest();
        copy(request, template, "authorization");
        copy(request, template, JwtProperties.INFO_HEADER);
        copy(request, template, JwtProperties.TYPE_HEADER);
    }

    private void copy(HttpServletRequest from, RequestTemplate to, String name) {
        String value = from.getHeader(name);
        if (StrUtil.isNotBlank(value)) {
            //先删再写：避免与上面 UserContext 分支叠加出重复头
            to.removeHeader(name);
            to.header(name, value);
        }
    }

}
