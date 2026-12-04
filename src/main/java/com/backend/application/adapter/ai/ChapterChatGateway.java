package com.backend.application.adapter.ai;

import java.util.List;

public interface ChapterChatGateway {

    String answer(Prompt prompt);

    record Turn(String question, String answer) {
    }

    record Prompt(String bookTitle, String chapterTitle, String content, List<Turn> history, String question) {
    }
}
