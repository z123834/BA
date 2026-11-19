package com.ba.common.domain;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.function.Function;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "分页返回结果")
public class PageResult<T> {

    @Schema(description = "当前页码")
    private Long page;

    @Schema(description = "每页大小")
    private Long size;

    @Schema(description = "总记录数")
    private Long total;

    @Schema(description = "当前页数据")
    private List<T> list;

    /** 直接把 MP 的 IPage（PO）转成指定 VO 的分页结果 */
    public static <T> PageResult<T> of(IPage<?> page, Class<T> voClass) {
        PageResult<T> result = new PageResult<>();
        result.setPage(page.getCurrent());
        result.setSize(page.getSize());
        result.setTotal(page.getTotal());
        result.setList(BeanUtil.copyToList(page.getRecords(), voClass));
        return result;
    }

    /** 自定义转换逻辑（VO 需要额外组装时用，比如带关联数据） */
    public static <R, T> PageResult<T> of(IPage<R> page, Function<R, T> mapper) {
        PageResult<T> result = new PageResult<>();
        result.setPage(page.getCurrent());
        result.setSize(page.getSize());
        result.setTotal(page.getTotal());
        result.setList(page.getRecords().stream().map(mapper).toList());
        return result;
    }

    /** records 已经是目标类型时直接包装 */
    public static <T> PageResult<T> empty() {
        return new PageResult<>(1L, 0L, 0L, List.of());
    }
}
