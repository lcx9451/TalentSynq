package com.zhida.framework.storage;

import java.io.InputStream;

/**
 * 对象存储抽象：local = 本地磁盘（默认），minio = MinIO/Docker。
 * 通过 zhida.storage.type 切换，业务代码无感知。
 */
public interface StorageService {

    /** 保存文件并返回对象 key */
    String put(String key, InputStream in, long size, String contentType) throws Exception;

    /** 读取文件流 */
    InputStream get(String key) throws Exception;

    /** 删除文件 */
    void delete(String key) throws Exception;
}
