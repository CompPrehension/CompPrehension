package org.vstu.compprehension.repositories.data;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;
import org.vstu.compprehension.data.exerciseattempt.AttemptExerciseData;
import org.vstu.compprehension.data.exerciseattempt.AttemptGenerationContextData;
import org.vstu.compprehension.data.exerciseattempt.AttemptOwnerData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionInteractionData;
import org.vstu.compprehension.data.exerciseattempt.AttemptSummaryData;
import org.vstu.compprehension.data.exerciseattempt.GradePassbackTargetData;
import org.vstu.compprehension.data.question.ExerciseAttemptContextData;
import org.vstu.compprehension.entities.ExerciseAttemptEntity;
import org.vstu.compprehension.entities.ExerciseEntity;
import org.vstu.compprehension.entities.QuestionEntity;
import org.vstu.compprehension.enums.AttemptStatus;
import org.vstu.compprehension.mappers.Mapper;
import org.vstu.compprehension.repositories.entity.CourseRepository;
import org.vstu.compprehension.repositories.entity.ExerciseAttemptRepository.AttemptOwner;
import org.vstu.compprehension.repositories.entity.ExerciseAttemptRepository.AttemptSummaryRow;
import org.vstu.compprehension.repositories.entity.ExerciseAttemptRepository.GradePassbackTargetRow;
import org.vstu.compprehension.repositories.entity.ExerciseAttemptRepository;
import org.vstu.compprehension.repositories.entity.ExerciseRepository;
import org.vstu.compprehension.data.question.CountedKnowledgeData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.repositories.entity.InteractionRepository.InteractionRow;
import org.vstu.compprehension.repositories.entity.InteractionRepository;
import org.vstu.compprehension.repositories.entity.QuestionRepository;
import org.vstu.compprehension.repositories.entity.UserRepository;
import org.vstu.compprehension.repositories.mappers.AttemptQuestionMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class ExerciseAttemptDataRepository {
    private final ExerciseAttemptRepository exerciseAttemptRepository;
    private final QuestionRepository questionRepository;
    private final InteractionRepository interactionRepository;
    private final ExerciseRepository exerciseRepository;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final Mapper<ExerciseAttemptEntity, ExerciseAttemptContextData> attemptContextMapper;
    private final Mapper<GradePassbackTargetRow, GradePassbackTargetData> gradePassbackTargetMapper;
    private final Mapper<AttemptOwner, AttemptOwnerData> attemptOwnerMapper;
    private final Mapper<ExerciseEntity, AttemptExerciseData> attemptExerciseMapper;
    private final AttemptQuestionMapper attemptQuestionMapper;

    @Transactional(readOnly = true)
    public @NotNull ExerciseAttemptWithQuestionsData getAttemptWithQuestions(long attemptId) {
        return getAttemptWithQuestions(attemptId, List.of());
    }

    @Transactional(readOnly = true)
    public @NotNull List<Long> findUnansweredInteractionIds(long attemptId, long currentId) {
        return interactionRepository.findUnansweredInteractionIds(attemptId, currentId);
    }

    @Transactional(readOnly = true)
    public @NotNull ExerciseAttemptWithQuestionsData getAttemptWithQuestions(long attemptId, @NotNull List<Long> evaluating) {
        var attempt = exerciseAttemptRepository.findById(attemptId)
                .orElseThrow(() -> new NoSuchElementException("Exercise attempt " + attemptId + " not found"));
        var exerciseData = attempt.getExerciseSnapshot();

        var questions = questionRepository.findAllByAttemptIdFetchingMetadata(attemptId);
        var questionIds = questions.stream().map(QuestionEntity::getId).toList();

        var interactionRows = questionIds.isEmpty()
                ? List.<InteractionRow>of()
                : interactionRepository.findRowsByQuestionIdIn(questionIds, evaluating);

        Map<Long, List<AttemptQuestionInteractionData>> interactionsByQuestion = interactionRows.stream()
                .collect(Collectors.groupingBy(
                        InteractionRow::getQuestionId,
                        Collectors.mapping(ExerciseAttemptDataRepository::toInteractionData, Collectors.toList())));

        var questionsData = questions.stream()
                .map(q -> attemptQuestionMapper.map(
                        q, interactionsByQuestion.getOrDefault(q.getId(), List.of())))
                .toList();

        return new ExerciseAttemptWithQuestionsData(
                attempt.getId(), attempt.getUser().getId(), exerciseData, questionsData,
                attempt.getPassedStageGrades() == null ? Map.of() : Map.copyOf(attempt.getPassedStageGrades()));
    }

    @Transactional
    public void savePassedStageGrades(long attemptId, @NotNull Map<Integer, Float> grades) {
        var attempt = exerciseAttemptRepository.findById(attemptId).orElseThrow();
        attempt.setPassedStageGrades(Map.copyOf(grades));
        exerciseAttemptRepository.saveAndFlush(attempt);
    }

    @Transactional(readOnly = true)
    public @NotNull AttemptGenerationContextData getGenerationContext(long attemptId) {
        var attempt = exerciseAttemptRepository.findByIdFetchingExerciseAndUser(attemptId)
                .orElseThrow(() -> new NoSuchElementException("Exercise attempt " + attemptId + " not found"));
        // Генератор банка настраивают для упражнения, а не для попытки: опции берутся из самого упражнения.
        var exercise = attempt.getExercise();
        return new AttemptGenerationContextData(
                attempt.getId(),
                attempt.getAttemptStatus(),
                attempt.getExerciseSnapshot().domainId(),
                exercise.getOptions(),
                attempt.getUser().getPreferred_language());
    }

    @Transactional(readOnly = true)
    public @NotNull Optional<ExerciseAttemptContextData> findAttemptContextByQuestionId(long questionId) {
        return exerciseAttemptRepository.findByQuestionIdFetchingUser(questionId)
                .map(attemptContextMapper::map);
    }

    @Transactional(readOnly = true)
    public @NotNull Optional<Integer> findQuestionStageIndex(long questionId) {
        return questionRepository.findStageIndex(questionId);
    }

    /** Владелец попытки; пусто, если попытки нет. */
    @Transactional(readOnly = true)
    public @NotNull Optional<AttemptOwnerData> findOwnerByAttemptId(long attemptId) {
        return exerciseAttemptRepository.findOwnerByAttemptId(attemptId)
                .map(attemptOwnerMapper::map);
    }

    /** Владелец попытки, в которой задан вопрос; пусто, если вопрос вне попытки. */
    @Transactional(readOnly = true)
    public @NotNull Optional<AttemptOwnerData> findOwnerByQuestionId(long questionId) {
        return exerciseAttemptRepository.findOwnerByQuestionId(questionId)
                .map(attemptOwnerMapper::map);
    }

    /** Попытка в объёме, который уезжает на фронт; пусто, если попытки нет. */
    @Transactional(readOnly = true)
    public @NotNull Optional<AttemptSummaryData> findSummary(long attemptId) {
        return exerciseAttemptRepository.findSummaryRow(attemptId)
                .map(this::toSummaryData);
    }

    /**
     * Попытка пользователя по упражнению в заданном статусе.
     */
    @Transactional(readOnly = true)
    public @NotNull Optional<AttemptSummaryData> findSummaryWithStatus(
            long exerciseId, long userId, @Nullable Long courseId, @NotNull AttemptStatus status) {
        var row = courseId != null
                ? exerciseAttemptRepository.findSummaryRowWithStatusByCourse(exerciseId, courseId, userId, status)
                : exerciseAttemptRepository.findSummaryRowWithStatus(exerciseId, userId, status);
        return row.map(this::toSummaryData);
    }

    /**
     * Завести попытку, закрыв незавершённые попытки того же пользователя по этому упражнению.
     */
    @Transactional
    public @NotNull AttemptSummaryData create(long exerciseId, long userId, @Nullable Long courseId,
                                              @Nullable String ltiLineitemUrl,
                                              @Nullable String ltiIssuer, @Nullable String ltiClientId) {
        if (courseId != null) {
            exerciseAttemptRepository.changeExistingAttemptsStatusByCourse(
                    exerciseId, courseId, userId, AttemptStatus.INCOMPLETE, AttemptStatus.COMPLETED_BY_SYSTEM);
        } else {
            exerciseAttemptRepository.changeExistingAttemptsStatus(
                    exerciseId, userId, AttemptStatus.INCOMPLETE, AttemptStatus.COMPLETED_BY_SYSTEM);
        }

        var attempt = new ExerciseAttemptEntity();
        var exercise = exerciseRepository.findById(exerciseId)
                .orElseThrow(() -> new NoSuchElementException("Exercise " + exerciseId + " not found"));
        attempt.setExercise(exercise);
        attempt.setExerciseSnapshot(attemptExerciseMapper.map(exercise));
        attempt.setUser(userRepository.getReferenceById(userId));
        attempt.setCourse(courseId == null ? null : courseRepository.getReferenceById(courseId));
        attempt.setAttemptStatus(AttemptStatus.INCOMPLETE);
        attempt.setQuestions(new ArrayList<>());
        attempt.setLtiLineitemUrl(ltiLineitemUrl);
        attempt.setLtiIssuer(ltiIssuer);
        attempt.setLtiClientId(ltiClientId);

        exerciseAttemptRepository.save(attempt);
        return new AttemptSummaryData(attempt.getId(), userId, exerciseId, courseId,
                AttemptStatus.INCOMPLETE, null, List.of());
    }

    /**
     * Отметить попытку завершённой пользователем.
     */
    @Transactional
    public boolean finishIfIncomplete(long attemptId) {
        var attempt = exerciseAttemptRepository.findById(attemptId)
                .orElseThrow(() -> new NoSuchElementException("Exercise attempt " + attemptId + " not found"));
        if (attempt.getAttemptStatus() != AttemptStatus.INCOMPLETE) {
            return false;
        }
        attempt.setAttemptStatus(AttemptStatus.COMPLETED_BY_USER);
        exerciseAttemptRepository.saveAndFlush(attempt);
        return true;
    }

    @Transactional(readOnly = true)
    public @NotNull Optional<GradePassbackTargetData> findGradePassbackTarget(long attemptId) {
        return exerciseAttemptRepository.findGradePassbackTargetRow(attemptId)
                .map(gradePassbackTargetMapper::map);
    }

    /** Итоговая оценка попытки; 0, если оценивать нечего. */
    @Transactional(readOnly = true)
    public double getFinalGrade(long attemptId) {
        return exerciseAttemptRepository.calculateFinalGrade(attemptId).orElse(0.0);
    }

    /** Вопросы попытки в строку не входят и приходят отдельным запросом. */
    private @NotNull AttemptSummaryData toSummaryData(@NotNull AttemptSummaryRow row) {
        return new AttemptSummaryData(
                row.getAttemptId(),
                row.getUserId(),
                row.getExerciseId(),
                row.getCourseId(),
                row.getStatus(),
                row.getStatus() == AttemptStatus.INCOMPLETE ? null : (float) getFinalGrade(row.getAttemptId()),
                exerciseAttemptRepository.findNonSupplementaryQuestionIds(row.getAttemptId()));
    }

    private static @NotNull AttemptQuestionInteractionData toInteractionData(@NotNull InteractionRow row) {
        var reasonings = row.getReasonings();
        var chosen = row.getChosenReasoning();
        var counted = new CountedKnowledgeData(row.getIsCorrect(), reasonings, chosen, row.getClarificationAnswered());
        return new AttemptQuestionInteractionData(
                row.getInteractionId(),
                row.getOrderNumber() == null ? 0 : row.getOrderNumber(),
                row.getInteractionType(),
                row.getInteractionsLeft(),
                row.getIsCorrect(),
                counted.getViolations().stream().map(ViolationData::getKnowledgeName).toList(),
                counted.getAppliedKnowledge(),
                row.getClarificationId() == null ? null : chosen != null && reasonings.stream()
                        .anyMatch(reasoning -> reasoning.getId() == chosen && reasoning.isCorrect()));
    }
}
