package com.ba.shop.domain.po;

import java.math.BigDecimal;

import com.ba.common.enums.Status;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import java.io.Serializable;


;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * <p>
 * 店铺表
 * </p>
 *
 * @author zjw
 * @since 2026-11-01
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("shop")
@Schema(description = "shop实体")
public class Shop implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "店铺ID")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "所属用户ID(关联user表id)")
    private Long userId;

    @Schema(description = "店铺名称")
    private String shopName;

    @Schema(description = "店铺Logo图片地址")
    private String shopLogo;

    @Schema(description = "店铺分类ID(如餐饮、服饰等)")
    private Long categoryId;

    @Schema(description = "店铺联系电话")
    private String phone;

    @Schema(description = "详细地址")
    private String address;

    @Schema(description = "省份")
    private String province;

    @Schema(description = "城市")
    private String city;

    @Schema(description = "区/县")
    private String district;

    @Schema(description = "店铺简介")
    private String description;

    @Schema(description = "店铺状态：0-关店，1-营业中")
    private Status status;

    @Schema(description = "综合评分(满分5分)")
    private BigDecimal score;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;


}
