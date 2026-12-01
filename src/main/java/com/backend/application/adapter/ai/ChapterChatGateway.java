package com.backend.application.adapter.ai;

import java.util.List;

public interface ChapterChatGateway {

    Completion answer(Prompt prompt);

    record Turn(String question, String answer) {
    }

    record Prompt(String bookTitle, String chapterTitle, String content, List<Turn> history, String question) {
    }

    record Completion(String answer, Integer inputTokens, Integer outputTokens) {
    }
}
