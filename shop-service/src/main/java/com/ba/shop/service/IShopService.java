package com.ba.shop.service;

import com.ba.api.domain.ShopSnapshotDTO;
import com.ba.common.domain.PageQuery;
import com.ba.common.domain.PageResult;
import com.ba.common.enums.Status;
import com.ba.shop.domain.dto.ShopDTO;
import com.ba.shop.domain.po.Shop;
import com.ba.shop.domain.vo.ShopPublicVO;
import com.ba.shop.domain.vo.ShopVO;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/**
 * <p>
 * 店铺表 服务类
 * </p>
 *
 * @author zjw
 * @since 2026-11-01
 */
public interface IShopService extends IService<Shop> {

    Long getShopId(Long userId);

    ShopVO getShopDetailById(Long userId);

    /**
     * 顾客端店铺公开信息：按 shopId 查，只返回展示字段。
     * 与 getShopDetailById 的区别：那个从登录态取自己的店（商家后台视角），
     * 这个由调用方指定 shopId，因此必须走 ShopPublicVO 收窄字段，不能复用 ShopVO。
     */
    ShopPublicVO getPublicShop(Long shopId);

    /**
     * 顾客端店铺列表：分页返回营业中的店铺公开信息。
     * categoryId 为 null 时不限分类（首页「全部」）。
     */
    PageResult<ShopPublicVO> pagePublicShops(PageQuery query, Long categoryId);

    /**
     * 批量取店铺名称快照，供购物车/订单标注"属于哪家店"。
     * 不按 status 过滤：关店的商品行仍要显示店名，否则用户会以为数据丢了。
     */
    List<ShopSnapshotDTO> listSnapshotsByIds(java.util.Collection<Long> ids);

    /**
     * 顾客搜索：按商品关键词找出拥有该商品的店铺。
     * 结果主体是店铺（不是商品），所以分页语义必须落在"店"上 —— item 侧已用 DISTINCT 保证。
     */
    PageResult<ShopPublicVO> searchShopsByItem(String keyword, PageQuery query);

    ShopVO enter(ShopDTO shopDTO, Long userId);

    /**
     * 修改店铺信息：只更新传入的非 null 字段，null 表示该项不改。
     * 店铺由登录态定位，不接受前端传 shopId。
     */
    ShopVO updateShop(ShopDTO shopDTO, Long userId);

    String uploadLogo(MultipartFile file);

    /**
     * 营业/打烊切换。
     *
     * @param open true=营业，false=打烊。传目标状态而非服务端翻转：幂等，重复提交结果一致。
     * @return 变更后的状态（可能与传入相同，也可能是并发下他人已改好的值）
     */
    Status changeStatus(boolean open);
}
