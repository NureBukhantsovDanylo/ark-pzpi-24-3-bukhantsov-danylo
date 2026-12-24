package com.nure.rehabequipment.maintenance.service;

import com.nure.rehabequipment.shared.ApiException;
import com.nure.rehabequipment.access.service.Secrets;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.util.*;

@Component
@Slf4j
public class LocalPhotos {
    private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private static final byte[] JPEG = {(byte) 255, (byte) 216, (byte) 255};

    public record Upload(byte[] bytes, String contentType, String digest) {}

    private final Path root;

    public LocalPhotos(@Value("${rehab.media.root}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public static List<Upload> read(List<MultipartFile> parts) {
        if (parts.size() > 5) throw ApiException.bad("Supply at most five photos.");
        return parts.stream().map(LocalPhotos::read).toList();
    }

    private static Upload read(MultipartFile part) {
        try {
            byte[] bytes = part.getBytes();
            if (bytes.length == 0 || bytes.length > 5 * 1024 * 1024)
                throw ApiException.bad("Each photo must be between 1 byte and 5 MB.");
            String type;
            if (startsWith(bytes, PNG)) type = "image/png";
            else if (startsWith(bytes, JPEG)) type = "image/jpeg";
            else throw ApiException.bad("Photos must be JPEG or PNG images.");
            return new Upload(bytes, type, HexFormat.of().formatHex(Secrets.digest(bytes)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        return data.length > prefix.length && Arrays.equals(data, 0, prefix.length, prefix, 0, prefix.length);
    }

    public String store(Upload upload) {
        String key = UUID.randomUUID().toString();
        Path file = root.resolve(key);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        Files.deleteIfExists(file);
                    } catch (IOException e) {
                        log.warn("Could not remove a rolled-back photo {}", key, e);
                    }
                }
            }
        });
        try {
            Files.createDirectories(root);
            Files.write(file, upload.bytes(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE,
                    StandardOpenOption.SYNC);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return key;
    }

    public Resource open(String key) {
        if (!key.matches("[0-9a-f-]{36}")) throw ApiException.missing();
        var resource = new FileSystemResource(root.resolve(key));
        if (!resource.isReadable()) throw ApiException.missing();
        return resource;
    }
}
