package org.vstu.compprehension.services;

import org.vstu.compprehension.data.exercise.ExerciseStageData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.businesslogic.strategies.StrategyDecision;
import org.vstu.compprehension.enums.AttemptStatus;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.data.exerciseattempt.AttemptGenerationContextData;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;
import org.vstu.compprehension.data.exerciseattempt.AttemptOwnerData;
import org.vstu.compprehension.data.exerciseattempt.AttemptSummaryData;
import org.vstu.compprehension.data.question.ExerciseAttemptContextData;
import org.vstu.compprehension.data.question.QuestionAttemptContextData;
import org.vstu.compprehension.data.outbox.AttemptFinishedEvent;
import org.vstu.compprehension.repositories.data.ExerciseAttemptDataRepository;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

@Service
class ExerciseAttemptDataServiceImpl implements ExerciseAttemptDataService {
    private final LtiContextProvider ltiContextProvider;
    private final OutboxDataService outboxDataService;
    private final ExerciseAttemptDataRepository exerciseAttemptDataRepository;

    public ExerciseAttemptDataServiceImpl(LtiContextProvider ltiContextProvider,
                                          OutboxDataService outboxDataService,
                                          ExerciseAttemptDataRepository exerciseAttemptDataRepository) {
        this.ltiContextProvider = ltiContextProvider;
        this.outboxDataService = outboxDataService;
        this.exerciseAttemptDataRepository = exerciseAttemptDataRepository;
    }

    @Transactional(readOnly = true)
    public @NotNull ExerciseAttemptWithQuestionsData getAttemptWithQuestions(long attemptId) {
        return exerciseAttemptDataRepository.getAttemptWithQuestions(attemptId);
    }

    @Transactional(readOnly = true)
    public @NotNull AttemptGenerationContextData getGenerationContext(long attemptId) {
        return exerciseAttemptDataRepository.getGenerationContext(attemptId);
    }

    @Transactional(readOnly = true)
    public Optional<QuestionAttemptContextData> findQuestionContext(long questionId) {
        return exerciseAttemptDataRepository.findAttemptContextByQuestionId(questionId)
                .map(attempt -> new QuestionAttemptContextData(attempt, resolveQuestionStage(attempt, questionId)));
    }

    private @NotNull ExerciseStageData resolveQuestionStage(@NotNull ExerciseAttemptContextData attempt, long questionId) {
        int stageIndex = exerciseAttemptDataRepository.findQuestionStageIndex(questionId)
                .orElseThrow(() -> new IllegalStateException(
                        "Question " + questionId + " of attempt " + attempt.attemptId() + " is not asked for a stage"));
        return attempt.stages().get(stageIndex);
    }

    @Transactional(readOnly = true)
    public Language findUserLanguageForQuestion(long questionId) {
        return exerciseAttemptDataRepository.findAttemptContextByQuestionId(questionId)
                .map(ExerciseAttemptContextData::userLanguage)
                .orElse(Language.RUSSIAN);
    }

    @Transactional(readOnly = true)
    public @Nullable Float findGradeByQuestionId(long questionId) {
        return exerciseAttemptDataRepository.findGradeByQuestionId(questionId);
    }

    @Transactional(readOnly = true)
    public Optional<Long> findAttemptIdOfQuestion(long questionId) {
        return exerciseAttemptDataRepository.findAttemptContextByQuestionId(questionId)
                .map(ExerciseAttemptContextData::attemptId);
    }

    @Transactional(readOnly = true)
    public Optional<AttemptOwnerData> findOwnerByAttemptId(long attemptId) {
        return exerciseAttemptDataRepository.findOwnerByAttemptId(attemptId);
    }

    @Transactional(readOnly = true)
    public Optional<AttemptOwnerData> findOwnerByQuestionId(long questionId) {
        return exerciseAttemptDataRepository.findOwnerByQuestionId(questionId);
    }

    @Transactional(readOnly = true)
    public Optional<AttemptSummaryData> findSummary(long attemptId) {
        return exerciseAttemptDataRepository.findSummary(attemptId);
    }

    @Transactional(readOnly = true)
    public Optional<AttemptSummaryData> findIncompleteAttempt(long exerciseId, long userId,
                                                              @Nullable Long courseId) {
        return exerciseAttemptDataRepository.findSummaryWithStatus(
                exerciseId, userId, courseId, AttemptStatus.INCOMPLETE);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public @NotNull AttemptSummaryData createNewAttempt(long exerciseId, long userId,
                                                        @Nullable Long courseId) {
        var lti = ltiContextProvider.getCurrentLtiContext().orElse(null);
        return exerciseAttemptDataRepository.create(
                exerciseId, userId, courseId,
                lti == null ? null : lti.lineitemUrl(),
                lti == null ? null : lti.issuer(),
                lti == null ? null : lti.clientId());
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void saveProgress(long attemptId, @NotNull StrategyDecision result,
                             @NotNull Map<Integer, Float> passedStageGrades) {
        boolean finished = result.decision() == Decision.FINISH;
        boolean saved = exerciseAttemptDataRepository.saveProgress(attemptId, result.grade(), passedStageGrades, finished);
        if (saved && finished) {
            outboxDataService.publish(new AttemptFinishedEvent(attemptId, result.grade(), Instant.now()));
        }
    }
}
