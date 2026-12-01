package com.backend.application.service.impl;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Component
@Validated
@ConfigurationProperties(prefix = "app.chapter-chat")
public class ChapterChatProperties {

    @Min(1)
    @Max(1000000)
    private int maxChapterCharacters = 40000;

    @Min(0)
    @Max(100000)
    private int maxHistoryCharacters = 12000;

    @Min(1)
    @Max(20)
    private int historyTurns = 6;

    @Min(1)
    @Max(8192)
    private int maxOutputTokens = 1024;
}
