package com.ba.user.service;

import com.ba.user.domain.dto.WxUserUpdateDTO;
import com.ba.user.domain.po.WxUser;
import com.baomidou.mybatisplus.extension.service.IService;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;

public interface IWxUserService extends IService<WxUser> {

    /**
     * 微信登录：code 换 openid，静默建号，返回 token。
     * token 的 subject 是 wx_user.id，并带 IdentityKind.CUSTOMER —— 下游据此走 CustomerContext。
     */
    String login(String code);

    /** 当前顾客资料；未登录返回 null（预览类接口不强制登录） */
    WxUser current();

    /**
     * 改昵称/头像。null 字段保持原值；两者都不传视为无意义请求。
     * @param token 用于同步会话缓存，避免 /wx/me 读到旧值
     */
    void updateInfo(WxUserUpdateDTO dto, String token);

    /** 上传头像，复用商家侧同一套规格与目录 */
    String uploadIcon(MultipartFile file);

    /**
     * 扣余额（模拟支付用）。
     * @return true 扣成功；false 余额不足或并发下被别人抢先
     */
    boolean deductBalance(Long customerId, java.math.BigDecimal amount);

    /** 加回余额（退款/订单取消） */
    boolean refundBalance(Long customerId, java.math.BigDecimal amount);

    Boolean addBalance(Long customerId, BigDecimal amount);
}
