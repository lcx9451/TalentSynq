package com.zhida.common.api;

import java.util.List;

/**
 * 统一分页响应。
 */
public record PageResult<T>(long total, long pages, long pageNum, long pageSize, List<T> records) {
}
