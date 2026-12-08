package com.yourname.donation.support;

import java.util.Arrays;

/** Nội dung file mẫu có chữ ký (magic bytes) đúng chuẩn, dùng cho test upload. */
public final class TestFiles {

    private TestFiles() {
    }

    public static byte[] png() {
        return withHeader(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}, 64);
    }

    public static byte[] jpeg() {
        return withHeader(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}, 64);
    }

    public static byte[] pdf() {
        return withHeader("%PDF-1.7\n".getBytes(), 64);
    }

    /** File thực thi Windows (MZ) — thường bị đổi đuôi thành .png/.jpg để qua mặt kiểm tra theo đuôi file. */
    public static byte[] exe() {
        return withHeader(new byte[]{'M', 'Z', (byte) 0x90, 0x00}, 64);
    }

    public static byte[] html() {
        return "<html><script>alert(1)</script></html>".getBytes();
    }

    public static byte[] withHeader(byte[] header, int totalSize) {
        byte[] data = Arrays.copyOf(header, Math.max(totalSize, header.length));
        return data;
    }
}
