package com.backend.infrastructure.content;

import com.backend.application.adapter.content.ChapterAttachment;
import com.backend.application.adapter.content.ChapterContentBuilder;
import com.backend.application.adapter.content.ChapterContentService;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.Chapter;
import com.backend.domain.valueobject.BusinessError;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;

@Component
public class JacksonChapterContentService implements ChapterContentService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Ngưỡng tách mềm đoạn OCR thuần text khi nhiều đoạn bị gom vào cùng một trang. */
    private static final int MAX_READING_PARAGRAPH_CHARS = 450;
    private static final int TARGET_READING_PARAGRAPH_CHARS = 320;
    private static final int MIN_READING_TAIL_CHARS = 120;
    private static final Set<String> NON_SPLITTING_ABBRS = Set.of(
            "tp", "ts", "gs", "pgs", "ths", "mr", "mrs", "ms", "dr", "st", "bs", "ks", "vs");

    @Override
    public ChapterContentBuilder newBuilder() {
        return new ChapterDocument();
    }

    @Override
    public String sanitize(String content) {
        if (StringUtils.isBlank(content)) {
            return null;
        }
        for (JsonNode block : readBlocks(content)) {
            if (ChapterDocument.lineOf(block) == null) {
                throw new BusinessException(BusinessError.CHAPTER_CONTENT_INVALID);
            }
            // Đường dẫn được ký URL khi đọc chương nên phải nằm trong thư mục ảnh
            if ("image".equals(typeOf(block)) && !isImagePath(block.path("attrs").path("path").asString(""))) {
                throw new BusinessException(BusinessError.CHAPTER_CONTENT_INVALID);
            }
        }
        return withImageUrls(content, path -> null);
    }

    @Override
    public String text(String content) {
        if (StringUtils.isBlank(content)) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        for (JsonNode block : readBlocks(content)) {
            if ("pageBreak".equals(typeOf(block))) {
                continue;
            }
            String line = ChapterDocument.lineOf(block);
            if (line == null) {
                throw new BusinessException(BusinessError.CHAPTER_CONTENT_INVALID);
            }
            lines.add(line);
        }
        return String.join("\n", lines);
    }

    @Override
    public String withImageUrls(String content, UnaryOperator<String> urlOfPath) {
        if (StringUtils.isBlank(content)) {
            return content;
        }
        JsonNode doc = readDoc(content);
        boolean changed = false;
        for (JsonNode block : doc.path("content")) {
            if ("image".equals(typeOf(block)) && block.path("attrs") instanceof ObjectNode attrs) {
                String url = urlOfPath.apply(attrs.path("path").asString(""));
                if (url == null) {
                    changed |= attrs.remove("src") != null;
                } else {
                    attrs.put("src", url);
                    changed = true;
                }
            }
        }
        return changed ? JSON.writeValueAsString(doc) : content;
    }

    @Override
    public String forReading(String content, UnaryOperator<String> urlOfPath) {
        if (StringUtils.isBlank(content)) {
            return "";
        }
        List<ObjectNode> normalized = normalizeForReading(readBlocks(content), urlOfPath);
        ObjectNode doc = JSON.createObjectNode().put("type", "doc");
        ArrayNode blocks = doc.putArray("content");
        normalized.forEach(block -> appendReadingBlock(blocks, block));
        return JSON.writeValueAsString(doc);
    }

    /** Bỏ dấu ngắt trang, nối câu bị cắt giữa hai trang và làm sạch dữ liệu của ảnh/bảng. */
    private static List<ObjectNode> normalizeForReading(JsonNode rawBlocks, UnaryOperator<String> urlOfPath) {
        List<ObjectNode> cleaned = new ArrayList<>();
        boolean crossedPageBreak = false;
        for (JsonNode block : rawBlocks) {
            switch (typeOf(block)) {
                case "pageBreak" -> crossedPageBreak = true;
                case "paragraph" -> {
                    String text = ChapterDocument.lineOf(block);
                    if (text.isBlank()) {
                        continue;
                    }
                    if (crossedPageBreak
                            && !cleaned.isEmpty()
                            && "paragraph".equals(typeOf(cleaned.getLast()))
                            && shouldJoinAcrossPage(ChapterDocument.lineOf(cleaned.getLast()), text)) {
                        joinParagraphs(cleaned.getLast(), block);
                    } else if (block instanceof ObjectNode paragraph) {
                        cleaned.add(paragraph.deepCopy());
                    }
                    crossedPageBreak = false;
                }
                case "image" -> {
                    if (block instanceof ObjectNode image) {
                        cleaned.add(readingImage(image, urlOfPath));
                    }
                    crossedPageBreak = false;
                }
                case "table" -> {
                    if (block instanceof ObjectNode table) {
                        cleaned.add(readingTable(table));
                    }
                    crossedPageBreak = false;
                }
                default -> {
                }
            }
        }
        return cleaned;
    }

    /** Ký URL tạm cho ảnh hợp lệ và xóa đường dẫn storage, mô tả nội bộ. */
    private static ObjectNode readingImage(ObjectNode block, UnaryOperator<String> urlOfPath) {
        ObjectNode copy = block.deepCopy();
        if (copy.path("attrs") instanceof ObjectNode attrs) {
            String path = attrs.path("path").asString("");
            String url = isImagePath(path) ? urlOfPath.apply(path) : null;
            attrs.remove("path");
            attrs.remove("description");
            // createSignUrl trả lại chính filePath khi ký GCS lỗi; không trả đường dẫn nội bộ ra client
            if (StringUtils.isBlank(url) || url.equals(path)) {
                attrs.remove("src");
            } else {
                attrs.put("src", url);
            }
        }
        return copy;
    }

    /** Xóa mô tả nội bộ của bảng, giữ nguyên dữ liệu ô và chú thích. */
    private static ObjectNode readingTable(ObjectNode block) {
        ObjectNode copy = block.deepCopy();
        if (copy.path("attrs") instanceof ObjectNode attrs) {
            attrs.remove("description");
        }
        return copy;
    }

    /** Thêm block vào tài liệu đọc; tách nhỏ đoạn thuần text quá dài hoặc có ký tự xuống dòng. */
    private static void appendReadingBlock(ArrayNode blocks, ObjectNode block) {
        if (!"paragraph".equals(typeOf(block)) || !isPlainBodyParagraph(block)) {
            blocks.add(block);
            return;
        }
        String text = ChapterDocument.lineOf(block).strip();
        if (text.length() <= MAX_READING_PARAGRAPH_CHARS && text.indexOf('\n') < 0) {
            blocks.add(block);
            return;
        }
        String align = block.path("attrs").path("textAlign").asString("");
        for (String line : text.split("\\R+")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            List<String> pieces = trimmed.length() > MAX_READING_PARAGRAPH_CHARS
                    ? splitLongParagraph(trimmed)
                    : List.of(trimmed);
            pieces.forEach(piece -> appendReadingParagraph(blocks, piece, align));
        }
    }

    /** Thêm một đoạn văn và giữ nguyên căn lề (nếu có) từ đoạn gốc. */
    private static void appendReadingParagraph(ArrayNode blocks, String text, String align) {
        appendParagraph(blocks, text);
        if (!align.isEmpty()) {
            ((ObjectNode) blocks.get(blocks.size() - 1)).putObject("attrs").put("textAlign", align);
        }
    }

    /** Chỉ nối khi đoạn trước chưa kết thúc câu và đoạn sau mở đầu bằng chữ thường (hoặc dấu phẩy/chấm phẩy). */
    private static boolean shouldJoinAcrossPage(String prev, String next) {
        String left = prev.stripTrailing();
        String right = next.stripLeading();
        if (left.isEmpty() || right.isEmpty() || ".!?…:;”\"')]".indexOf(left.charAt(left.length() - 1)) >= 0) {
            return false;
        }
        int first = right.codePointAt(0);
        return Character.isLowerCase(first) || first == ',' || first == ';';
    }

    /** Nối các node văn bản của đoạn sau vào cuối đoạn trước, giữ nguyên định dạng inline. */
    private static void joinParagraphs(ObjectNode target, JsonNode next) {
        ArrayNode content = target.path("content") instanceof ArrayNode array ? array : target.putArray("content");
        String prevText = ChapterDocument.lineOf(target);
        String nextText = ChapterDocument.lineOf(next);
        char nextFirst = nextText.isEmpty() ? '\0' : nextText.charAt(0);
        boolean needsSpace = !prevText.isEmpty() && !nextText.isEmpty()
                && !Character.isWhitespace(prevText.charAt(prevText.length() - 1))
                && !Character.isWhitespace(nextFirst)
                && nextFirst != ',' && nextFirst != ';';
        if (needsSpace) {
            content.addObject().put("type", "text").put("text", " ");
        }
        next.path("content").forEach(child -> content.add(child.deepCopy()));
    }

    /** Chỉ coi là đoạn văn bản thuần khi không căn giữa/phải và không có định dạng đậm/nghiêng/gạch chân. */
    private static boolean isPlainBodyParagraph(ObjectNode block) {
        String align = block.path("attrs").path("textAlign").asString("");
        if (!align.isEmpty() && !"left".equals(align) && !"justify".equals(align)) {
            return false;
        }
        for (JsonNode child : block.path("content")) {
            JsonNode marks = child.path("marks");
            if (marks.isArray() && !marks.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Tách mềm đoạn dài tại cuối câu quanh mốc chuẩn, tránh để đoạn đuôi quá ngắn. */
    private static List<String> splitLongParagraph(String text) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        int length = text.length();
        for (int i = 0; i < length; i++) {
            if (!isSentenceEnd(text, i)) {
                continue;
            }
            int end = i + 1;
            while (end < length && "”\"')]".indexOf(text.charAt(end)) >= 0) {
                end++;
            }
            if (end >= length || !Character.isWhitespace(text.charAt(end))) {
                continue;
            }
            int nextStart = end;
            while (nextStart < length && Character.isWhitespace(text.charAt(nextStart))) {
                nextStart++;
            }
            if (nextStart >= length || !isSentenceStart(text.codePointAt(nextStart))) {
                continue;
            }
            if (end - start >= TARGET_READING_PARAGRAPH_CHARS && length - nextStart >= MIN_READING_TAIL_CHARS) {
                parts.add(text.substring(start, end).strip());
                start = nextStart;
                i = nextStart - 1;
            }
        }
        String tail = text.substring(start).strip();
        if (!tail.isEmpty()) {
            parts.add(tail);
        }
        return parts;
    }

    /** Kiểm tra dấu kết câu thật sự, bỏ qua dấu chấm lửng và từ viết tắt ngắn (TS., PGS., ...). */
    private static boolean isSentenceEnd(String text, int index) {
        char ch = text.charAt(index);
        if (ch != '.' && ch != '!' && ch != '?' && ch != '…') {
            return false;
        }
        if (ch != '.') {
            return true;
        }
        if (index + 1 < text.length() && text.charAt(index + 1) == '.') {
            return false;
        }
        int wordStart = index;
        while (wordStart > 0 && Character.isLetter(text.charAt(wordStart - 1))) {
            wordStart--;
        }
        String word = text.substring(wordStart, index);
        return word.length() != 1 && !NON_SPLITTING_ABBRS.contains(word.toLowerCase(Locale.ROOT));
    }

    /** Ký tự hợp lệ để bắt đầu câu mới sau khi tách đoạn (chữ hoa, ngoặc kép, gạch đầu dòng). */
    private static boolean isSentenceStart(int codePoint) {
        return Character.isUpperCase(codePoint)
                || codePoint == '"' || codePoint == '“' || codePoint == '\''
                || codePoint == '–' || codePoint == '—' || codePoint == '-' || codePoint == '(';
    }

    @Override
    public List<ChapterAttachment> attachments(String content) {
        if (StringUtils.isBlank(content)) {
            return List.of();
        }
        List<ChapterAttachment> attachments = new ArrayList<>();
        for (JsonNode block : readBlocks(content)) {
            JsonNode attrs = block.path("attrs");
            String caption = attrs.path("caption").asString("");
            switch (typeOf(block)) {
                case "image" -> attachments.add(
                        new ChapterAttachment.Image(attrs.path("path").asString(""), caption));
                case "table" -> attachments.add(new ChapterAttachment.Table(
                        rows(attrs.path("rows")), Math.max(0, attrs.path("headerRows").asInt(0)), caption));
                default -> {
                }
            }
        }
        return attachments;
    }

    @Override
    public String chatText(String content) {
        String sanitized = sanitize(content);
        if (StringUtils.isBlank(sanitized)) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        for (JsonNode block : readBlocks(sanitized)) {
            JsonNode attrs = block.path("attrs");
            switch (typeOf(block)) {
                case "paragraph" -> appendParagraphChatText(result, block);
                case "table" -> appendTableChatText(result, attrs);
                case "image" -> appendImageChatText(result, attrs);
                case "pageBreak" -> {
                    // Ngắt trang chỉ phục vụ trình bày/PDF, không đưa vào ngữ cảnh hỏi đáp.
                }
                default -> throw new BusinessException(BusinessError.CHAPTER_CONTENT_INVALID);
            }
        }
        return result.toString().strip();
    }

    private static void appendParagraphChatText(StringBuilder result, JsonNode block) {
        for (JsonNode child : block.path("content")) {
            result.append(child.path("text").asString(""));
        }
        result.append('\n');
    }

    private static void appendTableChatText(StringBuilder result, JsonNode attrs) {
        result.append("[Bảng] ").append(extractDescription(attrs)).append('\n');
        for (JsonNode row : attrs.path("rows")) {
            boolean first = true;
            for (JsonNode cell : row) {
                if (!first) {
                    result.append(" | ");
                }
                result.append(cell.asString(""));
                first = false;
            }
            result.append('\n');
        }
    }

    private static void appendImageChatText(StringBuilder result, JsonNode attrs) {
        String description = extractDescription(attrs);
        if (!description.isBlank()) {
            result.append("[Mô tả ảnh, chưa phân tích ảnh] ").append(description).append('\n');
        }
    }

    private static String extractDescription(JsonNode attrs) {
        String caption = attrs.path("caption").asString("").strip();
        return caption.isEmpty() ? attrs.path("description").asString("").strip() : caption;
    }

    @Override
    public String merge(List<Chapter> chapters) {
        ObjectNode doc = JSON.createObjectNode().put("type", "doc");
        ArrayNode blocks = doc.putArray("content");
        for (Chapter chapter : chapters) {
            if (chapter != chapters.getFirst()) {
                appendParagraph(blocks, chapter.getTitle());
            }
            if (!StringUtils.isBlank(chapter.getContent())) {
                readBlocks(chapter.getContent()).forEach(block -> blocks.add(block.deepCopy()));
            }
        }
        return JSON.writeValueAsString(doc);
    }

    private static List<List<String>> rows(JsonNode rowsNode) {
        List<List<String>> rows = new ArrayList<>();
        for (JsonNode row : rowsNode) {
            List<String> cells = new ArrayList<>();
            row.forEach(cell -> cells.add(cell.asString("")));
            rows.add(cells);
        }
        return rows;
    }

    private static void appendParagraph(ArrayNode blocks, String text) {
        ObjectNode paragraph = blocks.addObject().put("type", "paragraph");
        if (!text.isEmpty()) {
            paragraph.putArray("content").addObject().put("type", "text").put("text", text);
        }
    }

    private static String typeOf(JsonNode block) {
        return block.path("type").asString("");
    }

    private static boolean isImagePath(String path) {
        return path.startsWith(IMAGE_PATH_PREFIX) && !path.contains("..");
    }

    private static JsonNode readDoc(String content) {
        try {
            return JSON.readTree(content);
        } catch (JacksonException e) {
            throw new BusinessException(BusinessError.CHAPTER_CONTENT_INVALID);
        }
    }

    private static JsonNode readBlocks(String content) {
        JsonNode blocks = readDoc(content).path("content");
        if (!blocks.isArray()) {
            throw new BusinessException(BusinessError.CHAPTER_CONTENT_INVALID);
        }
        return blocks;
    }
}
