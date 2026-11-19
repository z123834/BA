package com.ba.common.handler;

import com.ba.common.enums.ExceptionEnum;
import com.ba.common.exception.CommonException;
import com.ba.common.utils.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // 捕获自定义的业务异常
    @ExceptionHandler(CommonException.class)
    public Result<?> handleCommonException(CommonException e) {
        return Result.error(e.getCode(), e.getMessage());
    }

    /**
     * 上传超限。必须在 Exception 兜底之前单独处理：
     * 这个异常由 DispatcherServlet 在解析 multipart 阶段抛出，进不到 controller，
     * 落到下面的兜底分支只会返回"系统繁忙"，用户和前端都不知道是文件太大。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<?> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        log.warn("上传大小超限: {}", e.getMessage());
        return Result.error(ExceptionEnum.FILE_TOO_LARGE.getCode(),
                ExceptionEnum.FILE_TOO_LARGE.getMessage());
    }

    /**
     * 参数校验失败。必须在 Exception 兜底之前单独处理：
     * 请求体校验抛的 MethodArgumentNotValidException 是 BindException 的子类，
     * 一旦落到兜底分支就只剩"系统繁忙"，@NotNull 等字段级提示全部丢失。
     * 这里取第一条提示原样返回，前端可直接展示（与 Result 契约一致，code=400）。
     */
    @ExceptionHandler(BindException.class)
    public Result<?> handleBindException(BindException e) {
        BindingResult result = e.getBindingResult();
        String msg = result.getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElseGet(() -> result.getGlobalErrors().stream()
                        .findFirst()
                        .map(ObjectError::getDefaultMessage)
                        .orElse("参数校验失败"));
        log.warn("参数校验失败: {}", msg);
        return Result.error(400, msg);
    }

    // 捕获其他未知异常（兜底）
    @ExceptionHandler(Exception.class)
    public Result<?> handleException(Exception e) {
        //用日志框架代替 printStackTrace：走 logback 才能带上时间/级别并输出到日志文件
        log.error("未捕获异常", e);
        return Result.error("系统繁忙，请稍后再试");
    }

    // 专门拦截静态资源找不到的异常
    @ExceptionHandler(NoResourceFoundException.class)
    public Result<?> handleNoResourceFoundException(NoResourceFoundException e) {
        // 不用 printStackTrace 打印红色报错，直接返回一个 404 的状态码即可
        return Result.error(404, "请求的静态资源不存在");
    }
}
