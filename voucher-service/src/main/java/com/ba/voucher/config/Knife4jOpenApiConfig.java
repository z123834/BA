package com.ba.voucher.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class Knife4jOpenApiConfig {

    @Bean
    public OpenAPI payOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("智营助手接口文档")
                .description("智营助手优惠券接口文档")
                .version("v1.0.0")
                .contact(new Contact()
                        //联系人占位：真实用户名不进仓库（公开仓库里它会被当作有效账号名尝试）
                        .name("<contact>")
                        .email("3245226813@qq.com")));
    }
}
