package com.yourname.donation.storage;

/** Mục đích của tệp; quyết định ai xem được, có cho PDF không và người dùng thường có được tải lên không. */
public enum FileRefType {

    AVATAR(FileVisibility.PUBLIC, false, true),
    CAMPAIGN_COVER(FileVisibility.PUBLIC, false, true),
    CAMPAIGN_IMAGE(FileVisibility.PUBLIC, false, true),
    CAMPAIGN_UPDATE(FileVisibility.PUBLIC, false, true),
    /** Chứng từ chi công khai để minh bạch (Organizer nên che thông tin cá nhân trên chứng từ). */
    EXPENSE_PROOF(FileVisibility.PUBLIC, true, true),
    ORGANIZER_DOC(FileVisibility.PRIVATE, true, true),
    TRANSFER_PROOF(FileVisibility.PRIVATE, true, false),
    CERTIFICATE(FileVisibility.PRIVATE, true, false);

    private final FileVisibility visibility;
    private final boolean allowsPdf;
    private final boolean userUploadable;

    FileRefType(FileVisibility visibility, boolean allowsPdf, boolean userUploadable) {
        this.visibility = visibility;
        this.allowsPdf = allowsPdf;
        this.userUploadable = userUploadable;
    }

    public FileVisibility visibility() {
        return visibility;
    }

    public boolean allowsPdf() {
        return allowsPdf;
    }

    /** false: chỉ Admin/hệ thống được tải lên (chứng nhận, bằng chứng chuyển khoản). */
    public boolean userUploadable() {
        return userUploadable;
    }
}
