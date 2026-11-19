package com.ba.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 通用启用/冻结状态（对应数据库 tinyint 列）。
 * status 字段必须标 @EnumValue：否则 MyBatis 会用 EnumTypeHandler 按枚举名解析，
 * 读到数字值时抛 "No enum constant Status.1"。参见 UserStatus 的同款写法。
 *
 * ⚠️ getStatus() 上的 @JsonValue 让所有引用本枚举的响应字段输出 0/1 而不是 "FROZEN"/"ENABLED"。
 *    影响面：ShopVO、CartVO.selected、ItemSnapshotDTO.status —— 一处声明三处生效。
 *    项目约定是「PO/DTO 内部用枚举保类型安全，对前端一律吐数字」，与 OrderVO/ItemVO 一致。
 *
 * ⚠️ 这是**破坏性变更**：前端若已有 selected === 'ENABLED' 之类的判断，必须同步改成数字。
 */
@Getter
public enum Status {
    FROZEN(0),
    ENABLED(1);

    @EnumValue
    private final Integer status;

    Status(Integer value) {
        this.status = value;
    }

    /**
     * 手写而非依赖 Lombok：@JsonValue 要落在 getter 上，
     * 而 Lombok 生成的方法上加注解脱节器不直观。显式写出来也便于说明影响面。
     */
    @JsonValue
    public Integer getStatus() {
        return status;
    }
}

