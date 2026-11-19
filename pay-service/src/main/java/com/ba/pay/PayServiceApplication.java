package com.ba.pay;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * @EnableFeignClients 必须有：PayOrderServiceImpl 注入 TradeClient/UserClient，
 * 缺这个注解 bean 不存在、启动即失败（与 trade-service 同类问题）。
 */
@MapperScan("com.ba.pay.mapper")
@EnableFeignClients(basePackages = "com.ba.api.client")
@EnableScheduling
@SpringBootApplication
public class PayServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PayServiceApplication.class, args);
    }

}
