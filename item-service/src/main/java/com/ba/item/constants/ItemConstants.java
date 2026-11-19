package com.ba.item.constants;

import com.ba.common.utils.ImageSpec;

/**
 * 商品模块常量。
 */
public class ItemConstants {

    /**
     * 商品图片规则：图集最多 5 张（不含主图）、单张 ≤10MB、常见图片格式。
     * 校验实现见 ba-common 的 ImageSpec，各业务只声明自己的规则参数。
     * 存放目录统一在 com.ba.common.constant.OssConstants.ITEM_DIR。
     *
     * ⚠️ 这里的 10MB 必须与 application.yaml 的 spring.servlet.multipart.max-file-size(12MB) 配套：
     * 容器值略大是为了给 multipart 编码开销留余量，并确保超限由本层的友好提示先拦住，
     * 而不是被 Tomcat 提前拒绝。
     */
    public static final ImageSpec IMAGE_SPEC = new ImageSpec(
            5, ImageSpec.megabytes(10), ImageSpec.commonExtensions());
}
