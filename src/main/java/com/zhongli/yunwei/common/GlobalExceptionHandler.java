package com.zhongli.yunwei.common;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.format.DateTimeParseException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(DuplicateKeyException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<?> handleDuplicateKey(DuplicateKeyException e) {
        String msg = e.getMessage();
        if (msg != null) {
            if (msg.contains("device.mn") || msg.contains("mn")) {
                return Result.error("MN编号已存在");
            }
            if (msg.contains("factor.code") || msg.contains("code")) {
                return Result.error("因子编码已存在");
            }
            if (msg.contains("sys_user.username") || msg.contains("username")) {
                return Result.error("用户名已存在");
            }
        }
        return Result.error("数据重复，请检查后重试");
    }

    @ExceptionHandler(DateTimeParseException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<?> handleDateTimeParse(DateTimeParseException e) {
        return Result.error("日期格式错误，请使用 ISO 格式 (yyyy-MM-dd 或 yyyy-MM-ddTHH:mm:ss)");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<?> handleIllegalArgument(IllegalArgumentException e) {
        return Result.error(e.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Result<?> handleForbidden(ForbiddenException e) {
        return Result.error(403, e.getMessage());
    }

    @ExceptionHandler(RuntimeException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Result<?> handleRuntime(RuntimeException e) {
        return Result.error(e.getMessage() != null ? e.getMessage() : "服务器内部错误");
    }
}
