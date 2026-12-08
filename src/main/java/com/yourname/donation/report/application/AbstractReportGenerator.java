package com.yourname.donation.report.application;

import com.yourname.donation.identity.AuthPrincipal;

import java.util.UUID;

/**
 * Template Method: khung chung của mọi báo cáo xuất file (lấy dữ liệu -> kết xuất), lớp con chỉ cài hai bước đó.
 * Việc kiểm tra quyền xem nằm ở fetch() nên không báo cáo nào bỏ sót được.
 */
public abstract class AbstractReportGenerator<T> {

    public final byte[] generate(UUID campaignPublicId, AuthPrincipal viewer) {
        return render(fetch(campaignPublicId, viewer));
    }

    protected abstract T fetch(UUID campaignPublicId, AuthPrincipal viewer);

    protected abstract byte[] render(T data);

    public abstract String contentType();

    public abstract String fileName();
}
