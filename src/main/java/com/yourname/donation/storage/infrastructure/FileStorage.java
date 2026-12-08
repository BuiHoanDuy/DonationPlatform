package com.yourname.donation.storage.infrastructure;

/** Nơi lưu nội dung tệp (Strategy). Dev: LocalFileStorage; production có thể thay bằng S3/MinIO. */
public interface FileStorage {

    void store(String storagePath, byte[] content);

    byte[] load(String storagePath);

    void delete(String storagePath);
}
