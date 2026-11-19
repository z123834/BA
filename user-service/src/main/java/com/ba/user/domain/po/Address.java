package com.ba.user.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;

/**
 * 收货地址。仅归属微信顾客（user_id = wx_user.id），商家不使用本表。
 *
 * ⚠️ 与商家 user.id 同为自增，靠"本表只给顾客用"这条约定隔离。
 * 若将来商家也要存地址，必须加 user_type 列或另建表 —— 否则同号会共用同一批地址。
 */
@Data
@TableName("address")
public class Address implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 顾客ID (wx_user.id) */
    private Long userId;

    private String province;

    private String city;

    /** 县/区 */
    private String town;

    private String mobile;

    /** 详细地址 */
    private String street;

    /** 联系人 */
    private String contact;

    /** 是否默认地址：1-是，0-否 */
    private Integer isDefault;

    private String notes;
}
