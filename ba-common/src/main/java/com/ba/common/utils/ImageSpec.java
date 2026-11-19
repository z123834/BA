package com.ba.common.utils;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashSet;
import java.util.Set;

/**
 * 图片上传校验规则。各业务场景自行组装，工具方法只按规则执行。
 *
 * 之所以不做全局默认值：商品图集允许 5 张、头像只允许 1 张，
 * 隐式默认会让调用方忘记传数量上限，反而更难排查。
 */
public class ImageSpec {

    private final int maxCount;
    private final long maxSize;
    private final Set<String> allowExt;

    /**
     * @param maxCount 单次最多张数（必填，无默认）
     * @param maxSize  单张最大字节数
     * @param allowExt 允许的后缀；大小写与首尾空白会被归一化，带点号（如 ".jpg"）的写法直接拒绝，
     *                 否则白名单里存 ".jpg"、比对时算 "jpg"，会静默地永远匹配不上
     */
    public ImageSpec(int maxCount, long maxSize, Set<String> allowExt) {
        if (maxCount < 1) {
            throw new IllegalArgumentException("ImageSpec.maxCount 必须 >= 1");
        }
        if (maxSize <= 0) {
            throw new IllegalArgumentException("ImageSpec.maxSize 必须 > 0");
        }
        if (allowExt == null || allowExt.isEmpty()) {
            throw new IllegalArgumentException("ImageSpec.allowExt 不能为空");
        }
        this.maxCount = maxCount;
        this.maxSize = maxSize;
        Set<String> normalized = new HashSet<>(allowExt.size());
        for (String ext : allowExt) {
            String e = normalize(ext);
            if (e.isEmpty() || e.startsWith(".") || e.contains("/")) {
                throw new IllegalArgumentException(
                        "ImageSpec.allowExt 只接受不含点号的后缀（如 \"jpg\"），实际为: [" + ext + "]");
            }
            normalized.add(e);
        }
        this.allowExt = Set.copyOf(normalized);
    }

    /** 常用图片后缀集合，多数场景可直接复用 */
    public static Set<String> commonExtensions() {
        return Set.of("jpg", "jpeg", "png", "webp", "gif");
    }

    /** 兆转字节 */
    public static long megabytes(long mb) {
        return mb * 1024 * 1024;
    }

    public int getMaxCount() {
        return maxCount;
    }

    public long getMaxSize() {
        return maxSize;
    }

    /**
     * 校验单个文件并返回其扩展名（小写、不含点），不合法抛 CommonException。
     *
     * 返回扩展名而不是 void：校验与取扩展名必须同源。若拆成 validate() + extensionOf() 两个方法，
     * 二者对同一输入可能给出相反结论（空扩展名一边拒绝、一边兜底默认值放行），
     * 且"必须先 validate 再取扩展名"只是隐式契约。合并后调用方拿到的扩展名必然已通过白名单。
     */
    public String validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CommonException(ExceptionEnum.FILE_EMPTY);
        }
        if (file.getSize() > maxSize) {
            throw new CommonException(ExceptionEnum.FILE_TOO_LARGE);
        }
        String ext = normalize(FileUtil.extName(file.getOriginalFilename()));
        //无扩展名同样快速失败：不给默认值，否则任意文件都能伪装成图片落进桶里
        if (ext.isEmpty() || !allowExt.contains(ext)) {
            throw new CommonException(ExceptionEnum.FILE_TYPE_NOT_ALLOWED);
        }
        return ext;
    }

    /** 统一成小写、去点、去空白；同时用于白名单初始化和运行时比对 */
    private static String normalize(String ext) {
        return StrUtil.isBlank(ext) ? "" : ext.trim().toLowerCase();
    }
}
