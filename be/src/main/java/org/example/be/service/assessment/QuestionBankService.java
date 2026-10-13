package org.example.be.service.assessment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.dto.assessment.AssessmentDtos.BulkCreateQuestionsRequest;
import org.example.be.dto.assessment.AssessmentDtos.BulkMoveRequest;
import org.example.be.dto.assessment.AssessmentDtos.ChoiceRequest;
import org.example.be.dto.assessment.AssessmentDtos.ExtractedTextResponse;
import org.example.be.dto.assessment.AssessmentDtos.ParsedQuestion;
import org.example.be.dto.assessment.AssessmentDtos.QuestionRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.RandomPickRequest;
import org.example.be.dto.assessment.AssessmentDtos.RandomPickResponse;
import org.example.be.dto.assessment.AssessmentDtos.RuleRequest;
import org.example.be.dto.assessment.AssessmentDtos.RuleResponse;
import org.example.be.entity.assessment.Question;
import org.example.be.entity.assessment.QuestionChoice;
import org.example.be.repository.assessment.QuestionChoiceRepository;
import org.example.be.repository.assessment.QuestionRepository;
import org.example.be.repository.assessment.TestQuestionRepository;
import org.example.be.repository.classroom.SubjectRepository;
import org.example.be.exception.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipInputStream;

/** Each teacher's own question bank: single-choice questions filed in partitions. */
@Service
@RequiredArgsConstructor
@Slf4j
public class QuestionBankService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final short DEFAULT_DIFFICULTY = 2;
    private static final long MAX_DOCX_BYTES = 10L * 1024 * 1024;
    private static final long MAX_DOCX_UNCOMPRESSED_BYTES = 50L * 1024 * 1024;
    private static final int MAX_DOCX_ENTRIES = 2_000;
    private static final String BOMB_MESSAGE = "Tệp Word có dung lượng giải nén quá lớn, hãy tách thành nhiều tệp nhỏ";
    private static final int MAX_EXTRACTED_CHARS = 200_000;
    private static final String LEGACY_DOC_MESSAGE =
            "Định dạng Word cũ (.doc) chưa được hỗ trợ. Hãy mở tệp bằng Word và lưu lại thành .docx.";
    private static final String UNREADABLE_DOCX_MESSAGE = "Không đọc được tệp Word, hãy kiểm tra tệp có bị hỏng không";

    public record SubjectOption(Long id, String name) {
    }

    /**
     * Search filter. partitionId null = every partition; includeChildren also searches sub-partitions; unassigned keeps
     * only questions not filed; missingAnswer keeps only questions without a correct choice.
     */
    public record QuestionFilter(Long partitionId, boolean includeChildren, boolean unassigned, boolean missingAnswer,
                                 Short difficulty, String keyword, String gradeLevel, String source) {
    }

    private final QuestionRepository questionRepository;
    private final QuestionChoiceRepository choiceRepository;
    private final TestQuestionRepository testQuestionRepository;
    private final QuestionPartitionService partitionService;
    private final SubjectRepository subjectRepository;
    private final QuestionMapper mapper;

    /** The teacher's subjects as id/name options. */
    @Transactional(readOnly = true)
    public List<SubjectOption> subjects(Long teacherId) {
        return subjectRepository.findByTeacherIdAndDeletedAtIsNullOrderBySubjectName(teacherId).stream()
                .map(s -> new SubjectOption(s.getId(), s.getSubjectName())).toList();
    }

    // ----- search -----

    /** Searches the teacher's question bank (keyword and source matched case-insensitively). */
    @Transactional(readOnly = true)
    public List<QuestionResponse> questions(Long teacherId, QuestionFilter filter) {
        boolean all = filter.partitionId() == null;
        Set<Long> partitions = Set.of(-1L);
        if (!all) {
            PartitionTree tree = partitionService.tree(teacherId);
            if (!tree.contains(filter.partitionId())) {
                throw ApiException.notFound("phân vùng");
            }
            partitions = filter.includeChildren() ? tree.selfAndDescendants(filter.partitionId()) : Set.of(filter.partitionId());
        }
        return mapper.toResponses(questionRepository.search(teacherId, all, partitions, filter.unassigned(),
                filter.missingAnswer(), filter.difficulty(), like(filter.keyword()), blankToNull(filter.gradeLevel()),
                like(filter.source())));
    }

    /** One question owned by the teacher. */
    @Transactional(readOnly = true)
    public QuestionResponse question(Long teacherId, Long questionId) {
        return mapper.toResponses(List.of(requireQuestion(teacherId, questionId))).getFirst();
    }

    // ----- create / edit -----

    /** Validates and creates a question with its choices (answer key optional). */
    @Transactional
    public QuestionResponse create(Long teacherId, QuestionRequest request) {
        return question(teacherId, insert(teacherId, request, request.partitionId()).getId());
    }

    /** Saves many questions into one partition (pasted text after preview); all or nothing. */
    @Transactional
    public List<QuestionResponse> bulkCreate(Long teacherId, BulkCreateQuestionsRequest request) {
        if (request.partitionId() != null) {
            partitionService.requirePartition(teacherId, request.partitionId()); // 404 before per-question messages
        }
        List<Question> created = new ArrayList<>();
        int number = 1;
        for (QuestionRequest q : request.questions()) {
            try {
                created.add(insert(teacherId, q, request.partitionId()));
            } catch (ApiException e) {
                throw ApiException.badRequest("Câu " + number + ": " + e.getMessage());
            }
            number++;
        }
        return mapper.toResponses(created);
    }

    /** Splits pasted text into questions for preview; nothing is saved. */
    public List<ParsedQuestion> parseText(String text) {
        return QuestionTextParser.parse(text);
    }

    /**
     * Extracts the text of an uploaded .docx for the paste-import box. The file is only read in memory, never stored.
     * The type is checked by extension and ZIP signature (browsers often send an empty or generic content type).
     */
    public ExtractedTextResponse extractText(String filename, byte[] content) {
        checkDocxUpload(filename, content.length);
        if (startsWith(content, 0xD0, 0xCF, 0x11, 0xE0)) {
            throw ApiException.badRequest(LEGACY_DOC_MESSAGE);
        }
        if (!startsWith(content, 0x50, 0x4B, 0x03, 0x04)) {
            throw ApiException.badRequest(UNREADABLE_DOCX_MESSAGE);
        }
        checkNotZipBomb(content);
        String text;
        try {
            text = DocxTextExtractor.extract(content);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not read uploaded .docx: {}", e.getClass().getName());
            throw ApiException.badRequest(UNREADABLE_DOCX_MESSAGE);
        }
        if (text.length() > MAX_EXTRACTED_CHARS) {
            throw ApiException.badRequest("Tài liệu quá dài (hơn 200.000 ký tự), hãy tách thành nhiều tệp nhỏ");
        }
        return new ExtractedTextResponse(text);
    }

    /**
     * Cheap pre-checks done before the upload is read into memory: file name/extension and size.
     *
     * @param size uploaded size in bytes
     */
    public void checkDocxUpload(String filename, long size) {
        String lower = filename == null ? "" : filename.strip().toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".docx") && !lower.endsWith(".doc")) {
            throw ApiException.badRequest("Chỉ hỗ trợ tệp Word .docx");
        }
        if (lower.endsWith(".doc")) {
            throw ApiException.badRequest(LEGACY_DOC_MESSAGE);
        }
        if (size == 0) {
            throw ApiException.badRequest("Tệp rỗng");
        }
        if (size > MAX_DOCX_BYTES) {
            throw ApiException.badRequest("Tệp Word tối đa 10 MB");
        }
    }

    /**
     * Rejects zip bombs: streams through the archive counting entries and uncompressed bytes (POI would otherwise
     * build the whole document in memory) without touching the global ZipSecureFile settings.
     */
    private static void checkNotZipBomb(byte[] content) {
        long total = 0;
        int entries = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            while (zip.getNextEntry() != null) {
                if (++entries > MAX_DOCX_ENTRIES) {
                    throw ApiException.badRequest(BOMB_MESSAGE);
                }
                int n;
                while ((n = zip.read(buffer)) > 0) {
                    total += n;
                    if (total > MAX_DOCX_UNCOMPRESSED_BYTES) {
                        throw ApiException.badRequest(BOMB_MESSAGE);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException api) {
                throw api;
            }
            throw ApiException.badRequest(UNREADABLE_DOCX_MESSAGE);
        }
    }

    /** True when the content begins with exactly the given signature bytes. */
    private static boolean startsWith(byte[] content, int... signature) {
        if (content.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((content[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Edits a question. Once used in a test, choices keep their rows (past answers point at them): texts and the correct
     * choice can change but not the number of choices, and the answer key cannot be removed.
     */
    @Transactional
    public QuestionResponse update(Long teacherId, Long questionId, QuestionRequest request) {
        Question question = requireQuestion(teacherId, questionId);
        validate(request);
        boolean used = testQuestionRepository.isQuestionUsed(questionId);
        apply(question, teacherId, request, request.partitionId());
        if (!used) {
            choiceRepository.deleteByQuestionId(questionId);
            saveChoices(questionId, request.choices());
            return question(teacherId, questionId);
        }
        List<QuestionChoice> choices = mapper.choices(List.of(questionId)).getOrDefault(questionId, List.of());
        if (choices.size() != request.choices().size()) {
            throw ApiException.badRequest("Câu hỏi đã dùng trong bài kiểm tra, không thể thêm/bớt phương án. Hãy nhân bản câu hỏi.");
        }
        int correct = correctIndex(request.choices());
        if (correct < 0) {
            throw ApiException.badRequest("Câu hỏi đã dùng trong bài kiểm tra phải có đáp án đúng");
        }
        clearCorrect(choices);
        for (int i = 0; i < choices.size(); i++) {
            choices.get(i).setChoiceContent(request.choices().get(i).content().trim());
            choices.get(i).setCorrect(i == correct);
        }
        choiceRepository.flush();
        return question(teacherId, questionId);
    }

    /** Sets the correct choice of a question ("đặt đáp án nhanh"); the choice must belong to the question. */
    @Transactional
    public QuestionResponse setAnswer(Long teacherId, Long questionId, Long choiceId) {
        requireQuestion(teacherId, questionId);
        List<QuestionChoice> choices = mapper.choices(List.of(questionId)).getOrDefault(questionId, List.of());
        QuestionChoice target = choices.stream().filter(c -> c.getId().equals(choiceId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("phương án"));
        clearCorrect(choices);
        target.setCorrect(true);
        choiceRepository.flush();
        return question(teacherId, questionId);
    }

    /** Copy of a question (same partition) that can be restructured freely. */
    @Transactional
    public QuestionResponse duplicate(Long teacherId, Long questionId) {
        Question source = requireQuestion(teacherId, questionId);
        Question copy = new Question();
        copy.setTeacherId(teacherId);
        copy.setPartitionId(source.getPartitionId());
        copy.setQuestionContent(source.getQuestionContent());
        copy.setDifficultyLevel(source.getDifficultyLevel());
        copy.setExplanation(source.getExplanation());
        copy.setGradeLevel(source.getGradeLevel());
        copy.setQuestionSource(source.getQuestionSource());
        questionRepository.save(copy);
        saveChoices(copy.getId(), mapper.choices(List.of(questionId)).getOrDefault(questionId, List.of()).stream()
                .map(c -> new ChoiceRequest(c.getChoiceContent(), c.isCorrect())).toList());
        return question(teacherId, copy.getId());
    }

    /** Moves questions to a partition of the teacher (null = not filed). */
    @Transactional
    public List<QuestionResponse> bulkMove(Long teacherId, BulkMoveRequest request) {
        Long target = request.partitionId() == null ? null : partitionService.requirePartition(teacherId, request.partitionId()).getId();
        List<Question> questions = request.questionIds().stream().map(id -> requireQuestion(teacherId, id)).toList();
        questions.forEach(q -> q.setPartitionId(target));
        questionRepository.flush();
        return mapper.toResponses(questions);
    }

    /** Soft-deletes a question; tests that already use it keep working. */
    @Transactional
    public void delete(Long teacherId, Long questionId) {
        requireQuestion(teacherId, questionId).setDeletedAt(Instant.now());
    }

    // ----- random pick -----

    /**
     * Picks random questions (with an answer key) for each rule, never the same question twice nor an excluded one;
     * nothing is saved. Rules that cannot be filled are reported in {@code shortages}.
     */
    @Transactional(readOnly = true)
    public RandomPickResponse randomPick(Long teacherId, RandomPickRequest request) {
        PartitionTree tree = partitionService.tree(teacherId);
        Set<Long> used = new HashSet<>(request.excludeQuestionIds() == null ? Set.of() : request.excludeQuestionIds());
        List<Question> picked = new ArrayList<>();
        List<RuleResponse> rules = new ArrayList<>();
        List<String> shortages = new ArrayList<>();
        for (RuleRequest rule : request.rules()) {
            List<Question> pool = new ArrayList<>(pool(teacherId, tree, rule));
            long available = pool.size();
            pool.removeIf(q -> used.contains(q.getId()));
            Collections.shuffle(pool, RANDOM);
            List<Question> chosen = pool.subList(0, Math.min(rule.questionCount(), pool.size()));
            if (chosen.size() < rule.questionCount()) {
                shortages.add(tree.path(rule.partitionId()) + difficultyLabel(rule.difficultyLevel()) + ": thiếu "
                        + (rule.questionCount() - chosen.size()) + " câu");
            }
            chosen.forEach(q -> used.add(q.getId()));
            picked.addAll(chosen);
            rules.add(ruleResponse(null, rule, tree, available));
        }
        return new RandomPickResponse(mapper.toResponses(picked), rules, shortages);
    }

    /**
     * Questions with an answer key matching a rule: the partition (and its sub-partitions unless switched off) at the
     * rule's difficulty; 404 when the partition is not the teacher's.
     */
    List<Question> pool(Long teacherId, PartitionTree tree, RuleRequest rule) {
        if (!tree.contains(rule.partitionId())) {
            throw ApiException.notFound("phân vùng");
        }
        Set<Long> partitions = Boolean.FALSE.equals(rule.includeChildren())
                ? Set.of(rule.partitionId()) : tree.selfAndDescendants(rule.partitionId());
        Short difficulty = rule.difficultyLevel() == null ? null : rule.difficultyLevel().shortValue();
        return questionRepository.findForPick(teacherId, partitions, difficulty);
    }

    /** Rule as returned to the teacher, with the number of questions currently available for it. */
    RuleResponse ruleResponse(Long id, RuleRequest rule, PartitionTree tree, long available) {
        return new RuleResponse(id, rule.partitionId(), tree.path(rule.partitionId()), rule.difficultyLevel(),
                !Boolean.FALSE.equals(rule.includeChildren()), rule.questionCount(), available);
    }

    /** " (độ khó n)" or empty for any difficulty. */
    private static String difficultyLabel(Integer difficulty) {
        return difficulty == null ? "" : " (độ khó " + difficulty + ")";
    }

    // ----- helpers -----

    /** Validates and inserts a question with its choices into the given partition. */
    private Question insert(Long teacherId, QuestionRequest request, Long partitionId) {
        validate(request);
        Question question = new Question();
        question.setTeacherId(teacherId);
        apply(question, teacherId, request, partitionId);
        questionRepository.save(question);
        saveChoices(question.getId(), request.choices());
        return question;
    }

    /** 2–6 non-blank choices and at most one correct choice. */
    private static void validate(QuestionRequest request) {
        List<ChoiceRequest> choices = request.choices();
        if (choices.size() < QuestionTextParser.MIN_CHOICES || choices.size() > QuestionTextParser.MAX_CHOICES) {
            throw ApiException.badRequest("Câu hỏi cần từ " + QuestionTextParser.MIN_CHOICES + " đến "
                    + QuestionTextParser.MAX_CHOICES + " phương án");
        }
        if (choices.stream().filter(ChoiceRequest::correct).count() > 1) {
            throw ApiException.badRequest("Mỗi câu chỉ có 1 đáp án đúng");
        }
    }

    /** Copies content, difficulty, explanation, grade level, source and partition (owned by the teacher). */
    private void apply(Question question, Long teacherId, QuestionRequest request, Long partitionId) {
        question.setQuestionContent(request.content().trim());
        question.setDifficultyLevel(request.difficultyLevel() == null ? DEFAULT_DIFFICULTY : request.difficultyLevel().shortValue());
        question.setExplanation(blankToNull(request.explanation()));
        question.setGradeLevel(blankToNull(request.gradeLevel()));
        question.setQuestionSource(blankToNull(request.questionSource()));
        question.setPartitionId(partitionId == null ? null : partitionService.requirePartition(teacherId, partitionId).getId());
    }

    /** Inserts choices in the given order. */
    private void saveChoices(Long questionId, List<ChoiceRequest> requested) {
        List<QuestionChoice> choices = new ArrayList<>();
        for (int i = 0; i < requested.size(); i++) {
            QuestionChoice choice = new QuestionChoice();
            choice.setQuestionId(questionId);
            choice.setChoiceContent(requested.get(i).content().trim());
            choice.setCorrect(requested.get(i).correct());
            choice.setDisplayOrder(i);
            choices.add(choice);
        }
        choiceRepository.saveAll(choices);
    }

    /**
     * Unmarks every correct choice and flushes, so a new correct choice never meets the old one in the DB (unique index
     * "one correct choice per question").
     */
    private void clearCorrect(List<QuestionChoice> choices) {
        choices.forEach(c -> c.setCorrect(false));
        choiceRepository.flush();
    }

    /** Index of the correct choice, or -1. */
    private static int correctIndex(List<ChoiceRequest> choices) {
        for (int i = 0; i < choices.size(); i++) {
            if (choices.get(i).correct()) {
                return i;
            }
        }
        return -1;
    }

    /** Loads a question owned by the teacher; 404 otherwise. */
    Question requireQuestion(Long teacherId, Long questionId) {
        return questionRepository.findByIdAndTeacherIdAndDeletedAtIsNull(questionId, teacherId)
                .orElseThrow(() -> ApiException.notFound("câu hỏi"));
    }

    /** Lower-cased SQL LIKE pattern, or null when blank. */
    private static String like(String value) {
        return value == null || value.isBlank() ? null : "%" + value.trim().toLowerCase() + "%";
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
