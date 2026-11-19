package com.ba.common.domain;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.experimental.Accessors;
import static com.ba.common.constant.SystemConstants.*;

import java.util.Set;

@Data
@Accessors(chain = true)
@Schema(description = "分页查询条件")
public class PageQuery {

    @Schema(description = "页码")
    @Min(value = 1, message = "页码不能小于1")
    private Integer pageNo = DEFAULT_PAGE_NUM;

    @Schema(description = "每页数量")
    @Min(value = 1, message = "每页查询数量不能小于1")
    private Integer pageSize = DEFAULT_PAGE_SIZE;

    @Schema(description = "是否升序")
    private Boolean isAsc = true;

    @Schema(description = "排序字段")
    private String sortBy;

    /**
     * 允许排序的数据库列名白名单，防止 SQL 注入和未知列报错。
     * 注意：PageQuery 是全局共享的分页对象，不要加入只有部分表才有的列
     * （如 deleted 只在 item 表存在，category/shop 没有），否则对无该列的表
     * 传 sortBy=xxx 会抛 Unknown column 导致 500。
     */
    private static final Set<String> ALLOW_SORT_COLUMNS = Set.of(
            "id", "create_time", "update_time", "price", "stock", "sales","status"
    );

    /** 转成 MyBatis-Plus 的 Page 对象 */
    public <T> Page<T> toMpPage(OrderItem... orderItems) {
        //防止不合理参数
        normalize();
        Page<T> page = new Page<>(pageNo, pageSize);
        if (orderItems != null && orderItems.length > 0) {
            for (OrderItem o : orderItems) page.addOrder(o);
            return page;
        }
        // 只有白名单内的列才参与排序；非法值直接忽略（回退为不指定排序）
        String column = StrUtil.toUnderlineCase(sortBy);
        if (StrUtil.isNotEmpty(sortBy) && ALLOW_SORT_COLUMNS.contains(column)) {
            OrderItem o = new OrderItem();
            o.setAsc(isAsc);
            o.setColumn(column);
            page.addOrder(o);
        }
        return page;
    }

    public <T> Page<T> toMpPageDefaultSortByCreateTimeDesc() {
        //防止不合理参数
        normalize();
        Page<T> page = new Page<>(pageNo, pageSize);
        String column = StrUtil.toUnderlineCase(sortBy);
        if (StrUtil.isBlank(sortBy) || !ALLOW_SORT_COLUMNS.contains(column)) {
            // 未传或非法排序字段 → 默认按创建时间倒序
            OrderItem o = new OrderItem();
            o.setAsc(false);
            o.setColumn("create_time");
            page.addOrder(o);
        } else {
            return toMpPage();
        }
        return page;
    }

    private void normalize() {
        if (pageNo == null || pageNo < 1) pageNo = DEFAULT_PAGE_NUM;
        if (pageSize == null || pageSize < 1) pageSize = DEFAULT_PAGE_SIZE;
        if (pageSize > MAX_PAGE_SIZE) pageSize = MAX_PAGE_SIZE;
    }
}
