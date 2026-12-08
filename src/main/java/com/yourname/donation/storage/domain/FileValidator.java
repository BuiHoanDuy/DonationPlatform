package com.yourname.donation.storage.domain;

import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;

import java.util.Arrays;

/** Kiểm tra tệp tải lên (FS-02, BR-EX-3): kích thước ≤ 5MB, không rỗng, nội dung đúng JPG/PNG/PDF. */
public final class FileValidator {

    public static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_NAME_LENGTH = 255;

    private FileValidator() {
    }

    public static FileSignature validate(byte[] content, boolean allowPdf) {
        if (content == null || content.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_FILE, "Tệp rỗng");
        }
        if (content.length > MAX_BYTES) {
            throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
        }
        FileSignature signature = Arrays.stream(FileSignature.values())
                .filter(candidate -> candidate.matches(content))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_FILE));
        if (signature == FileSignature.PDF && !allowPdf) {
            throw new BusinessException(ErrorCode.INVALID_FILE, "Loại tệp này chỉ nhận ảnh JPG/PNG");
        }
        return signature;
    }

    /** Bỏ phần thư mục (../, C:\...), ký tự điều khiển; chỉ dùng để hiển thị, không dùng làm tên lưu. */
    public static String sanitizeFileName(String originalName) {
        if (originalName == null) {
            return "file";
        }
        String name = originalName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        StringBuilder cleaned = new StringBuilder();
        name.codePoints().filter(cp -> !Character.isISOControl(cp)).forEach(cleaned::appendCodePoint);
        String result = cleaned.toString().trim();
        if (result.isEmpty()) {
            return "file";
        }
        return result.length() > MAX_NAME_LENGTH ? result.substring(0, MAX_NAME_LENGTH) : result;
    }
}
