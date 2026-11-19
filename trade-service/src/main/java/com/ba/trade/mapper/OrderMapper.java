package com.ba.trade.mapper;

import com.ba.common.enums.OrderStatus;
import com.ba.trade.domain.po.Order;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import lombok.Data;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

/**
 * <p>
 *  Mapper 接口
 * </p>
 *
 * @author zjw
 * @since 2026-11-12
 */
public interface OrderMapper extends BaseMapper<Order> {

    /**
     * 按状态统计本店某时间段内的订单数与实付总额（AI 经营分析用）。
     *
     * ⚠️ order 是 MySQL 保留字，表名必须带反引号 —— PO 上已经这么写了，这里同理。
     * 一次 GROUP BY 出所有状态，替代"每个状态 count 一次"的 6 次查询。
     * create_time 走 idx_shop_create(shop_id, create_time)，时间条件在索引内完成。
     *
     * ⚠️⚠️ 返回类型必须是 POJO，不能用 Map<String,Object>：
     * 本项目的 MP map-underscore-to-camel-case=true 会把列标签 status 转成驼峰键 "status"，
     * 而 OrderStatus 枚举的 getter 恰好也叫 getStatus() —— MyBatis 的 MetaObject 把 Map 的
     * "status" 当成属性路径解析，tinyint(1) 又被 JDBC 驱动映射成 Boolean，
     * 于是 row.get("status") 拿到的是 true/false 而不是数字（实测踩坑两次）。
     * POJO 显式声明字段类型后由 TypeHandler 按目标类型转换，绕开这套反射歧义。
     */
    @Select("SELECT status, COUNT(*) AS cnt, COALESCE(SUM(total_fee), 0) AS amount " +
            "FROM `order` WHERE shop_id = #{shopId} AND create_time >= #{from} " +
            "GROUP BY status")
    List<StatusCountRow> countByStatus(@Param("shopId") Long shopId,
                                       @Param("from") java.time.LocalDateTime from);

    /** 状态聚合行。status 用 OrderStatus 枚举接收：@EnumValue 按 code 匹配 tinyint 值 */
    @Data
    class StatusCountRow {
        private OrderStatus status;
        @TableField("cnt")
        private Integer cnt;
        @TableField("amount")
        private BigDecimal amount;
    }

    /**
     * 销量 Top 商品（按 num 汇总）。明细表自带 shop_id，直接按店过滤即可，
     * 不必先查订单再 join —— 少一次跨表关联。name 是下单时的快照，改名后仍显示历史名。
     * 同理用 POJO 接收，规避 Map 键名反射歧义。
     */
    @Select("SELECT name, SUM(num) AS num, SUM(price * num) AS amount FROM order_detail " +
            "WHERE shop_id = #{shopId} AND create_time >= #{from} " +
            "GROUP BY item_id, name ORDER BY num DESC LIMIT 10")
    List<ItemSalesRow> topItems(@Param("shopId") Long shopId,
                                @Param("from") java.time.LocalDateTime from);

    /** Top 商品行 */
    @Data
    class ItemSalesRow {
        private String name;
        @TableField("num")
        private Integer num;
        @TableField("amount")
        private BigDecimal amount;
    }
}
