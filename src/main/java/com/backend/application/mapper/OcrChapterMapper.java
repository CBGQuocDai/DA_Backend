package com.backend.application.mapper;

import com.backend.application.adapter.content.ChapterContentBuilder;
import com.backend.application.adapter.content.ChapterContentService;
import com.backend.application.adapter.ocr.OcrBlock;
import com.backend.domain.model.Chapter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Chuyển các block OCR của một cuốn sách thành chương. Trang mở đầu bằng heading là trang tiêu đề của
 * chương mới; các heading đứng trước mọi đoạn văn trên trang đó ghép thành tiêu đề chương.
 */
@Component
@RequiredArgsConstructor
public class OcrChapterMapper {

    /** Tiêu đề của phần nội dung đứng trước heading đầu tiên. */
    public static final String DEFAULT_TITLE = "Mở đầu";
    private static final int MAX_TITLE_LENGTH = 255;

    private final ChapterContentService chapterContentService;

    /**
     * @param imagePaths đường dẫn trên storage của các ảnh đã lưu; ảnh không có trong map bị bỏ qua
     * @return các chương chưa gắn bookId, đánh thứ tự từ 0
     */
    public List<Chapter> toChapters(List<OcrBlock> blocks, Map<OcrBlock.Image, String> imagePaths) {
        Conversion conversion = new Conversion(chapterContentService.newBuilder(), imagePaths);
        blocks.forEach(conversion::accept);
        return conversion.finish();
    }

    /** Trạng thái của một lần chuyển: chương đang dựng và vị trí trong trang hiện tại. */
    private static final class Conversion {

        /** Nội dung của chương đang dựng; được xóa sau mỗi lần chốt chương. */
        private final ChapterContentBuilder body;
        private final Map<OcrBlock.Image, String> imagePaths;
        private final List<Chapter> chapters = new ArrayList<>();
        /** Các heading liên tiếp ở đầu trang, sẽ ghép thành tiêu đề của chương kế tiếp. */
        private final List<String> titleParts = new ArrayList<>();
        /** Trang đang xử lý (tính từ 1); 0 khi chưa nhận block nào. */
        private int currentPage;
        /** Trang hiện tại đã có đoạn văn thân bài: heading xuất hiện sau đó chỉ là tiêu đề mục, không mở chương mới. */
        private boolean pageHasBody;
        /** Trang hiện tại đã mở chương mới (gặp heading đầu trang). */
        private boolean pageHasHeading;
        /** Đã chèn ngắt trang cho trang hiện tại (gặp footer), tránh chèn hai lần. */
        private boolean pageBroken;

        private Conversion(ChapterContentBuilder body, Map<OcrBlock.Image, String> imagePaths) {
            this.body = body;
            this.imagePaths = imagePaths;
        }

        /** Xử lý một block theo thứ tự đọc; sang trang mới thì chốt trang cũ và đặt lại trạng thái trang. */
        private void accept(OcrBlock block) {
            if (block.page() > currentPage) {
                closePage();
                currentPage = block.page();
                pageBroken = false;
                pageHasBody = false;
                pageHasHeading = false;
            }
            switch (block) {
                // Tệp đính kèm nằm giữa các heading của trang tiêu đề không kết thúc tiêu đề
                case OcrBlock.Image image -> {
                    // Chỉ chèn ảnh đã upload thành công (ảnh định dạng không hỗ trợ không có trong map)
                    String path = imagePaths.get(image);
                    if (path != null) {
                        body.image(path, image.description());
                    }
                }
                case OcrBlock.Table table -> body.table(table.rows(), table.headerRows(), table.description());
                case OcrBlock.Text text -> acceptText(text);
            }
        }

        /**
         * Heading đứng trước mọi đoạn văn của trang: heading đầu tiên chốt chương trước và mở chương mới,
         * các heading tiếp theo ghép vào tiêu đề. Heading nằm sau đoạn văn được coi như đoạn văn thường.
         */
        private void acceptText(OcrBlock.Text text) {
            switch (text.kind()) {
                // Đầu trang lặp lại ở mọi trang, không phải nội dung
                case HEADER -> {
                }
                // Chân trang: không lấy nội dung, chỉ dùng làm dấu hiệu kết thúc trang để chèn ngắt trang
                case FOOTER -> {
                    if (!pageBroken) {
                        breakPage();
                        pageBroken = true;
                    }
                }
                case HEADING, BODY -> {
                    if (text.text().isEmpty()) {
                        return;
                    }
                    if (text.kind() == OcrBlock.TextKind.HEADING && !pageHasBody) {
                        if (!pageHasHeading) {
                            addChapter(false);
                            pageHasHeading = true;
                        }
                        titleParts.add(text.text());
                    } else {
                        pageHasBody = true;
                        body.paragraph(text.text());
                    }
                }
            }
        }

        /** Chốt trang cuối và chương cuối cùng (kể cả khi chương đó không có tiêu đề). */
        private List<Chapter> finish() {
            closePage();
            addChapter(true);
            return chapters;
        }

        /** Trang không có chân trang vẫn được ngắt khi sang trang mới. */
        private void closePage() {
            if (currentPage > 0 && !pageBroken && body.hasText()) {
                breakPage();
            }
        }

        /** Dòng trống rồi dấu ngắt trang, để editor và PDF giữ đúng ranh giới trang của sách gốc. */
        private void breakPage() {
            body.paragraph("");
            body.pageBreak();
        }

        /**
         * Chốt nội dung đang dựng thành một chương với tiêu đề từ {@link #titleParts}.
         *
         * @param last true khi chốt chương cuối lúc kết thúc sách; false khi chốt vì gặp heading mở chương mới
         */
        private void addChapter(boolean last) {
            if (!body.hasText() && !last) {
                // Tệp đính kèm không có văn bản đi cùng (hoa văn ở trang tiêu đề) được đưa sang đầu chương kế tiếp
                if (!body.hasAttachment()) {
                    body.clear();
                }
                return;
            }
            boolean isEmpty = !body.hasText() && !body.hasAttachment();
            // Cuối sách không còn gì để chốt
            if (isEmpty && titleParts.isEmpty()) {
                body.clear();
                return;
            }

            // Nhiều heading của trang tiêu đề (vd. "Chương 1", "Khởi đầu") nối bằng " - ", cắt theo độ dài cột DB
            String title = titleParts.isEmpty() ? DEFAULT_TITLE : String.join(" - ", titleParts);
            if (title.length() > MAX_TITLE_LENGTH) {
                title = title.substring(0, MAX_TITLE_LENGTH);
            }
            if (isEmpty) {
                // Chương chỉ có tiêu đề vẫn cần nội dung để tạo audio
                body.paragraph(title);
            }
            // Chương mới mặc định tốc độ đọc 1x, thứ tự nối tiếp; bookId do bên gọi gắn
            chapters.add(Chapter.builder()
                    .title(title)
                    .readingSpeed(1D)
                    .chapterOrder(chapters.size())
                    .content(body.build())
                    .build());

            titleParts.clear();
            body.clear();
        }
    }
}
