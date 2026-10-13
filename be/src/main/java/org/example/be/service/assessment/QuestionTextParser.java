package org.example.be.service.assessment;

import org.example.be.dto.assessment.AssessmentDtos.ParsedChoice;
import org.example.be.dto.assessment.AssessmentDtos.ParsedQuestion;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits pasted text into single-choice questions (no AI, no dependency). Recognised layout:
 * <pre>
 * Câu 1. Phân số nào bằng 1/2?          (also "Câu 1:", "1.", "1)", "Question 1")
 * A. 2/4    B. 2/3                       (choices A–F, one or several per line; "*A." marks the correct one)
 * C. 3/5
 * D. 1/3
 * Đáp án: A                              (optional; also "ĐA: A", "Answer: A")
 * Lời giải: nhân cả tử và mẫu với 2.     (optional; also "Giải thích:")
 * </pre>
 * Questions without a header are separated by a blank line once they have choices. Lines that match nothing continue
 * the previous part (question text, last choice or explanation).
 */
public final class QuestionTextParser {

    public static final int MIN_CHOICES = 2;
    public static final int MAX_CHOICES = 6;
    public static final int MAX_QUESTIONS = 200;

    private static final Pattern HEADER = Pattern.compile(
            "^\\s*(?:(?:câu|cau|question|bài|bai)\\s*(\\d+)\\s*[:.)\\-]?|(\\d+)\\s*[.)])\\s*(.*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern ANSWER = Pattern.compile(
            "^\\s*(?:đáp\\s*án|dap\\s*an|đa|answer|key)(?:\\s*đúng|\\s*dung)?\\s*[:.\\-]?\\s*\\(?([A-Fa-f])\\)?\\s*\\.?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern EXPLANATION = Pattern.compile(
            "^\\s*(?:lời\\s*giải|loi\\s*giai|giải\\s*thích|giai\\s*thich|hướng\\s*dẫn|huong\\s*dan)\\s*[:.\\-]\\s*(.*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Choice marker: optional star, capital letter A–F, then ".", ")" or ":" and a space (or end of line). */
    private static final Pattern CHOICE = Pattern.compile("(?:^|(?<=\\s))(\\*?)([A-F])[.):](?:\\s+|$)");

    /** Static helper; not instantiable. */
    private QuestionTextParser() {
    }

    /** Question being read. */
    private static final class Draft {
        final StringBuilder content = new StringBuilder();
        final List<String> choices = new ArrayList<>();
        final List<Boolean> starred = new ArrayList<>();
        StringBuilder explanation;
        Character answer;
        Part part = Part.CONTENT;
        boolean closed;
    }

    /** Which part continuation lines belong to. */
    private enum Part { CONTENT, CHOICES, EXPLANATION }

    /** Parses the text; at most {@value #MAX_QUESTIONS} questions are returned. */
    public static List<ParsedQuestion> parse(String text) {
        List<Draft> drafts = new ArrayList<>();
        Draft current = null;
        for (String raw : text.replace("\r\n", "\n").replace('\r', '\n').split("\n")) {
            String line = raw.strip();
            if (line.isEmpty()) {
                if (current != null && !current.choices.isEmpty()) {
                    current.closed = true;
                }
                continue;
            }
            Matcher header = HEADER.matcher(line);
            if (header.matches() && !startsWithChoice(line)) {
                current = new Draft();
                drafts.add(current);
                current.content.append(header.group(3).strip());
                continue;
            }
            if (current == null || (current.closed && !startsWithChoice(line) && !ANSWER.matcher(line).matches()
                    && !EXPLANATION.matcher(line).matches())) {
                current = new Draft();
                drafts.add(current);
                current.content.append(line);
                continue;
            }
            Matcher answer = ANSWER.matcher(line);
            if (answer.matches()) {
                current.answer = Character.toUpperCase(answer.group(1).charAt(0));
                continue;
            }
            Matcher explanation = EXPLANATION.matcher(line);
            if (explanation.matches()) {
                current.explanation = new StringBuilder(explanation.group(1).strip());
                current.part = Part.EXPLANATION;
                continue;
            }
            if (current.part != Part.EXPLANATION && addChoices(current, line)) {
                current.part = Part.CHOICES;
                continue;
            }
            switch (current.part) {
                case CONTENT -> append(current.content, line, "\n");
                case CHOICES -> {
                    int last = current.choices.size() - 1;
                    current.choices.set(last, current.choices.get(last) + " " + line);
                }
                case EXPLANATION -> append(current.explanation, line, "\n");
            }
        }
        List<ParsedQuestion> result = new ArrayList<>();
        for (Draft d : drafts.subList(0, Math.min(drafts.size(), MAX_QUESTIONS))) {
            result.add(finish(result.size() + 1, d));
        }
        return result;
    }

    /** Whether the line begins with a choice marker for letter A ("A." / "*A)"), or any letter once choices started. */
    private static boolean startsWithChoice(String line) {
        Matcher m = CHOICE.matcher(line);
        return m.find() && m.start() == 0;
    }

    /**
     * Reads one or more choices from a line that starts with the next expected letter; later markers count only when
     * they continue the sequence (so "A. có 2 cách: B. …" inside a choice is kept only if B is expected next).
     */
    private static boolean addChoices(Draft draft, String line) {
        Matcher m = CHOICE.matcher(line);
        if (!m.find() || m.start() != 0) {
            return false;
        }
        char expected = (char) ('A' + draft.choices.size());
        if (m.group(2).charAt(0) != expected) {
            return false;
        }
        List<int[]> marks = new ArrayList<>(); // [markerStart, contentStart, starred]
        marks.add(new int[]{m.start(), m.end(), m.group(1).isEmpty() ? 0 : 1});
        expected++;
        while (m.find()) {
            if (m.group(2).charAt(0) == expected) {
                marks.add(new int[]{m.start(), m.end(), m.group(1).isEmpty() ? 0 : 1});
                expected++;
            }
        }
        for (int i = 0; i < marks.size(); i++) {
            int end = i + 1 < marks.size() ? marks.get(i + 1)[0] : line.length();
            draft.choices.add(line.substring(marks.get(i)[1], end).strip());
            draft.starred.add(marks.get(i)[2] == 1);
        }
        return true;
    }

    /** Builds the parsed question and its warnings (wrong choice count, unknown or several answers, empty text). */
    private static ParsedQuestion finish(int number, Draft d) {
        List<String> warnings = new ArrayList<>();
        String content = d.content.toString().strip();
        if (content.isEmpty()) {
            warnings.add("Thiếu nội dung câu hỏi");
        }
        List<String> texts = d.choices.stream().map(String::strip).toList();
        if (texts.size() < MIN_CHOICES) {
            warnings.add("Cần ít nhất " + MIN_CHOICES + " phương án");
        }
        if (texts.size() > MAX_CHOICES) {
            warnings.add("Tối đa " + MAX_CHOICES + " phương án (A–F)");
        }
        if (texts.stream().anyMatch(String::isEmpty)) {
            warnings.add("Có phương án trống");
        }
        int correct = -1;
        long stars = d.starred.stream().filter(Boolean::booleanValue).count();
        if (d.answer != null) {
            int index = d.answer - 'A';
            if (index < texts.size()) {
                correct = index;
            } else {
                warnings.add("Đáp án " + d.answer + " không có trong các phương án");
            }
        } else if (stars == 1) {
            correct = d.starred.indexOf(true);
        }
        if (stars > 1 && d.answer == null) {
            warnings.add("Có nhiều hơn 1 phương án đánh dấu *");
        }
        if (correct < 0 && warnings.isEmpty()) {
            warnings.add("Chưa có đáp án đúng — câu sẽ lưu ở trạng thái thiếu đáp án");
        }
        List<ParsedChoice> choices = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            choices.add(new ParsedChoice(texts.get(i), i == correct));
        }
        String explanation = d.explanation == null || d.explanation.isEmpty() ? null : d.explanation.toString().strip();
        return new ParsedQuestion(number, content, choices, explanation, warnings);
    }

    /** Appends a line with a separator unless the builder is empty. */
    private static void append(StringBuilder builder, String line, String separator) {
        if (!builder.isEmpty()) {
            builder.append(separator);
        }
        builder.append(line);
    }
}
