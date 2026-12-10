package com.backend.application.adapter.messaging;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenerateAudioRequest {
    private Long chapterId;
    /** Mã của lần tạo audio này; worker trả lại trong kết quả và dùng để nhận lệnh hủy. */
    private String jobId;
    /** Giọng mẫu; worker để thư viện omnivoice tự nhận dạng lời thoại của nó. */
    private String exampleVoiceUrl;
    private String text;
    private Double speed;
}
