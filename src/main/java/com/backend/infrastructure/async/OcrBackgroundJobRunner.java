package com.backend.infrastructure.async;

import com.backend.application.adapter.async.BackgroundJobRunner;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

/** Chạy job trên pool {@code ocrTaskExecutor} (2 thread) để không dồn quá nhiều request OCR cùng lúc. */
@Component
public class OcrBackgroundJobRunner implements BackgroundJobRunner {

    private final TaskExecutor ocrTaskExecutor;

    public OcrBackgroundJobRunner(@Qualifier("ocrTaskExecutor") TaskExecutor ocrTaskExecutor) {
        this.ocrTaskExecutor = ocrTaskExecutor;
    }

    @Override
    public void submit(Runnable job) {
        ocrTaskExecutor.execute(job);
    }
}
