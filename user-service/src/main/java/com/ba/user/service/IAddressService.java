package com.ba.user.service;

import com.ba.user.domain.dto.AddressDTO;
import com.ba.user.domain.po.Address;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 * 收货地址 服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-11
 */
public interface IAddressService extends IService<Address> {

    /** 当前顾客的全部地址；默认地址排在最前 */
    List<Address> listMine();

    /**
     * 新增或修改（dto.id 为空即新增）。
     *
     * 刻意不叫 saveOrUpdate：IService 已有 saveOrUpdate(T)，同名重载会让调用点歧义。
     */
    void saveOrEdit(AddressDTO dto);

    /** 删除；返回是否删掉了行 */
    boolean removeOne(Long id);

    /** 设为默认，其余自动取消 */
    void setDefault(Long id);

    /**
     * 内部接口：按 id 取地址快照，供下单复制收货信息。
     * 返回 Address（本模块 PO）—— user-service 不依赖 ba-api，不能让它的接口签名引用共享 DTO；
     * 调用方按字段名映射即可。返回体带 userId，归属由调用方校验。
     */
    Address snapshotForOrder(Long id);
}
