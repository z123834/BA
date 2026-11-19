package com.ba.item.domain.vo;

import com.ba.common.enums.Status;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class CategoryVO {

    @Schema(description =  "分类")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description   = "分类名称")
    private String name;

    /**
     * ⚠️ 必须用 Status：item 侧 Category.status 就是 Status 枚举，
     *    而本 VO 由 BeanUtil.copyToList(list, CategoryVO.class) 生成 ——
     *    枚举拷进 Integer 会静默得到 0（已实测），所有分类都会显示成"禁用"。
     *    注意 shop 侧的 Category.status 是 Integer，两边本来就不同，不要照抄。
     */
    @Schema(description   = "状态：0-禁用，1-启用")
    private Status status;
}
