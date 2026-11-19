package com.ba.item.domain.po;

import com.ba.common.enums.Status;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("category")
@Schema(description="分类表")
public class Category implements Serializable {


    private static final long serialVersionUID = 1L;

    @Schema(description =  "分类")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description   = "店铺id")
    private Long shopId;

    @Schema(description   = "分类名称")
    private String name;

    @Schema(description   = "状态")
    private Status status;

    @Schema(description   = "创建时间")
    private LocalDateTime createTime;

    @Schema(description   = "更新时间")
    private LocalDateTime updateTime;

}
