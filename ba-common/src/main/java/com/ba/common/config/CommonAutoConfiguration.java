package com.ba.common.config;

import com.ba.common.handler.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;

import java.time.format.DateTimeFormatter;

/**
 * 接口契约的唯一出处。三条规则一次定死，之后不要再逐个字段打补丁：
 *
 *   1. id（Long / long）            -> 字符串
 *   2. 时间（LocalDateTime）        -> "yyyy-MM-dd HH:mm:ss"
 *   3. 状态（带 @EnumValue 的枚举） -> 数字 code
 *
 * ⚠️ 第 3 条不在这里配置，而由每个枚举自己的 @JsonValue 保证
 *    （见 Status / OrderStatus / PayStatus / UserStatus）。
 *    刻意不注册全局 Enum serializer：那会覆盖**所有**枚举，包括没有 @EnumValue 的，
 *    把本来不该改的输出也改了 —— 反射取字段值还引入缓存与哨兵字段的复杂度。
 *    代价是新增枚举必须记得加 @JsonValue；漏了会悄悄变成字符串、前端判断失效且不报错。
 *
 * ⚠️ 金额 BigDecimal 刻意保持数字：前端要做加减。展示可直接用后端给的 xxxText 字符串字段。
 */
@AutoConfiguration
public class CommonAutoConfiguration {

    /** 全局时间格式（序列化和反序列化共用，避免两边不一致） */
    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jsonCustomizer() {
        return builder -> {
            SimpleModule module = new SimpleModule();
            //1.id -> 字符串
            module.addSerializer(Long.class, ToStringSerializer.instance);
            module.addSerializer(Long.TYPE, ToStringSerializer.instance);
            builder.modulesToInstall(module);

            //2.时间 -> 统一格式。不配时 JavaTimeModule 默认输出数组 [2026,11,14,11,37,36]，
            //  前端要按下标拼且月份是 1-based（与 JS 的 0-based 不同），极易出错。
            builder.simpleDateFormat(DATE_TIME_PATTERN);
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);
            builder.serializers(new LocalDateTimeSerializer(fmt));
            //对称支持入站解析；目前无接口接收 LocalDateTime，配上以防将来踩坑
            builder.deserializers(new LocalDateTimeDeserializer(fmt));
        };
    }
}
