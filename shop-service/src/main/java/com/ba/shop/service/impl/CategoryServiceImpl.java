package com.ba.shop.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.json.JSONUtil;
import com.ba.shop.domain.po.Category;
import com.ba.shop.domain.vo.CategoryVO;
import com.ba.shop.mapper.CategoryMapper;
import com.ba.shop.service.ICategoryService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.ba.common.constant.RedisConstants.CACHE_SHOPTYPE_KEY;
import static com.ba.common.constant.RedisConstants.CACHE_SHOPTYPE_TTL;

/**
 * <p>
 * 商品分类表 服务实现类
 * </p>
 *
 * @author zjw
 * @since 2026-11-08
 */
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl extends ServiceImpl<CategoryMapper, Category> implements ICategoryService {

    private final StringRedisTemplate redisTemplate;

    /** 顾客端可见分类的缓存值：整个列表一份，key 不带参数（前端不传筛选条件） */
    private static final Integer STATUS_ENABLED = 1;

    @Override
    public List<CategoryVO> listByShop() {
        //后台管理视角：需要看到禁用项，所以不过滤 status
        List<Category> categories = lambdaQuery().list();
        return BeanUtil.copyToList(categories, CategoryVO.class);
    }

    /**
     * 顾客端分类字典。
     * 缓存整个列表而不是逐条：数据量小、几乎不变、首页高频访问，整块缓存最划算。
     */
    @Override
    public List<CategoryVO> listPublic() {
        String json = redisTemplate.opsForValue().get(CACHE_SHOPTYPE_KEY);
        if (json != null) {
            return JSONUtil.toList(json, CategoryVO.class);
        }

        List<CategoryVO> list = BeanUtil.copyToList(
                lambdaQuery().eq(Category::getStatus, STATUS_ENABLED).list(),
                CategoryVO.class);

        //空结果也缓存：否则每次穿透查库（这里存 "[]" 而不是跳过，语义更一致）
        redisTemplate.opsForValue().set(CACHE_SHOPTYPE_KEY, JSONUtil.toJsonStr(list),
                CACHE_SHOPTYPE_TTL, TimeUnit.MINUTES);
        return list;
    }

    /**
     * 分类增删改后调用。目前本模块还没有写接口，先留出来 ——
     * 将来加后台维护分类时若漏掉这一步，顾客看到的分类会有最长 60 分钟延迟。
     */
    public void clearPublicCache() {
        redisTemplate.delete(CACHE_SHOPTYPE_KEY);
    }
}
