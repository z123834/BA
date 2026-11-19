package com.ba.user.service;

import com.ba.user.domain.dto.UpdatePasswordDto;
import com.ba.user.domain.dto.LoginFormDTO;
import com.ba.user.domain.dto.UserDTO;
import com.ba.user.domain.po.User;
import com.baomidou.mybatisplus.extension.service.IService;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface IUserService extends IService<User> {

    String login(LoginFormDTO loginDTO);

    /** 商家密码登录（手机号+密码）；不自动注册，未设过密码的账号拒登 */
    String loginByPassword(LoginFormDTO loginDTO);

    void changePassword(UpdatePasswordDto dto, String token);

    void sendCode(String phone);

    void logout(String token);

    UserDTO getUserByToken(String token);

    void updateInfo(UserDTO dto,String token);

    String uploadIcon(MultipartFile file);

    /**
     * 验证原手机号：与当前登录用户库里的 phone 比对，通过则发放换绑凭证。
     * @param token 当前会话 token，用于取 userId
     */
    void verifyPhone(String phone, String token);

    /**
     * 更换手机号：校验新号收到的验证码 + 换绑凭证，通过后改库并同步缓存。
     */
    void changePhone(String phone, String code, String token);
}
