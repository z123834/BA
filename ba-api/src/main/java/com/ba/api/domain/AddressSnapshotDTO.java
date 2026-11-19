package com.ba.api.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 跨服务的收货地址快照，供下单时复制进 order_logistics。
 *
 * ⚠️ 下单必须把地址"抄一份"进订单物流表，而不是只存 addressId：
 * 用户事后修改或删除地址，不能改变已经下出去的单的收货地。
 */
@Data
@Schema(description = "收货地址快照（跨服务）")
public class AddressSnapshotDTO {

    @Schema(description = "地址ID")
    private Long id;

    /** 归属校验用：下单时必须确认这个地址属于当前顾客 */
    @Schema(description = "所属顾客ID (wx_user.id)")
    private Long userId;

    @Schema(description = "联系人")
    private String contact;

    @Schema(description = "手机号")
    private String mobile;

    @Schema(description = "省")
    private String province;

    @Schema(description = "市")
    private String city;

    @Schema(description = "区/县")
    private String town;

    @Schema(description = "详细地址")
    private String street;

    @Schema(description = "备注")
    private String notes;
}
