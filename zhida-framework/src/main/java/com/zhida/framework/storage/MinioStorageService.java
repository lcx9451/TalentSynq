package com.zhida.framework.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.InputStream;

/**
 * S3 兼容对象存储（zhida.storage.type=minio 时启用）。
 * 名称沿用 MinIO 客户端：适配任何 S3 兼容服务（SeaweedFS / MinIO / AWS S3），当前指向 SeaweedFS。
 */
@Component
@ConditionalOnProperty(name = "zhida.storage.type", havingValue = "minio")
@Slf4j
public class MinioStorageService implements StorageService {

    private final MinioClient client;
    private final String bucket;

    public MinioStorageService(
            @Value("${zhida.minio.endpoint:http://127.0.0.1:9000}") String endpoint,
            @Value("${zhida.minio.access-key:minioadmin}") String accessKey,
            @Value("${zhida.minio.secret-key:minioadmin}") String secretKey,
            @Value("${zhida.minio.bucket:zhida}") String bucket) {
        this.client = MinioClient.builder().endpoint(endpoint).credentials(accessKey, secretKey).build();
        this.bucket = bucket;
        log.info("MinIO 对象存储已启用: {} / {}", endpoint, bucket);
    }

    @Override
    public String put(String key, InputStream in, long size, String contentType) throws Exception {
        ensureBucket();
        client.putObject(PutObjectArgs.builder()
                .bucket(bucket).object(key)
                .stream(in, size, -1)
                .contentType(contentType)
                .build());
        return key;
    }

    @Override
    public InputStream get(String key) throws Exception {
        return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
    }

    @Override
    public void delete(String key) throws Exception {
        client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
    }

    private void ensureBucket() throws Exception {
        boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
        if (!exists) {
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
    }
}
