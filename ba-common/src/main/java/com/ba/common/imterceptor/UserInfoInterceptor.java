package com.ba.common.imterceptor;

import cn.hutool.core.util.StrUtil;
import com.ba.common.annotation.RequireIdentity;
import com.ba.common.enums.AccessKind;
import com.ba.common.enums.IdentityKind;
import com.ba.common.properties.JwtProperties;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 解析网关透传的身份头，写入对应 Context，并按 {@link RequireIdentity} 做准入校验。
 *
 * ⚠️ 两个 Context 互斥：只填匹配的那一个，绝不互相回退。
 * 若"取不到商家就退回顾客"，所有基于 UserContext 的归属校验都会被顾客身份绕过。
 */
public class UserInfoInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        IdentityKind kind = readIdentity(request);

        //1.按类型分流填充 Context
        Long id = parseId(request.getHeader(JwtProperties.INFO_HEADER));
        if (id != null && kind == IdentityKind.CUSTOMER) {
            CustomerContext.setCustomer(id);
        } else if (id != null) {
            UserContext.setUser(id);
        }

        //2.准入校验
        AccessKind required = resolveRequired(handler);
        if (required == AccessKind.ANY) {
            return true;
        }

        //要求具体身份却没有对应 id，说明未登录或 token 类型不符 —— 一律拒绝
        boolean matched = switch (required) {
            case USER_ONLY -> kind == IdentityKind.USER && UserContext.getUserId() != null;
            case CUSTOMER_ONLY -> kind == IdentityKind.CUSTOMER && CustomerContext.getCustomerId() != null;
            case ANY -> true;
        };

        if (!matched) {
            reject(response, required);
            return false;
        }
        return true;
    }

    /**
     * 读取身份类型。缺失按 USER：存量 token 没有该 claim，它们都是手机验证码签发的。
     */
    private IdentityKind readIdentity(HttpServletRequest request) {
        return IdentityKind.of(request.getHeader(JwtProperties.TYPE_HEADER));
    }

    /** 脏 header（非数字）视为无身份，不让它把后续查询变成 SQL 异常。 */
    private Long parseId(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 方法上的注解优先于类上的；都没有则 ANY。 */
    private AccessKind resolveRequired(Object handler) {
        if (!(handler instanceof HandlerMethod hm)) {
            return AccessKind.ANY;
        }
        RequireIdentity ann = AnnotatedElementUtils.findMergedAnnotation(hm.getMethod(), RequireIdentity.class);
        if (ann == null) {
            ann = AnnotatedElementUtils.findMergedAnnotation(hm.getBeanType(), RequireIdentity.class);
        }
        return ann == null ? AccessKind.ANY : ann.value();
    }

    /**
     * 与 GlobalExceptionHandler 的响应体保持一致（{code,msg,data}），
     * 否则前端要处理两套格式。403 用业务码而非 HTTP 状态，是因为现有约定靠 code 判定。
     */
    private void reject(HttpServletResponse response, AccessKind required) throws Exception {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        String msg = required == AccessKind.USER_ONLY
                ? "该接口仅限商家使用" : "该接口仅限顾客使用";
        response.getWriter().write("{\"code\":9998,\"msg\":\"" + msg + "\",\"data\":null}");
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        //两个都要清：线程复用下漏清任何一个都会串到下一个请求
        UserContext.removeUser();
        CustomerContext.removeCustomer();
    }
}
