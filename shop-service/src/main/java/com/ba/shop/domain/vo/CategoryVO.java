package com.ba.shop.domain.vo;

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

}
