package com.yourname.donation.identity.application;

/** Thông tin thiết bị gửi request, lưu cùng refresh token để truy vết. */
public record ClientInfo(String userAgent, String ipAddress) {

    public static ClientInfo unknown() {
        return new ClientInfo(null, null);
    }
}
