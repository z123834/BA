package com.ba.user.domain.dto;


import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "登录表单实体")
public class LoginFormDTO {

    //验证码登录必填、密码登录不用 —— 刻意不加 @NotNull：同一个 DTO 服务两种登录，
    //字段级校验注解会误伤另一条链路；各自的必填校验放在对应 service 方法开头
    @Schema(description = "电话号码（验证码登录、密码登录都用它作账号）")
    private String phone;

    @Schema(description = "验证码（验证码登录必填）")
    private String code;

    @Schema(description = "密码（密码登录必填）")
    private String password;

    @Schema(description = "是否记住我", required = false)
    private Boolean rememberMe = false;
}
