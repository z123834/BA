package com.ba.user.service.impl;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.ba.common.constant.OssConstants;
import com.ba.common.constant.RedisConstants;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.enums.IdentityKind;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CustomerContext;
import com.ba.common.utils.OssTool;
import com.ba.user.domain.dto.WxUserUpdateDTO;
import com.ba.user.domain.po.WxUser;
import com.ba.user.mapper.WxUserMapper;
import com.ba.user.service.IWxUserService;
import com.ba.user.utils.JwtUtil;
import com.ba.user.utils.WxAuthClient;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.ba.common.constant.RedisConstants.LOGIN_USER_KEY;
import static com.ba.common.constant.RedisConstants.LOGIN_USER_TTL;

@Slf4j
@Service
@RequiredArgsConstructor
public class WxUserServiceImpl extends ServiceImpl<WxUserMapper, WxUser> implements IWxUserService {

    private final WxAuthClient wxAuthClient;

    private final JwtUtil jwtUtil;

    private final StringRedisTemplate stringRedisTemplate;

    private final OssTool ossTool;

    /** 昵称前缀：微信未授权用户信息时给个可识别的默认名 */
    private static final String NICK_PREFIX = "wx_";

    @Override
    public String login(String code) {
        WxAuthClient.WxSession session = wxAuthClient.code2Session(code);
        WxUser user = findOrCreate(session.openid(), session.unionid());

        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new CommonException(ExceptionEnum.ACCOUNT_LOCKED);
        }

        //会话 key 与商家共用 LOGIN_USER_KEY：JWT 本身全局唯一，不会串号；
        //身份区分靠 token 里的 idKind claim，不靠 key 前缀。
        String token = jwtUtil.createToken(user.getId(), IdentityKind.CUSTOMER);
        cacheSession(token, user);
        return token;
    }

    /**
     * 当前顾客资料。
     *
     * ⚠️ 库里 icon 存的是 objectName，出口必须拼成完整 URL —— 直接返回 PO 会让前端
     * 拿到 avatar/xxx.jpg 这种相对路径，<image src> 渲染不出来（本次反馈的问题）。
     */
    @Override
    public WxUser current() {
        Long id = CustomerContext.getCustomerId();
        if (id == null) {
            return null;
        }
        WxUser user = getById(id);
        if (user != null) {
            user.setIcon(ossTool.urlOf(user.getIcon()));
        }
        return user;
    }

    /**
     * 改资料：只覆盖传了的字段。
     *
     * ⚠️ 三个易错点，都是之前踩过的：
     * 1) icon 入站要 toObjectName 归一化 —— 前端回传的是上传接口给的完整 URL，
     *    直接存会让 urlOf 二次拼接出坏地址；
     * 2) 空串不等于 null：昵称被抹成 "" 只能靠再次编辑恢复，故显式拒绝；
     * 3) 换图才删旧文件，且放在 DB 更新成功之后 —— 否则图没了数据没改。
     */
    @Override
    public void updateInfo(WxUserUpdateDTO dto, String token) {
        Long id = requireCustomerId();

        boolean changeNick = StrUtil.isNotBlank(dto.getNickname());
        boolean changeIcon = StrUtil.isNotBlank(dto.getIcon());
        if (!changeNick && !changeIcon) {
            //空串也走这里：明确报错比静默无操作更容易暴露前端的传参问题
            throw new CommonException(StrUtil.isBlank(dto.getNickname()) && dto.getNickname() != null
                    ? ExceptionEnum.NICK_EMPTY : ExceptionEnum.ICON_INVALID);
        }

        WxUser user = getById(id);
        if (user == null) {
            throw new CommonException(ExceptionEnum.ACCOUNT_NOT_FOUND);
        }
        String oldIcon = user.getIcon();

        WxUser update = new WxUser();
        update.setId(id);
        String newIcon = null;
        if (changeNick) {
            update.setNickname(dto.getNickname().trim());
        }
        if (changeIcon) {
            newIcon = ossTool.toObjectName(dto.getIcon());
            update.setIcon(newIcon);
        }
        updateById(update);

        //4.换了头像才删旧文件
        if (newIcon != null && !newIcon.equals(oldIcon)) {
            try {
                ossTool.delete(oldIcon);
            } catch (Exception e) {
                //删除失败只记日志：DB 已提交，孤立文件可用生命周期规则回收
                log.error("删除旧头像失败, objectName={}", oldIcon, e);
            }
        }

        //5.同步会话缓存：不同步的话 /wx/me 会读到改前的昵称和头像（这个坑在商家侧出现过）
        patchSessionCache(token, changeNick ? update.getNickname() : null,
                changeIcon ? newIcon : null);
    }

    /** 上传顾客头像：与商家共用规格与目录，避免两套校验规则漂移 */
    @Override
    public String uploadIcon(MultipartFile file) {
        return ossTool.uploadImage(file, OssConstants.ICON_DIR, UserServiceImpl.ICON_SPEC);
    }

    private Long requireCustomerId() {
        Long id = CustomerContext.getCustomerId();
        if (id == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        return id;
    }

    /**
     * 局部补丁写回会话 hash。
     * icon 存的是 objectName，缓存里要给 URL —— 与 cacheSession/login 的口径保持一致。
     */
    private void patchSessionCache(String token, String nickname, String iconObjectName) {
        if (StrUtil.isBlank(token)) {
            return;
        }
        String key = LOGIN_USER_KEY + token;
        if (!Boolean.TRUE.equals(stringRedisTemplate.hasKey(key))) {
            return;   //会话已过期/登出，不必重建
        }
        Map<Object, Object> patch = new HashMap<>(2);
        if (nickname != null) {
            patch.put("nickname", nickname);
        }
        if (iconObjectName != null) {
            patch.put("icon", ossTool.urlOf(iconObjectName));
        }
        if (!patch.isEmpty()) {
            stringRedisTemplate.opsForHash().putAll(key, patch);
        }
    }

    /**
     * openid → 顾客，没有就建。
     *
     * ⚠️ 并发首登（连点两次、微信重试）会让两个线程同时判定"不存在"并同时插入。
     * 兜底是 wx_user 的 uk_openid 唯一索引：后到的那个捕获冲突后重查，拿到先建成的记录 ——
     * 幂等，且不会把 DuplicateKeyException 抛给用户变成"系统繁忙"。
     */
    private WxUser findOrCreate(String openid, String unionid) {
        WxUser exist = selectByOpenid(openid);
        if (exist != null) {
            return exist;
        }
        try {
            return create(openid, unionid);
        } catch (DuplicateKeyException e) {
            log.info("openid 已被并发创建, 重新查询");
            WxUser again = selectByOpenid(openid);
            if (again == null) {
                throw new CommonException(ExceptionEnum.UNKNOWN_ERROR);
            }
            return again;
        }
    }

    private WxUser selectByOpenid(String openid) {
        return getOne(Wrappers.<WxUser>lambdaQuery()
                .eq(WxUser::getOpenid, openid)
                .last("LIMIT 1"));
    }

    private WxUser create(String openid, String unionid) {
        WxUser user = new WxUser();
        user.setOpenid(openid);
        user.setUnionid(StrUtil.isBlank(unionid) ? null : unionid);
        user.setNickname(NICK_PREFIX + RandomUtil.randomString(8));
        user.setStatus(1);
        user.setBalance(BigDecimal.valueOf(0));
        save(user);
        return user;
    }

    @Override
    public boolean deductBalance(Long customerId, BigDecimal amount) {
        if (customerId == null || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        //金额一律走 {0} 占位（实测 toPlainString 虽恒为纯数字，但不依赖这个性质更安全）
        return baseMapper.update(null, Wrappers.<WxUser>lambdaUpdate()
                .eq(WxUser::getId, customerId)
                .apply("COALESCE(balance, 0) >= {0}", amount)
                .setSql("balance = COALESCE(balance, 0) - {0}", amount)) > 0;
    }

    @Override
    public boolean refundBalance(Long customerId, BigDecimal amount) {
        if (customerId == null || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        return baseMapper.update(null, Wrappers.<WxUser>lambdaUpdate()
                .eq(WxUser::getId, customerId)
                .setSql("balance = COALESCE(balance, 0) + {0}", amount)) > 0;
    }

    @Override
    public Boolean addBalance(Long customerId, BigDecimal amount) {
        if(customerId == null){
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        if(amount.compareTo(BigDecimal.ZERO) < 0){
            throw new CommonException(ExceptionEnum.AMOUNT_IS_NEGATIVE);
        }
        int rows = baseMapper.update(null, Wrappers.<WxUser>lambdaUpdate()
                .eq(WxUser::getId, customerId)
                .setSql("balance = COALESCE(balance, 0) + {0}", amount));


        if (rows == 0) {
            throw new CommonException(ExceptionEnum.ACCOUNT_NOT_FOUND);
        }
        return true;
    }


    private void cacheSession(String token, WxUser user) {
        Map<String, Object> map = new HashMap<>(4);
        map.put("nickname", user.getNickname());
        map.put("icon", ossTool.urlOf(user.getIcon()));
        map.values().removeIf(java.util.Objects::isNull);
        if (!map.isEmpty()) {
            stringRedisTemplate.opsForHash().putAll(LOGIN_USER_KEY + token, map);
        }
        stringRedisTemplate.expire(LOGIN_USER_KEY + token, LOGIN_USER_TTL, TimeUnit.MINUTES);
    }
}
