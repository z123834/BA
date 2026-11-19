package com.ba.user.utils;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.user.config.WxMiniappProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 微信小程序 code2session 客户端。
 *
 * 用 hutool HttpUtil（经 ba-common 传递依赖，无需新增库）。
 * 注意微信的错误也返回 HTTP 200，必须看 body 里的 errcode —— 只看状态码会把失败当成功。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WxAuthClient {

    private final WxMiniappProperties props;

    /** 3s 连接 + 读取超时：微信接口正常在几百毫秒内，卡住说明网络异常，不该让登录页一直转 */
    private static final int TIMEOUT_MS = 3000;

    /**
     * @param code wx.login() 得到的一次性凭证
     * @return openid（unionid 可能为空，取决于是否在开放平台绑定）
     */
    public WxSession code2Session(String code) {
        if (!props.isEnabled()) {
            log.error("微信登录未配置：缺少 wx.miniapp.app-id / app-secret");
            throw new CommonException(ExceptionEnum.WX_NOT_CONFIGURED);
        }
        if (code == null || code.isBlank()) {
            throw new CommonException(ExceptionEnum.WX_CODE_INVALID);
        }

        Map<String, Object> form = new HashMap<>(4);
        form.put("appid", props.getAppId());
        form.put("secret", props.getAppSecret());
        form.put("js_code", code.trim());
        form.put("grant_type", "authorization_code");

        String body;
        try {
            body = HttpUtil.get(props.getJscode2sessionUrl(), form, TIMEOUT_MS);
        } catch (Exception e) {
            //不带上 secret；errcode/errmsg 可记，原始响应体可能含 session_key
            log.error("调用微信 code2session 失败", e);
            throw new CommonException(ExceptionEnum.WX_LOGIN_FAILED);
        }

        if (!JSONUtil.isTypeJSON(body)) {
            log.error("微信 code2session 返回非 JSON: {}", body);
            throw new CommonException(ExceptionEnum.WX_LOGIN_FAILED);
        }

        JSONObject json = JSONUtil.parseObj(body);
        Integer errcode = json.getInt("errcode");
        //微信成功时也可能不带 errcode，失败时才带非零值
        if (errcode != null && errcode != 0) {
            log.warn("微信 code2session 业务失败 errcode={}, errmsg={}", errcode, json.getStr("errmsg"));
            throw new CommonException(ExceptionEnum.WX_CODE_INVALID);
        }

        String openid = json.getStr("openid");
        if (openid == null || openid.isBlank()) {
            log.error("微信返回缺少 openid, errmsg={}", json.getStr("errmsg"));
            throw new CommonException(ExceptionEnum.WX_LOGIN_FAILED);
        }

        return new WxSession(openid, json.getStr("unionid"), json.getStr("session_key"));
    }

    /**
     * 微信返回的会话信息。
     * sessionKey 仅用于解密手机号等场景，本期只用 openid，但保留字段避免二次改造。
     */
    public record WxSession(String openid, String unionid, String sessionKey) {
    }
}
