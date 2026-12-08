package com.brainora.brainora.service;

import java.time.LocalDateTime;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.dto.AttachmentMeta;
import com.brainora.brainora.entity.Answer;
import com.brainora.brainora.entity.Question;
import com.brainora.brainora.entity.QuestionAttachment;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.AnswerRepository;
import com.brainora.brainora.repository.QuestionAttachmentRepository;
import com.brainora.brainora.repository.QuestionRepository;
import com.brainora.brainora.repository.UserRepository;

/**
 * "Time for Solving": anyone can post a question and anyone can answer it,
 * by name or anonymously. An anonymous author is stored but never sent to
 * other students.
 */
@Service
public class QuestionService {

    private static final String ANONYMOUS = "Anonymous";

    private final QuestionRepository questionRepository;
    private final AnswerRepository answerRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final QuestionAttachmentRepository attachmentRepository;

    public QuestionService(
            QuestionRepository questionRepository,
            AnswerRepository answerRepository,
            UserRepository userRepository,
            NotificationService notificationService,
            QuestionAttachmentRepository attachmentRepository
    ) {
        this.questionRepository = questionRepository;
        this.answerRepository = answerRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.attachmentRepository = attachmentRepository;
    }

    // A PDF attached to a question or an answer (the bytes are fetched separately)
    public record AttachmentView(Long id, String filename, long sizeBytes) {
    }

    public record AnswerView(
            Long id,
            String authorName,
            boolean anonymous,
            boolean mine,
            String body,
            LocalDateTime createdAt,
            AttachmentView attachment
    ) {
    }

    public record QuestionView(
            Long id,
            String title,
            String body,
            String authorName,
            boolean anonymous,
            boolean mine,
            LocalDateTime createdAt,
            AttachmentView attachment,
            List<AnswerView> answers
    ) {
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));
    }

    private static String clean(String value, String field, int min, int max) {

        String text = value == null ? "" : value.trim();

        if (text.length() < min) {
            throw new IllegalArgumentException(
                    min <= 1
                            ? "Please write the " + field + "."
                            : "The " + field + " must be at least " + min + " characters."
            );
        }

        if (text.length() > max) {
            throw new IllegalArgumentException(
                    "The " + field + " must be at most " + max + " characters."
            );
        }

        return text;
    }

    private Map<Long, String> names(Set<Long> userIds) {

        if (userIds.isEmpty()) {
            return Map.of();
        }

        return userRepository.findAllById(userIds)
                .stream()
                .collect(Collectors.toMap(User::getId, User::getName, (a, b) -> a));
    }

    // ---------- PDF attachments ----------

    private static final long MAX_PDF_BYTES = 10L * 1024 * 1024;

    private record Attachments(
            Map<Long, AttachmentView> byQuestion,
            Map<Long, AttachmentView> byAnswer
    ) {
    }

    private static AttachmentView toView(AttachmentMeta meta) {
        return new AttachmentView(meta.id(), meta.filename(), meta.sizeBytes());
    }

    private Attachments attachmentsFor(Collection<Long> questionIds, Collection<Long> answerIds) {

        Map<Long, AttachmentView> byQuestion = new java.util.HashMap<>();
        Map<Long, AttachmentView> byAnswer = new java.util.HashMap<>();

        if (!questionIds.isEmpty()) {
            attachmentRepository.findMetaByQuestionIds(questionIds)
                    .forEach(m -> byQuestion.put(m.questionId(), toView(m)));
        }

        if (!answerIds.isEmpty()) {
            attachmentRepository.findMetaByAnswerIds(answerIds)
                    .forEach(m -> byAnswer.put(m.answerId(), toView(m)));
        }

        return new Attachments(byQuestion, byAnswer);
    }

    // Checks the file and returns its bytes. Returns null when no file was sent.
    // Called BEFORE anything is saved, so a bad file never leaves a half-posted question.
    private static byte[] readPdf(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            return null;
        }

        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();

        if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PDF files can be attached.");
        }

        if (file.getSize() > MAX_PDF_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "The PDF must be 10 MB or smaller.");
        }

        byte[] bytes;

        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read the PDF.");
        }

        // A real PDF starts with "%PDF-" (a renamed file is rejected)
        boolean looksLikePdf = bytes.length > 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D'
                && bytes[3] == 'F' && bytes[4] == '-';

        if (!looksLikePdf) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That file is not a valid PDF.");
        }

        return bytes;
    }

    // ---------- duplicate solutions ----------

    private static final String PDF_NOTE = "See the attached PDF.";

    // Shorter answers ("yes", "42") may legitimately repeat, so they are not compared
    private static final int MIN_TEXT_CHARS_FOR_DUPLICATE = 15;

    private record Fingerprint(String fileHash, String textHash) {
    }

    private static Fingerprint fingerprint(byte[] pdf) {

        if (pdf == null) {
            return null;
        }

        return new Fingerprint(PdfFingerprint.sha256(pdf), PdfFingerprint.textHash(pdf));
    }

    /**
     * Stops the same solution being posted twice for one question.
     *  - with a PDF : same file, or a PDF with the same text inside
     *  - text only  : same words (capitals, spaces and punctuation ignored)
     * Runs BEFORE anything is saved.
     */
    private void rejectDuplicateSolution(
            Long me,
            Long questionId,
            String body,
            byte[] pdf,
            Fingerprint fp
    ) {

        List<Answer> existing = answerRepository
                .findByQuestionIdInOrderByCreatedAtAsc(List.of(questionId));

        if (existing.isEmpty()) {
            return;
        }

        Long matchedAnswerId = null;

        if (pdf != null) {

            List<Long> ids = existing.stream().map(Answer::getId).toList();

            List<Long> hits = attachmentRepository.findAnswerIdsByFileHash(ids, fp.fileHash());

            if (hits.isEmpty() && fp.textHash() != null) {
                hits = attachmentRepository.findAnswerIdsByTextHash(ids, fp.textHash());
            }

            if (!hits.isEmpty()) {
                matchedAnswerId = hits.get(0);
            }

        } else {

            String mine = PdfFingerprint.normalize(body);
            String note = PdfFingerprint.normalize(PDF_NOTE);

            if (mine.length() >= MIN_TEXT_CHARS_FOR_DUPLICATE) {

                for (Answer other : existing) {

                    String theirs = PdfFingerprint.normalize(other.getBody());

                    if (!theirs.equals(note) && theirs.equals(mine)) {
                        matchedAnswerId = other.getId();
                        break;
                    }
                }
            }
        }

        if (matchedAnswerId == null) {
            return;
        }

        final Long matched = matchedAnswerId;

        boolean mineAlready = existing.stream()
                .anyMatch(a -> a.getId().equals(matched) && a.getAuthorId().equals(me));

        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                mineAlready
                        ? "You have already posted this solution for this question."
                        : "This solution has already been posted for this question. "
                                + "Please add something new or write it in your own words."
        );
    }

    // With a PDF attached, the text may be left empty
    private static String bodyOrPdfNote(String body, byte[] pdf) {
        boolean empty = body == null || body.trim().isEmpty();
        return empty && pdf != null ? PDF_NOTE : body;
    }

    private void saveAttachment(
            MultipartFile file,
            byte[] bytes,
            Long questionId,
            Long answerId,
            Fingerprint fingerprint
    ) {

        if (bytes == null) {
            return;
        }

        String name = file.getOriginalFilename().trim();

        if (name.length() > 255) {
            name = name.substring(name.length() - 255);
        }

        QuestionAttachment attachment = new QuestionAttachment();
        attachment.setQuestionId(questionId);
        attachment.setAnswerId(answerId);
        attachment.setFilename(name);
        attachment.setSizeBytes(bytes.length);
        attachment.setData(bytes);
        attachment.setFileHash(fingerprint.fileHash());
        attachment.setTextHash(fingerprint.textHash());

        attachmentRepository.save(attachment);
    }

    @Transactional(readOnly = true)
    public QuestionAttachment attachment(Long id) {
        return attachmentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Attachment not found"
                ));
    }

    private QuestionView view(
            Question question,
            List<Answer> answers,
            Map<Long, String> names,
            Long me,
            Attachments attachments
    ) {

        List<AnswerView> answerViews = answers.stream()
                .map(a -> new AnswerView(
                        a.getId(),
                        a.isAnonymous() ? ANONYMOUS : names.getOrDefault(a.getAuthorId(), "Student"),
                        a.isAnonymous(),
                        a.getAuthorId().equals(me),
                        a.getBody(),
                        a.getCreatedAt(),
                        attachments.byAnswer().get(a.getId())
                ))
                .toList();

        return new QuestionView(
                question.getId(),
                question.getTitle(),
                question.getBody(),
                question.isAnonymous()
                        ? ANONYMOUS
                        : names.getOrDefault(question.getAuthorId(), "Student"),
                question.isAnonymous(),
                question.getAuthorId().equals(me),
                question.getCreatedAt(),
                attachments.byQuestion().get(question.getId()),
                answerViews
        );
    }

    @Transactional(readOnly = true)
    public List<QuestionView> list(String email) {

        Long me = findUser(email).getId();

        List<Question> questions = questionRepository.findAllByOrderByCreatedAtDesc();

        if (questions.isEmpty()) {
            return List.of();
        }

        List<Long> ids = questions.stream().map(Question::getId).toList();

        Map<Long, List<Answer>> answersByQuestion = answerRepository
                .findByQuestionIdInOrderByCreatedAtAsc(ids)
                .stream()
                .collect(Collectors.groupingBy(Answer::getQuestionId));

        // Look up names only for people who posted under their own name
        Set<Long> authorIds = new HashSet<>();

        for (Question q : questions) {
            if (!q.isAnonymous()) {
                authorIds.add(q.getAuthorId());
            }
        }

        answersByQuestion.values().forEach(list -> list.forEach(a -> {
            if (!a.isAnonymous()) {
                authorIds.add(a.getAuthorId());
            }
        }));

        Map<Long, String> names = names(authorIds);

        List<Long> answerIds = answersByQuestion.values().stream()
                .flatMap(List::stream)
                .map(Answer::getId)
                .toList();

        Attachments attachments = attachmentsFor(ids, answerIds);

        List<QuestionView> result = new ArrayList<>();

        for (Question q : questions) {
            result.add(view(
                    q,
                    answersByQuestion.getOrDefault(q.getId(), List.of()),
                    names,
                    me,
                    attachments
            ));
        }

        return result;
    }

    @Transactional
    public QuestionView ask(
            String email,
            String title,
            String body,
            boolean anonymous,
            MultipartFile file
    ) {

        User user = findUser(email);

        // Check the PDF first, so a bad file saves nothing
        byte[] pdf = readPdf(file);

        Question question = new Question();
        question.setAuthorId(user.getId());
        question.setTitle(clean(title, "title", 5, 200));
        question.setBody(clean(bodyOrPdfNote(body, pdf), "question", 1, 4000));
        question.setAnonymous(anonymous);

        Question saved = questionRepository.save(question);

        saveAttachment(file, pdf, saved.getId(), null, fingerprint(pdf));

        return view(
                saved,
                List.of(),
                names(Set.of(user.getId())),
                user.getId(),
                attachmentsFor(List.of(saved.getId()), List.of())
        );
    }

    @Transactional
    public QuestionView answer(
            String email,
            Long questionId,
            String body,
            boolean anonymous,
            MultipartFile file
    ) {

        User user = findUser(email);

        // Check the PDF first, so a bad file saves nothing
        byte[] pdf = readPdf(file);

        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Question not found"
                ));

        // Same solution already posted for this question? Stop here.
        Fingerprint fp = fingerprint(pdf);
        rejectDuplicateSolution(user.getId(), questionId, body, pdf, fp);

        Answer answer = new Answer();
        answer.setQuestionId(questionId);
        answer.setAuthorId(user.getId());
        answer.setBody(clean(bodyOrPdfNote(body, pdf), "answer", 1, 4000));
        answer.setAnonymous(anonymous);

        Answer savedAnswer = answerRepository.save(answer);

        saveAttachment(file, pdf, null, savedAnswer.getId(), fp);

        // Tell the person who asked (unless they answered themselves)
        if (!question.getAuthorId().equals(user.getId())) {

            String who = anonymous ? "Someone" : user.getName();

            notificationService.notifyUser(
                    question.getAuthorId(),
                    "ANSWER",
                    who + " answered your question '" + question.getTitle() + "'.",
                    null
            );
        }

        List<Answer> answers = answerRepository
                .findByQuestionIdInOrderByCreatedAtAsc(List.of(questionId));

        Set<Long> authorIds = new HashSet<>();

        if (!question.isAnonymous()) {
            authorIds.add(question.getAuthorId());
        }

        answers.stream()
                .filter(a -> !a.isAnonymous())
                .forEach(a -> authorIds.add(a.getAuthorId()));

        List<Long> answerIds = answers.stream().map(Answer::getId).toList();

        return view(
                question,
                answers,
                names(authorIds),
                user.getId(),
                attachmentsFor(List.of(questionId), answerIds)
        );
    }

    // You can delete only your own question (its answers go with it)
    @Transactional
    public void deleteQuestion(String email, Long id) {

        Long me = findUser(email).getId();

        Question question = questionRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Question not found"
                ));

        if (!question.getAuthorId().equals(me)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You can delete only your own question."
            );
        }

        // Remove the PDFs of the question and of all its answers
        List<Long> answerIds = answerRepository
                .findByQuestionIdInOrderByCreatedAtAsc(List.of(id))
                .stream()
                .map(Answer::getId)
                .toList();

        if (!answerIds.isEmpty()) {
            attachmentRepository.deleteByAnswerIdIn(answerIds);
        }

        attachmentRepository.deleteByQuestionId(id);
        answerRepository.deleteByQuestionId(id);
        questionRepository.delete(question);
    }

    // You can delete only your own answer
    @Transactional
    public void deleteAnswer(String email, Long id) {

        Long me = findUser(email).getId();

        Answer answer = answerRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Answer not found"
                ));

        if (!answer.getAuthorId().equals(me)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "You can delete only your own answer."
            );
        }

        attachmentRepository.deleteByAnswerId(id);
        answerRepository.delete(answer);
    }
}
