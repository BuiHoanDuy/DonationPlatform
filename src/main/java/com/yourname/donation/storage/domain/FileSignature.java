package com.yourname.donation.storage.domain;

/** Chữ ký (magic bytes) của các định dạng được phép. Nhận dạng theo nội dung, không theo đuôi file. */
public enum FileSignature {

    PNG("image/png", ".png", new int[]{0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}),
    JPEG("image/jpeg", ".jpg", new int[]{0xFF, 0xD8, 0xFF}),
    PDF("application/pdf", ".pdf", new int[]{'%', 'P', 'D', 'F', '-'});

    private final String contentType;
    private final String extension;
    private final int[] magic;

    FileSignature(String contentType, String extension, int[] magic) {
        this.contentType = contentType;
        this.extension = extension;
        this.magic = magic;
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extension;
    }

    public boolean matches(byte[] content) {
        if (content.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if ((content[i] & 0xFF) != magic[i]) {
                return false;
            }
        }
        return true;
    }
}
