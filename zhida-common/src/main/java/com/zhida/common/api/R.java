package com.zhida.common.api;

/**
 * 统一响应体：code = 0 表示成功，非 0 表示业务失败。
 */
public record R<T>(int code, String message, T data) {

    public static <T> R<T> ok(T data) {
        return new R<>(0, "success", data);
    }

    public static R<Void> ok() {
        return new R<>(0, "success", null);
    }

    public static <T> R<T> fail(String message) {
        return new R<>(1, message, null);
    }

    public static <T> R<T> fail(int code, String message) {
        return new R<>(code, message, null);
    }
}
