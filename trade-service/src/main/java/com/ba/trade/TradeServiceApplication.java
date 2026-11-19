package com.ba.trade;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * @MapperScan 与 @EnableFeignClients 都必须有：
 * 缺前者三个 Mapper 不会生成 bean（启动即失败），
 * 缺后者 ItemClient/CartClient/UserClient 注入不到 OrderServiceImpl。
 * @EnableScheduling 留给订单超时取消的扫表任务，避免将来又漏配置。
 */
@MapperScan("com.ba.trade.mapper")
@EnableFeignClients(basePackages = "com.ba.api.client")
@EnableScheduling
@SpringBootApplication
public class TradeServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(TradeServiceApplication.class, args);
    }

}
