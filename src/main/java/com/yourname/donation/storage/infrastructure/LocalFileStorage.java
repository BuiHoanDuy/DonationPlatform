package com.yourname.donation.storage.infrastructure;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

@Component
public class LocalFileStorage implements FileStorage {

    private final Path root;

    public LocalFileStorage(StorageProperties properties) {
        this.root = Path.of(properties.localDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException("Không tạo được thư mục lưu tệp " + root, e);
        }
    }

    @Override
    public void store(String storagePath, byte[] content) {
        try {
            Files.write(resolve(storagePath), content, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException("Không ghi được tệp", e);
        }
    }

    @Override
    public byte[] load(String storagePath) {
        try {
            return Files.readAllBytes(resolve(storagePath));
        } catch (NoSuchFileException e) {
            throw new IllegalStateException("Tệp không còn trên ổ đĩa: " + storagePath, e);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được tệp", e);
        }
    }

    @Override
    public void delete(String storagePath) {
        try {
            Files.deleteIfExists(resolve(storagePath));
        } catch (IOException e) {
            throw new UncheckedIOException("Không xóa được tệp", e);
        }
    }

    /** Luôn kiểm tra đường dẫn nằm trong thư mục gốc (chặn path traversal dù tên đã là UUID). */
    private Path resolve(String storagePath) {
        Path resolved = root.resolve(storagePath).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Đường dẫn tệp không hợp lệ");
        }
        return resolved;
    }
}
