package com.zhida.framework.storage;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/** 本地磁盘存储（默认，无需 Docker）。 */
@Component
@ConditionalOnProperty(name = "zhida.storage.type", havingValue = "local", matchIfMissing = true)
@Slf4j
public class LocalStorageService implements StorageService {

    private final Path baseDir;

    public LocalStorageService(
            @Value("${zhida.storage.local-base-dir:./data/storage}") String baseDir) throws IOException {
        this.baseDir = Paths.get(baseDir).toAbsolutePath().normalize();
        Files.createDirectories(this.baseDir);
        log.info("本地对象存储已启用: {}", this.baseDir);
    }

    private Path resolve(String key) throws IOException {
        Path path = baseDir.resolve(key).normalize();
        if (!path.startsWith(baseDir)) {
            throw new IOException("非法对象key: " + key);
        }
        Files.createDirectories(path.getParent());
        return path;
    }

    @Override
    public String put(String key, InputStream in, long size, String contentType) throws Exception {
        try (in) {
            Files.copy(in, resolve(key), StandardCopyOption.REPLACE_EXISTING);
        }
        return key;
    }

    @Override
    public InputStream get(String key) throws Exception {
        return Files.newInputStream(resolve(key));
    }

    @Override
    public void delete(String key) throws Exception {
        Files.deleteIfExists(resolve(key));
    }
}
