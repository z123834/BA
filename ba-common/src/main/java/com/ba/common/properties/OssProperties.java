package com.ba.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "oss")
public class OssProperties {

    /** 总开关：false 或未配置时，OSS 自动配置整体不生效 */
    private Boolean enable = false;

    /** 地域节点，如 oss-cn-qingdao.aliyuncs.com */
    private String endpoint;

    /** AccessKey ID（yaml: oss.access-key-id，值来自 local 的 ba.oss.id） */
    private String accessKeyId;

    /** AccessKey Secret（yaml: oss.access-key-secret，值来自 local 的 ba.oss.pw） */
    private String accessKeySecret;

    /** 桶名 */
    private String bucketName;

    /** 默认存放目录前缀，如 item/ */
    private String dir = "";
}
