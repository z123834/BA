package com.ba.api.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 分类快照（跨服务）。
 *
 * 放在 ba-api 而不是直接复用 item-service 的 CategoryVO：
 * voucher-service 只依赖 ba-api，引用业务模块的 VO 会让两个服务硬耦合
 * （item 改包名/改字段就会连累 voucher）。与 ItemSnapshotDTO 同一套思路。
 */
@Data
@Schema(description = "分类快照（跨服务）")
public class CategorySnapshotDTO {

    @Schema(description = "分类id")
    private Long id;

    @Schema(description = "分类名称")
    private String name;
}
