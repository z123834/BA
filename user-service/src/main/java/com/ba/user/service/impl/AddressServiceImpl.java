package com.ba.user.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.CustomerContext;
import com.ba.user.domain.dto.AddressDTO;
import com.ba.user.domain.po.Address;
import com.ba.user.mapper.AddressMapper;
import com.ba.user.service.IAddressService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * <p>
 * 收货地址 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-11
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AddressServiceImpl extends ServiceImpl<AddressMapper, Address> implements IAddressService {

    private static final int DEFAULT_YES = 1;
    private static final int DEFAULT_NO = 0;

    /** 单用户地址上限：不设限的话脚本可以无限灌数据，也方便前端做"新增"按钮置灰 */
    private static final long MAX_ADDRESS = 20;

    @Override
    public List<Address> listMine() {
        Long userId = requireCustomerId();
        //默认地址置顶：顾客进结算页期望直接看到常用地址，而不是按创建顺序
        return lambdaQuery()
                .eq(Address::getUserId, userId)
                .orderByDesc(Address::getIsDefault)
                .orderByDesc(Address::getId)
                .list();
    }

    @Transactional
    @Override
    public void saveOrEdit(AddressDTO dto) {
        Long userId = requireCustomerId();

        Address address = BeanUtil.copyProperties(dto, Address.class);
        address.setUserId(userId);

        if (dto.getId() == null) {
            long count = lambdaQuery().eq(Address::getUserId, userId).count();
            if (count >= MAX_ADDRESS) {
                throw new CommonException(ExceptionEnum.TOO_MANY_ADDRESS);
            }
            save(address);
        } else {
            //先校验归属再改：id 是自增的，不校验就能凭猜测修改别人的地址（越权）
            requireOwned(dto.getId(), userId);
            updateById(address);
        }

        //设了默认就要保证全表只有一条 default=1 —— 靠这里统一清理，不能指望前端
        if (Integer.valueOf(DEFAULT_YES).equals(dto.getIsDefault())) {
            clearOtherDefault(userId, address.getId());
        } else if (dto.getId() != null) {
            //把唯一的默认地址改成非默认：留空窗期会让下单找不到默认地址，故自动补位
            promoteFirstAsDefaultIfNeeded(userId);
        }
    }

    @Override
    public boolean removeOne(Long id) {
        Long userId = requireCustomerId();
        requireOwned(id, userId);
        boolean removed = removeById(id);
        if (removed) {
            //删掉的可能是默认地址，同样需要补位
            promoteFirstAsDefaultIfNeeded(userId);
        }
        return removed;
    }

    @Transactional
    @Override
    public void setDefault(Long id) {
        Long userId = requireCustomerId();
        requireOwned(id, userId);

        lambdaUpdate()
                .eq(Address::getId, id)
                .set(Address::getIsDefault, DEFAULT_YES)
                .update();
        clearOtherDefault(userId, id);
    }

    /**
     * 取消该用户除 keepId 之外的默认标记。
     *
     * ⚠️ "有且仅有一个默认"这条不变量必须服务端维护：前端漏传、并发提交、
     * 或手工改库都会出现两条 default=1，届时下单取默认地址会拿到随机一条。
     */
    private void clearOtherDefault(Long userId, Long keepId) {
        lambdaUpdate()
                .eq(Address::getUserId, userId)
                .ne(keepId != null, Address::getId, keepId)
                .eq(Address::getIsDefault, DEFAULT_YES)
                .set(Address::getIsDefault, DEFAULT_NO)
                .update();
    }

    /**
     * 若当前没有任何默认地址，把最新一条设为默认。
     * 首单用户往往只有一条地址，"它就是默认"比"没有默认"更符合预期。
     */
    private void promoteFirstAsDefaultIfNeeded(Long userId) {
        long hasDefault = lambdaQuery()
                .eq(Address::getUserId, userId)
                .eq(Address::getIsDefault, DEFAULT_YES)
                .count();
        if (hasDefault > 0) {
            return;
        }
        Address latest = lambdaQuery()
                .eq(Address::getUserId, userId)
                .orderByDesc(Address::getId)
                .last("LIMIT 1")
                .one();
        if (latest != null) {
            lambdaUpdate()
                    .eq(Address::getId, latest.getId())
                    .set(Address::getIsDefault, DEFAULT_YES)
                    .update();
        }
    }

    /**
     * 下单用快照。查不到返回 null 而不是抛异常 —— 由调用方决定报错文案，
     * 这样"地址不存在"和"地址不属于你"能在 trade 侧统一处理成同一个提示。
     */
    @Override
    public Address snapshotForOrder(Long id) {
        //查不到返回 null 而不是抛异常 —— 由调用方决定报错文案，
        //这样"地址不存在"和"地址不属于你"能在 trade 侧统一成同一个提示
        return id == null ? null : getById(id);
    }

    /** 校验地址属于当前顾客；查不到即不存在或属于他人，一律按不存在处理（不泄露"存在但不属于你"） */
    private void requireOwned(Long id, Long userId) {
        Address exist = getById(id);
        if (exist == null || !userId.equals(exist.getUserId())) {
            throw new CommonException(ExceptionEnum.ADDRESS_NOT_FOUND);
        }
    }

    private Long requireCustomerId() {
        Long id = CustomerContext.getCustomerId();
        if (id == null) {
            throw new CommonException(ExceptionEnum.USER_NOT_LOGIN);
        }
        return id;
    }
}
