package com.ba.user.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 微信顾客。与 user 表（商家/账号）完全独立：
 * wx_user 没有 phone，而 user.phone 是 NOT NULL —— 两张表的必填项天然不同，
 * 硬塞一张表就得放宽约束或伪造数据，分开更干净。
 */
@Data
@TableName("wx_user")
public class WxUser implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 微信小程序 openid，唯一索引；登录即凭它定位顾客 */
    private String openid;

    /** 微信开放平台 unionid，未绑定开放平台时为空 */
    private String unionid;

    private String nickname;

    /** 头像 objectName（不是 URL），出口用 ossTool.urlOf 拼接 —— 与 item/shop/user 约定一致 */
    private String icon;

    /** 使用状态：1正常 0禁用 */
    private Integer status;

    /**账户余额（元）*/
    private BigDecimal balance;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
