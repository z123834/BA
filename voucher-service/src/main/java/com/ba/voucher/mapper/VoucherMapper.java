package com.ba.voucher.mapper;

import com.ba.voucher.domain.po.Voucher;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * <p>
 *  Mapper 接口
 * </p>
 *
 * @author zjw
 * @since 2026-11-15
 */
public interface VoucherMapper extends BaseMapper<Voucher> {

    @Update("UPDATE voucher SET stock = stock - 1 WHERE id = #{id} AND stock > 0")
    int deductStock(@Param("id") Long id);
}
