package com.backend.domain.valueobject;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum BusinessError {
    // System errors
    ERROR_NOT_DEFINE(5000, "Hệ thống đang gặp sự cố, vui lòng thử lại sau",
        HttpStatus.INTERNAL_SERVER_ERROR),
    NOT_FOUND(4040, "Không tìm thấy tài nguyên", HttpStatus.NOT_FOUND),
    CHAT_UNAVAILABLE(5031, "Trợ lý AI đang tạm thời không khả dụng, vui lòng thử lại sau",
        HttpStatus.SERVICE_UNAVAILABLE),
    CHAT_EMPTY_RESPONSE(5021, "Trợ lý AI chưa tạo được câu trả lời, vui lòng thử câu hỏi khác",
        HttpStatus.BAD_GATEWAY),
    CHAT_CONVERSATION_NOT_FOUND(4400, "Không tìm thấy cuộc trò chuyện", HttpStatus.NOT_FOUND),
    CHAT_CONTEXT_TOO_LONG(4402, "Nội dung chương vượt giới hạn hỏi đáp hiện tại", HttpStatus.PAYLOAD_TOO_LARGE),
    CHAT_CONTENT_EMPTY(4403, "Chương chưa có văn bản để hỏi đáp", HttpStatus.UNPROCESSABLE_ENTITY),

    // HTTP / Routing errors
    ENDPOINT_NOT_FOUND(4041, "Endpoint không tồn tại", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(4050, "Phương thức HTTP không được hỗ trợ",
        HttpStatus.METHOD_NOT_ALLOWED),
    UNSUPPORTED_MEDIA_TYPE(4150, "Định dạng dữ liệu gửi lên không được hỗ trợ",
        HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    MALFORMED_JSON(4009, "Dữ liệu JSON không đúng định dạng", HttpStatus.BAD_REQUEST),
    VALIDATION_FAILED(4099, "Dữ liệu không hợp lệ", HttpStatus.BAD_REQUEST),

    // Authentication / Authorization errors
    UNAUTHORIZED(4010, "Bạn chưa đăng nhập hoặc phiên đã hết hạn",
        HttpStatus.UNAUTHORIZED),
    FORBIDDEN(4030, "Bạn không có quyền truy cập tài nguyên này",
        HttpStatus.FORBIDDEN),

    // Authentication errors
    USER_NOT_FOUND(4001, "Email không tồn tại trong hệ thống", HttpStatus.NOT_FOUND),
    INVALID_CREDENTIALS(4002, "Email hoặc mật khẩu không đúng", HttpStatus.UNAUTHORIZED),
    LOGIN_FAIL(4003, "Email hoặc mật khẩu không đúng", HttpStatus.BAD_REQUEST),
    USER_EXISTED(4004, "Email đã tồn tại", HttpStatus.BAD_REQUEST),
    PASSWORD_WRONG(4005, "Mật khẩu không đúng", HttpStatus.BAD_REQUEST),
    BOOK_NOT_FOUND(4006, "Không tìm thấy sách", HttpStatus.BAD_REQUEST),
    BOOK_ALREADY_FAVORITED(4007, "Sách đã có trong danh sách yêu thích", HttpStatus.BAD_REQUEST),
    BOOK_FAVORITE_NOT_FOUND(4008, "Sách không có trong danh sách yêu thích", HttpStatus.BAD_REQUEST),
    BOOK_ALREADY_OWNED(4011, "Bạn đã sở hữu cuốn sách này rồi", HttpStatus.BAD_REQUEST),
    PAYMENT_NOT_FOUND(4012, "Không tìm thấy thông tin thanh toán", HttpStatus.NOT_FOUND),

//    File không đúng định dạng
    FILE_FORMAT_INCORRECT(4100, "File tải lên không đúng định dạng", HttpStatus.BAD_REQUEST),
    UPLOAD_NOT_FOUND(4103, "File tải lên không hợp lệ hoặc đã hết hạn, vui lòng tải lại", HttpStatus.BAD_REQUEST),

    // Upload errors, one format/size pair per UploadType
    AUDIO_TOO_LARGE(4101, "File audio không được lớn hơn 100MB", HttpStatus.BAD_REQUEST),
    AUDIO_FORMAT_INCORRECT(4102, "Hệ thống chỉ hỗ trợ định dạng mp3 và wav", HttpStatus.BAD_REQUEST),
    VOICE_SAMPLE_TOO_LARGE(4104, "File giọng mẫu không được lớn hơn 5MB", HttpStatus.BAD_REQUEST),
    PDF_FORMAT_INCORRECT(4306, "File tải lên phải là định dạng PDF", HttpStatus.BAD_REQUEST),
    IMAGE_FORMAT_INCORRECT(4312, "Ảnh phải là định dạng JPG, PNG hoặc WebP", HttpStatus.BAD_REQUEST),
    IMAGE_TOO_LARGE(4313, "Ảnh không được lớn hơn 2MB", HttpStatus.BAD_REQUEST),
    PDF_TOO_LARGE(4314, "File PDF không được lớn hơn 100MB", HttpStatus.BAD_REQUEST),

//  Book error
    BOOK_ERROR_PUBLISH(4020, "Sách vẫn còn chương thiếu audio nên không thể đăng bán", HttpStatus.BAD_REQUEST),
    BOOK_CONTENT_PROCESSING(4019, "Sách đang được xử lý nội dung, vui lòng đợi xong rồi mới đổi file PDF", HttpStatus.CONFLICT),
    BOOK_HAS_TRANSACTIONS(4028, "Sách đã có khách hàng mua hoặc đang thanh toán, chỉ có thể ẩn sách thay vì xóa", HttpStatus.CONFLICT),
    BOOK_PROCESSING_CANNOT_DELETE(4029, "Sách đang được xử lý nội dung, vui lòng đợi xong rồi mới xóa", HttpStatus.CONFLICT),

    REVIEW_ALREADY_EXISTS(4021, "Bạn đã đánh giá cuốn sách này rồi", HttpStatus.CONFLICT),
    REVIEW_PURCHASE_REQUIRED(4022, "Bạn cần mua sách trước khi gửi đánh giá", HttpStatus.FORBIDDEN),

//  Chapter error
    CHAPTER_NOT_FOUND(4013, "Không tìm thấy chương", HttpStatus.BAD_REQUEST),
    CHAPTER_AUDIO_PROCESSING(4014, "Chương đang được tạo audio, vui lòng đợi", HttpStatus.CONFLICT),
    CHAPTER_TEXT_EMPTY(4015, "Chương chưa có nội dung để tạo audio", HttpStatus.BAD_REQUEST),
    CHAPTER_CONTENT_INVALID(4016, "Nội dung chương không hợp lệ", HttpStatus.BAD_REQUEST),
    CHAPTER_MERGE_NOT_CONSECUTIVE(4017, "Chỉ gộp được các chương liền nhau", HttpStatus.BAD_REQUEST),
    CHAPTER_ATTACHMENT_NOT_FOUND(4018, "Chương không có tệp đính kèm", HttpStatus.NOT_FOUND),

//  Author / category error
    AUTHOR_NOT_FOUND(4021, "Không tìm thấy tác giả", HttpStatus.NOT_FOUND),
    AUTHOR_IN_USE(4022, "Tác giả đang được gán cho sách, hãy gỡ khỏi sách trước khi xóa", HttpStatus.CONFLICT),
    CATEGORY_NOT_FOUND(4023, "Không tìm thấy thể loại", HttpStatus.NOT_FOUND),
    CATEGORY_IN_USE(4024, "Thể loại đang được gán cho sách, hãy gỡ khỏi sách trước khi xóa", HttpStatus.CONFLICT),
    CATEGORY_EXISTED(4025, "Tên thể loại đã tồn tại", HttpStatus.CONFLICT),

//  Voice error
    VOICE_IN_USE(4027, "Giọng đọc đang được gán cho sách, hãy đổi giọng đọc của sách trước khi xóa", HttpStatus.CONFLICT),

//  Admin account error
    PASSWORD_UNCHANGED(4026, "Mật khẩu mới phải khác mật khẩu hiện tại", HttpStatus.BAD_REQUEST),
    ;
    private final Integer code;
    private final String message;
    private final HttpStatus httpStatus;

    BusinessError(Integer code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
