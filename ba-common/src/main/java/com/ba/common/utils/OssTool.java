package com.ba.common.utils;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.aliyun.oss.OSS;
import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.properties.OssProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * OSS 工具：业务层只与 objectName（key）打交道，URL 由 urlOf 按需拼。
 * 由 OssConfig 以 @Bean 方式条件化创建（ba-common 不在各服务扫描路径内，不能用 @Component）。
 */
@RequiredArgsConstructor
public class OssTool {

    private final OSS ossClient;
    private final OssProperties ossProperties;

    /**
     * 上传到配置里的默认目录（oss.dir），返回 objectName。
     */
    public String upload(InputStream is, String suffix) {
        return upload(is, suffix, null);
    }

    /**
     * 上传文件。
     * @param is     文件输入流（如 MultipartFile.getInputStream()）
     * @param suffix 文件后缀，含点号，如 ".jpg"
     * @param dir    存放目录，如 "item"；为空则回落到 oss.dir
     * @return objectName（形如 item/uuid.jpg），不是 URL
     */
    public String upload(InputStream is, String suffix, String dir) {
        String objectName = dirPrefix(dir) + IdUtil.fastSimpleUUID() + suffix;
        ossClient.putObject(ossProperties.getBucketName(), objectName, is);
        return objectName;
    }

    /**
     * 上传单张图片，返回公网 URL。适用于头像、店铺 logo 这类一图一用场景。
     *
     * 不复用 uploadImages(...).get(0)：调用方拿到 List 再取下标既啰嗦又危险——
     * 若某处把 spec 的 maxCount 调到 2，get(0) 会静默丢弃其余图片。
     * 这里从签名上保证一进一出。
     *
     * @param file 待上传文件
     * @param dir  OSS 目录，如 "avatar"、"logo"
     * @param spec 校验规则；其 maxCount 对本方法无意义（固定一张），大小与后缀白名单照常生效
     */
    public String uploadImage(MultipartFile file, String dir, ImageSpec spec) {
        if (file == null || file.isEmpty()) {
            throw new CommonException(ExceptionEnum.FILE_EMPTY);
        }
        String ext = spec.validate(file);
        try (InputStream is = file.getInputStream()) {
            return urlOf(upload(is, "." + ext, dir));
        } catch (IOException e) {
            throw new CommonException(ExceptionEnum.UPLOAD_FAILED);
        }
    }

    /**
     * 批量上传图片：数量校验 → 逐张校验并收集扩展名 → 全部通过后才开始传 → 返回 URL 列表。
     *
     * 先全量校验再上传的原因：第 3 张不合法时前两张还没发出，不会留下无法追溯的孤立文件。
     * 扩展名由 validate 返回（而非事后再解析一次），保证"能拿到扩展名"等价于"已通过白名单"。
     *
     * 返回完整 URL（不是 objectName）：调用方通常要直接给 <image src> 预览；
     * 落库前请用 toObjectName 转回 key，库里存 key 更短且换桶不影响数据。
     *
     * @param files 待上传文件
     * @param dir   OSS 目录，如 "item"、"avatar"
     * @param spec  该场景的校验规则（数量上限必须显式给出）
     */
    public List<String> uploadImages(List<MultipartFile> files, String dir, ImageSpec spec) {
        if (CollUtil.isEmpty(files)) {
            throw new CommonException(ExceptionEnum.FILE_EMPTY);
        }
        if (files.size() > spec.getMaxCount()) {
            throw new CommonException(ExceptionEnum.FILE_COUNT_EXCEEDED);
        }

        //校验与取扩展名合并为一趟：下标一一对应，无需再解析第二次
        List<String> extensions = new ArrayList<>(files.size());
        for (MultipartFile file : files) {
            extensions.add(spec.validate(file));
        }

        List<String> urls = new ArrayList<>(files.size());
        for (int i = 0; i < files.size(); i++) {
            MultipartFile file = files.get(i);
            try (InputStream is = file.getInputStream()) {
                urls.add(urlOf(upload(is, "." + extensions.get(i), dir)));
            } catch (IOException e) {
                throw new CommonException(ExceptionEnum.UPLOAD_FAILED);
            }
        }
        return urls;
    }

    /**
     * objectName → 公网访问 URL。出口处调用（组装 VO 时），不要落库。
     */
    public String urlOf(String objectName) {
        if (StrUtil.isBlank(objectName)) {
            return null;
        }
        return "https://" + ossProperties.getBucketName() + "."
                + ossProperties.getEndpoint() + "/" + objectName;
    }

    /**
     * 公网访问 URL → objectName，与 urlOf 互逆；不是本桶地址则返回 null。
     * 用于接收前端回传的 URL（详情接口给出去的就是 URL，表单提交会原样带回来）。
     */
    public String toObjectName(String url) {
        if (StrUtil.isBlank(url)) {
            return null;
        }
        String prefix = "https://" + ossProperties.getBucketName() + "."
                + ossProperties.getEndpoint() + "/";
        if (!url.startsWith(prefix)) {
            return null;
        }
        String key = url.substring(prefix.length());
        int query = key.indexOf('?');
        if (query >= 0) {
            key = key.substring(0, query);
        }
        return StrUtil.isBlank(key) ? null : key;
    }

    /**
     * 目录前缀：为空则回落到 oss.dir，统一补一个尾部 /。
     * dir 全部来自代码常量或 Nacos 配置（不接受外部输入），所以只需处理尾斜杠与空值，
     * 不必再做去首斜杠、去 .. 之类的清洗。
     */
    private String dirPrefix(String dir) {
        String d = StrUtil.isBlank(dir) ? ossProperties.getDir() : dir;
        return StrUtil.isBlank(d) ? "" : StrUtil.removeSuffix(d.trim(), "/") + "/";
    }

    /**
     * 按 objectName 删除文件。异常原样抛出，由调用方决定是否忽略。
     */
    public void delete(String objectName) {
        if (StrUtil.isBlank(objectName)) {
            return;
        }
        ossClient.deleteObject(ossProperties.getBucketName(), objectName);
    }
}
