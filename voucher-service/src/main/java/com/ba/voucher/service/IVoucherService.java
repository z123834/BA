package com.ba.voucher.service;

import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.voucher.domain.dto.VoucherDTO;
import com.ba.voucher.domain.po.Voucher;
import com.ba.voucher.domain.vo.VoucherVO;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-15
 */
public interface IVoucherService extends IService<Voucher> {

    void insert(VoucherDTO dto);

    PageResult<VoucherVO> list(PageQuery query);

    Void changeStatusById(Long id);

    List<VoucherVO> getVoucherListByShopId(Long shopId);

}
