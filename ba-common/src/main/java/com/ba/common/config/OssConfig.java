package com.ba.common.config;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.ba.common.properties.OssProperties;
import com.ba.common.utils.OssTool;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * OSS 自动配置：只暴露 OssTool 工具 bean。
 * 上传接口不在这里注册——API 契约属于业务层，由各服务自己写 controller（如 item-service 的 /items/images）。
 */
@AutoConfiguration
@ConditionalOnClass(OSS.class)
@ConditionalOnProperty(prefix = "oss", name = "enable", havingValue = "true")
@EnableConfigurationProperties(OssProperties.class)
public class OssConfig {

    @Bean
    @ConditionalOnMissingBean
    public OSS ossClient(OssProperties props) {
        return new OSSClientBuilder().build(
                props.getEndpoint(),
                props.getAccessKeyId(),
                props.getAccessKeySecret());
    }

    @Bean
    @ConditionalOnMissingBean
    public OssTool ossTool(OSS ossClient, OssProperties props) {
        return new OssTool(ossClient, props);
    }
}
