package com.ba.user.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.ImageSpec;
import com.ba.common.utils.OssTool;
import com.ba.common.utils.UserContext;
import com.ba.common.constant.OssConstants;
import com.ba.user.domain.dto.UpdatePasswordDto;
import com.ba.user.domain.dto.LoginFormDTO;
import com.ba.user.domain.dto.UserDTO;
import com.ba.user.domain.po.User;
import com.ba.user.enums.UserStatus;
import com.ba.user.mapper.UserMapper;
import com.ba.user.service.IUserService;
import com.ba.user.utils.JwtUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.ba.common.constant.RedisConstants.*;
import static com.ba.common.constant.SystemConstants.USER_NICK_NAME_PREFIX;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    private final PasswordEncoder passwordEncoder;

    private final JwtUtil jwtUtil;

    private final StringRedisTemplate stringRedisTemplate;

    private final OssTool ossTool;

    /**
     * 头像规则：仅 1 张、≤10MB、常见图片格式（与 application.yaml 的 max-file-size 配套）。
     * public 供 WxUserServiceImpl 复用 —— 商家与顾客的头像必须是同一套规格，
     * 各自声明一份就会出现"同一张图一边能传一边不能传"。
     */
    public static final ImageSpec ICON_SPEC = new ImageSpec(
            1, ImageSpec.megabytes(10), ImageSpec.commonExtensions());

    /**
     * 发送验证码
     * @param phone
     */
    @Override
    public void sendCode(String phone) {
        //1.校验手机号
        // 非空校验
        if (phone == null || phone.trim().isEmpty()) {
            throw new CommonException(ExceptionEnum.PHONE_NULL);
        }
        String regex = "^1[3-9]\\d{9}$";
        if(!phone.matches(regex)){
            //2.不符合，返回错误信息
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        //3.符合，生成验证码
        String code = RandomUtil.randomNumbers(6);
        //4.保存验证码到redis
        stringRedisTemplate.opsForValue().set(LOGIN_CODE_KEY + phone, code,LOGIN_CODE_TTL, TimeUnit.MINUTES);
        //5.发送验证码
        log.debug("发送短信验证码成功，验证码:{}",code);
    }

    /**
     * 电话号码登录
     * @param loginDTO
     * @return
     */
    @Override
    public String login(LoginFormDTO loginDTO) {
        //校验手机号
        // 非空校验
        String phone = loginDTO.getPhone();
        if (phone == null || phone.trim().isEmpty()) {
            throw new CommonException(ExceptionEnum.PHONE_NULL);
        }
        String regex = "^1[3-9]\\d{9}$";
        if(!phone.matches(regex)){
            //2.不符合，返回错误信息
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
        //从Redis获取并校验验证码
        String cacheCode =  stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY + phone);
        String code = loginDTO.getCode();
        if(cacheCode == null  || !cacheCode.equals(code)){
            //不一致，报错
            throw new CommonException(ExceptionEnum.CODE_ERROR);
        }

        // 2.根据用户名或手机号查询
        User user = lambdaQuery().eq(User::getPhone, phone).one();

        if(user == null){
            //注册用户
            user = createUserWithPhone(phone);
        }

        if(user.getStatus() == UserStatus.FROZEN){
            throw new CommonException(ExceptionEnum.ACCOUNT_LOCKED);
        }

        //生成token
        String token = jwtUtil.createToken(user.getId());

        //将user对象转为hash
        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        //库里 icon 存的是 objectName，缓存给前端用必须是完整 URL，
        //否则 /users/me 返回 avatar/xxx.jpg 无法渲染（与 updateInfo 写缓存时的处理保持一致）
        userDTO.setIcon(ossTool.urlOf(user.getIcon()));
        Map<String,Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) ->
                                fieldValue == null ? null : fieldValue.toString()));
        //存储
        stringRedisTemplate.opsForHash().putAll(LOGIN_USER_KEY + token, userMap);
        //设置token有效期
        stringRedisTemplate.expire(LOGIN_USER_KEY + token, LOGIN_USER_TTL, TimeUnit.MINUTES);

        return token;
    }

    /**
     * 把用户快照写入会话缓存，供 /users/me 读取。
     * icon 存的是 objectName，出口拼 URL —— 与 updateInfo/getUserByToken 的约定一致。
     */
    private void cacheUserSession(String token, User user) {
        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        userDTO.setIcon(ossTool.urlOf(user.getIcon()));
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) ->
                                fieldValue == null ? null : fieldValue.toString()));
        stringRedisTemplate.opsForHash().putAll(LOGIN_USER_KEY + token, userMap);
        stringRedisTemplate.expire(LOGIN_USER_KEY + token, LOGIN_USER_TTL, TimeUnit.MINUTES);
    }

    private User createUserWithPhone(String phone) {
        User user = new User();
        user.setPhone(phone);
        user.setUsername(USER_NICK_NAME_PREFIX + RandomUtil.randomString(10));
        user.setStatus(UserStatus.NORMAL);
        save(user);
        return user;
    }

    /**
     * 商家密码登录（复用原注释掉的实现并完善，账号标识由 username 改为手机号）。要点：
     *   1) 必须补会话缓存 —— 只发 token 不写 Redis 的话，网关 AuthGlobalFilter 查
     *      login:token:{token} 判有效，缺这条所有后续请求都 401；
     *   2) password 为 NULL 的账号明确拒登提示"请使用验证码登录"，
     *      不能拿 null 去 matches —— BCrypt 对 null hash 抛异常，表现成"系统繁忙"；
     *   3) 按 phone 查用 .one()：phone 列有唯一约束（换绑流程靠 exists 校验维持），
     *      不会像 username 那样出现同名脏数据把查询打挂；
     *   4) 不自动注册 —— 凭空注册等于开放注册口，密码账号必须先存在。
     */
    @Override
    public String loginByPassword(LoginFormDTO loginDTO) {
        String phone = loginDTO.getPhone();
        String password = loginDTO.getPassword();
        if (cn.hutool.core.util.StrUtil.hasBlank(phone, password)) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }

        User user = lambdaQuery().eq(User::getPhone, phone).one();
        if (user == null) {
            throw new CommonException(ExceptionEnum.ACCOUNT_NOT_FOUND);
        }
        if (user.getStatus() == UserStatus.FROZEN) {
            throw new CommonException(ExceptionEnum.ACCOUNT_LOCKED);
        }
        if (cn.hutool.core.util.StrUtil.isBlank(user.getPassword())) {
            //该账号从未设置过密码，只能走验证码登录
            throw new CommonException(ExceptionEnum.PASSWORD_ERROR, "该账号未设置密码，请使用验证码登录");
        }
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new CommonException(ExceptionEnum.PASSWORD_ERROR);
        }

        String token = jwtUtil.createToken(user.getId());

        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        userDTO.setIcon(ossTool.urlOf(user.getIcon()));
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) ->
                                fieldValue == null ? null : fieldValue.toString()));
        stringRedisTemplate.opsForHash().putAll(LOGIN_USER_KEY + token, userMap);
        stringRedisTemplate.expire(LOGIN_USER_KEY + token, LOGIN_USER_TTL, TimeUnit.MINUTES);
        return token;
    }

    @Override
    public void changePassword(UpdatePasswordDto dto, String token) {
        Long userId = UserContext.getUserId();
        //1.获取密码
        String originalPassword = dto.getPasswordOriginal();
        String updatePassword = dto.getPassword();
        String passwordConfirm = dto.getPasswordConfirm();
        
        //2.获取原密码
        User user = lambdaQuery().eq(User::getId, userId).select(User::getPassword).one();
        if(user == null){
            throw new CommonException(ExceptionEnum.ACCOUNT_NOT_FOUND);
        }
        //3.判断原密码是否一致
        if(!passwordEncoder.matches(originalPassword, user.getPassword())){
            throw new CommonException(ExceptionEnum.PASSWORD_ERROR);
        }

        //4.新密码是否一致
        if (!updatePassword.equals(passwordConfirm)) {
            throw new CommonException(ExceptionEnum.PASSWORD_NOT_MATCH);
        }

        //5.加密新密码
        String newPassword = passwordEncoder.encode(updatePassword);

        //6.更新密码
        boolean update = lambdaUpdate().eq(User::getId, userId).set(User::getPassword, newPassword).update();

        if(!update){
            throw new CommonException(ExceptionEnum.PASSWORD_EDIT_FAILED);
        }
        //7.删除token
        logout(token);
    }

    @Override
    public UserDTO getUserByToken(String token) {
        Map<Object, Object> map = stringRedisTemplate.opsForHash()
                .entries(LOGIN_USER_KEY + token);   // 读回登录时存的 hash
        if (map.isEmpty()) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        UserDTO dto = new UserDTO();
        dto.setPhone((String) map.get("phone"));
        dto.setUsername((String) map.get("username"));
        Object icon = map.get("icon");
        if (icon != null) dto.setIcon(icon.toString());
        return dto;
    }

    @Override
    public void updateInfo(UserDTO dto,String token) {
        //1.获取信息
        Long userId = UserContext.getUserId();
        String icon = ossTool.toObjectName(dto.getIcon());
        String nick = dto.getUsername();
        //获取初始图片地址
        User user = lambdaQuery().eq(User::getId, userId).one();
        if(user == null){
            throw new CommonException(ExceptionEnum.ACCOUNT_NOT_FOUND);
        }
        String userIcon = user.getIcon();

        //2.判断输入值不能为空
        if(StrUtil.isBlank(icon)){
            throw new CommonException(ExceptionEnum.ICON_INVALID);
        }
        if(StrUtil.isBlank(nick)){
            throw new CommonException(ExceptionEnum.NICK_EMPTY);
        }

        //3.更新
        User update = new User();
        update.setId(userId);
        update.setIcon(icon);
        update.setUsername(nick);

        boolean ok = updateById(update);
        if (!ok) {
            throw new CommonException(ExceptionEnum.ACCOUNT_NOT_FOUND); // 用户不存在/更新失败
        }

        //4.如果图片地址一样不删除
        if(!icon.equals(userIcon)){
            ossTool.delete(userIcon);
        }
        //5.更新缓存
        String cacheKey = LOGIN_USER_KEY + token;
        boolean exists = Boolean.TRUE.equals(stringRedisTemplate.hasKey(cacheKey));
        if (exists) {
            Map<Object, Object> patch = new HashMap<>();
            patch.put("username", nick);
            patch.put("icon", ossTool.urlOf(icon));  //拼接url
            stringRedisTemplate.opsForHash().putAll(cacheKey, patch);
        }
    }

    /**
     * 上传头像：走 ba-common 的单图上传，只校验大小与后缀白名单。
     * 返回完整 URL 供前端直接预览；落库前由 updateInfo 转回 objectName。
     */
    @Override
    public String uploadIcon(MultipartFile file) {
        return ossTool.uploadImage(file, OssConstants.ICON_DIR, ICON_SPEC);
    }

    /**
     * 验证原手机号。通过则发放换绑凭证（5 分钟），供 changePhone 校验。
     * phone 从数据库取——JWT 里只有 userId，Redis hash 里的 phone 也可能滞后。
     */
    @Override
    public void verifyPhone(String phone, String token) {
        //1.参数校验
        checkPhoneFormat(phone);

        //2.取当前用户的原手机号
        Long userId = requireUserId();
        User user = lambdaQuery().eq(User::getId, userId).one();
        if (user == null) {
            throw new CommonException(ExceptionEnum.ACCOUNT_NOT_FOUND);
        }

        //3.比对原号；不匹配直接拒绝，且不做任何写操作
        if (!phone.equals(user.getPhone())) {
            throw new CommonException(ExceptionEnum.PHONE_NOT_MATCH);
        }

        //4.发放换绑凭证。值存原手机号，changePhone 时再次确认身份未变
        stringRedisTemplate.opsForValue().set(
                PHONE_VERIFY_KEY + userId, user.getPhone(), PHONE_VERIFY_TTL, TimeUnit.MINUTES);
    }

    /**
     * 更换手机号：验证码发往新号（证明申请人拥有新号），换绑凭证证明已通过原号验证。
     */
    @Override
    public void changePhone(String phone, String code, String token) {
        //1.参数校验
        checkPhoneFormat(phone);
        if (StrUtil.isBlank(code)) {
            throw new CommonException(ExceptionEnum.CODE_ERROR);
        }

        Long userId = requireUserId();

        //2.必须先通过原手机号验证，防止只拿到新号验证码就改绑
        String verified = stringRedisTemplate.opsForValue().get(PHONE_VERIFY_KEY + userId);
        if (StrUtil.isBlank(verified)) {
            throw new CommonException(ExceptionEnum.VERIFY_REQUIRED);
        }

        //3.新号不能与自己的旧号相同，也不能已被别的账号占用
        if (phone.equals(verified)) {
            throw new CommonException(ExceptionEnum.ALREADY_EXISTS);
        }
        if (lambdaQuery().eq(User::getPhone, phone).exists()) {
            throw new CommonException(ExceptionEnum.PHONE_ALREADY_USED);
        }

        //4.校验新号收到的验证码
        String cacheCode = stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY + phone);
        if (cacheCode == null || !cacheCode.equals(code)) {
            throw new CommonException(ExceptionEnum.CODE_ERROR);
        }

        //5.改库
        boolean ok = lambdaUpdate().eq(User::getId, userId)
                .set(User::getPhone, phone).update();
        if (!ok) {
            throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
        }

        //6.回查确认落库：update() 返回 true 只代表有行受影响，不代表值写对了
        //  （并发下可能被别的请求改写，或触发器/字段长度导致静默截断）
        User saved = lambdaQuery().eq(User::getId, userId).select(User::getPhone).one();
        if (saved == null || !phone.equals(saved.getPhone())) {
            log.error("手机号更新后回查不一致, userId={}, expect={}, actual={}",
                    userId, phone, saved == null ? null : saved.getPhone());
            throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
        }

        //7.一次性凭证用完即销毁：验证码 + 换绑标记
        stringRedisTemplate.delete(LOGIN_CODE_KEY + phone);
        stringRedisTemplate.delete(PHONE_VERIFY_KEY + userId);

        //8.吊销当前会话：手机号是登录凭证，换绑后旧 token 不应继续可用
        //  与 changePassword 的处理保持一致；前端收到成功响应后自行跳转登录页。
        //  注意：系统未维护 userId→tokens 索引，其他设备的会话无法一并吊销。
        stringRedisTemplate.delete(LOGIN_USER_KEY + token);
    }

    private void checkPhoneFormat(String phone) {
        if (StrUtil.isBlank(phone)) {
            throw new CommonException(ExceptionEnum.PHONE_NULL);
        }
        if (!phone.matches("^1[3-9]\\d{9}$")) {
            throw new CommonException(ExceptionEnum.FORMAT_ERROR);
        }
    }

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        return userId;
    }

    /**
     * 登出时删除token
     * @param token
     */
    @Override
    public void logout(String token) {
        stringRedisTemplate.delete(LOGIN_USER_KEY + token);
    }


}
