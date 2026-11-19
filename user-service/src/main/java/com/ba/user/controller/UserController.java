package com.ba.user.controller;

import cn.hutool.core.util.StrUtil;
import com.ba.common.annotation.RequireIdentity;
import com.ba.common.enums.AccessKind;
import com.ba.common.utils.Result;
import com.ba.common.utils.UserContext;
import com.ba.user.domain.dto.ChangePhoneDTO;
import com.ba.user.domain.dto.UpdatePasswordDto;
import com.ba.user.domain.dto.LoginFormDTO;
import com.ba.user.domain.dto.UserDTO;
import com.ba.user.domain.dto.VerifyPhoneDTO;
import com.ba.user.service.IUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;


@Tag(name = "用户相关接口")
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
@RequireIdentity(AccessKind.USER_ONLY)
public class UserController {

    private final IUserService userService;

    /**
     * 发送手机验证码
     */
    @Operation(summary = "发送验证码")
    @PostMapping("code")
    @RequireIdentity(AccessKind.ANY)   //登录前接口，此时还没有任何身份
    public Result<Void> sendCode(@RequestParam("phone") String phone) {
        // TODO 发送短信验证码并保存验证码
        userService.sendCode(phone);
        return Result.success();
    }

    @Operation(summary = "用户登录接口")
    @PostMapping("login")
    @RequireIdentity(AccessKind.ANY)   //登录前接口
    public Result<String> login(@RequestBody @Validated LoginFormDTO loginDTO){
        return Result.success(userService.login(loginDTO));
    }

    @Operation(summary = "商家密码登录", description = "手机号+密码；账号须已设置过密码，未设密码的提示改用验证码登录")
    @PostMapping("login-password")
    @RequireIdentity(AccessKind.ANY)   //登录前接口，此时还没有任何身份
    public Result<String> loginPassword(@RequestBody LoginFormDTO loginDTO){
        return Result.success(userService.loginByPassword(loginDTO));
    }

    /**
     * 获取用户信息
     * @param request
     * @return
     */
    @GetMapping("me")
    public Result<UserDTO> me(HttpServletRequest request){
        String token = request.getHeader("authorization");
        return Result.success(userService.getUserByToken(token));
    }

    @Operation(summary = "更新密码")
    @PutMapping("change")
    public Result<Void> change(@RequestBody @Validated UpdatePasswordDto dto,HttpServletRequest request){
        // 取出当前请求携带的token
        String token = request.getHeader("authorization");
        userService.changePassword(dto,token);
        return Result.success();
    }

    @Operation(summary = "登出")
    @PostMapping("logout")
    @RequireIdentity(AccessKind.ANY)   //只按 token 删会话，不读身份；顾客也需要能登出
    public Result<Void> logout(HttpServletRequest request){
        // 取出当前请求携带的token
        String token = request.getHeader("authorization");
        if (StrUtil.isNotBlank(token)) {
            userService.logout(token);
        }
        return Result.success();
    }


    @Operation(summary = "更新信息")
    @PutMapping("update")
    public Result update(@RequestBody @Validated UserDTO dto,HttpServletRequest request){
        String token = request.getHeader("authorization");
        userService.updateInfo(dto,token);
        return Result.success();
    }

    @Operation(summary = "上传头像")
    @PostMapping(value = "icon", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<String> uploadImages(@RequestParam("file") MultipartFile file) {
        return Result.success(userService.uploadIcon(file));
    }

    @Operation(summary = "验证原手机号", description = "与当前账号手机号比对，通过后获得换绑资格（5分钟）")
    @PostMapping("verify")
    public Result<Void> verifyPhone(@RequestBody @Validated VerifyPhoneDTO dto, HttpServletRequest request){
        String token = request.getHeader("authorization");
        userService.verifyPhone(dto.getPhone(), token);
        return Result.success();
    }

    @Operation(summary = "更换手机号", description = "验证码发往新号；需先调用 /users/verify")
    @PutMapping("phone")
    public Result<Void> changePhone(@RequestBody @Validated ChangePhoneDTO dto, HttpServletRequest request){
        String token = request.getHeader("authorization");
        userService.changePhone(dto.getPhone(), dto.getCode(), token);
        return Result.success();
    }

}
