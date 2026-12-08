package com.yourname.donation.shared.exception;

import org.springframework.http.HttpStatus;

/**
 * Mã lỗi nghiệp vụ. Mỗi module thêm mã của mình vào đây khi cần
 * (ví dụ DONATION_AMOUNT_TOO_LOW, EMAIL_ALREADY_EXISTS).
 */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Nội dung yêu cầu không đúng định dạng"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Bạn chưa đăng nhập hoặc phiên đã hết hạn"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy tài nguyên"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Phương thức không được hỗ trợ"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Kiểu nội dung không được hỗ trợ"),
    CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "Dữ liệu vừa được thay đổi bởi một thao tác khác, vui lòng thử lại"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Đã xảy ra lỗi hệ thống, vui lòng thử lại sau"),

    INVALID_FILE(HttpStatus.BAD_REQUEST, "Tệp không hợp lệ: chỉ nhận ảnh JPG/PNG (hoặc PDF với chứng từ) có nội dung đúng định dạng"),
    FILE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "Tệp vượt quá dung lượng tối đa 5MB"),

    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT, "Thao tác không hợp lệ với trạng thái hiện tại"),

    // Organizer
    ORGANIZER_PROFILE_EXISTS(HttpStatus.CONFLICT, "Bạn đã có hồ sơ người tổ chức"),
    ORGANIZER_NOT_APPROVED(HttpStatus.FORBIDDEN, "Bạn cần được duyệt làm người tổ chức trước"),
    EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN, "Bạn cần xác thực email trước khi thực hiện thao tác này"),

    DUPLICATE_RESOURCE(HttpStatus.CONFLICT, "Dữ liệu đã tồn tại"),

    // Campaign
    CAMPAIGN_NOT_EDITABLE(HttpStatus.CONFLICT, "Chiến dịch ở trạng thái hiện tại không cho sửa nội dung này"),
    INVALID_CAMPAIGN_SCHEDULE(HttpStatus.BAD_REQUEST, "Thời gian chiến dịch không hợp lệ"),
    GOAL_TOO_LOW(HttpStatus.BAD_REQUEST, "Mục tiêu gây quỹ tối thiểu là 1.000.000 VND"),
    GOAL_BELOW_RAISED(HttpStatus.BAD_REQUEST, "Không thể giảm mục tiêu xuống thấp hơn số tiền đã quyên góp"),

    // Donation / Payment
    DONATION_AMOUNT_TOO_LOW(HttpStatus.BAD_REQUEST, "Số tiền quyên góp tối thiểu là 10.000 VND"),
    DONATION_AMOUNT_TOO_HIGH(HttpStatus.BAD_REQUEST, "Số tiền quyên góp tối đa là 500.000.000 VND mỗi lần"),
    CAMPAIGN_NOT_ACCEPTING(HttpStatus.CONFLICT, "Chiến dịch hiện không nhận quyên góp"),
    PAYMENT_METHOD_NOT_SUPPORTED(HttpStatus.BAD_REQUEST, "Phương thức thanh toán chưa được hỗ trợ"),
    INVALID_SIGNATURE(HttpStatus.BAD_REQUEST, "Chữ ký giao dịch không hợp lệ"),
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "Số tiền thanh toán không khớp với khoản quyên góp"),
    REFUND_NOT_ALLOWED(HttpStatus.CONFLICT, "Không thể hoàn tiền khoản quyên góp này"),

    // Expense / Ledger
    INSUFFICIENT_BALANCE(HttpStatus.CONFLICT, "Số dư khả dụng của chiến dịch không đủ"),
    EXPENSE_PROOF_REQUIRED(HttpStatus.BAD_REQUEST, "Mỗi khoản chi phải đính kèm từ 1 đến 10 tệp chứng từ"),
    CAMPAIGN_NOT_REPORTABLE(HttpStatus.CONFLICT, "Chiến dịch ở trạng thái hiện tại không ghi nhận thu chi"),

    // Volunteer
    POSITION_FULL(HttpStatus.CONFLICT, "Vị trí tình nguyện đã đủ người"),
    ALREADY_REGISTERED(HttpStatus.CONFLICT, "Bạn đã đăng ký vị trí này"),
    SCHEDULE_CONFLICT(HttpStatus.CONFLICT, "Bạn đã đăng ký hoạt động khác trùng khung giờ"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Bạn thao tác quá nhanh, vui lòng thử lại sau"),

    // Identity
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "Email đã được sử dụng"),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng"),
    ACCOUNT_TEMPORARILY_LOCKED(HttpStatus.LOCKED, "Tài khoản tạm khóa do đăng nhập sai nhiều lần, vui lòng thử lại sau 15 phút"),
    ACCOUNT_DISABLED(HttpStatus.FORBIDDEN, "Tài khoản đã bị khóa, vui lòng liên hệ quản trị viên"),
    INVALID_TOKEN(HttpStatus.BAD_REQUEST, "Liên kết không hợp lệ hoặc đã hết hạn"),
    CURRENT_PASSWORD_INCORRECT(HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không đúng"),
    CANNOT_MODIFY_SELF(HttpStatus.BAD_REQUEST, "Không thể thực hiện thao tác này trên chính tài khoản của bạn"),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn, vui lòng đăng nhập lại");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    ErrorCode(HttpStatus httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
