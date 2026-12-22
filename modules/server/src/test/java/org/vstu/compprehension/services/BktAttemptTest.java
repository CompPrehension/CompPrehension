package org.vstu.compprehension.services;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.authorization.TestUserService;
import org.vstu.compprehension.bkt.grpc.SkillState;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategyFactory;
import org.vstu.compprehension.data.exercise.ExerciseStageData;
import org.vstu.compprehension.data.question.HypothesisClarificationData;
import org.vstu.compprehension.data.question.InteractionReasoningData;
import org.vstu.compprehension.data.question.NewInteractionAnswerData;
import org.vstu.compprehension.data.question.NewInteractionData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.SubmittedAnswerData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.entities.ExerciseEntity;
import org.vstu.compprehension.enums.AttemptStatus;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.enums.InteractionType;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.enums.RoleInExercise;
import org.vstu.compprehension.frontend.ExerciseAttemptFrontendService;
import org.vstu.compprehension.frontend.dto.AnswerDto;
import org.vstu.compprehension.frontend.dto.ExerciseSkillDto;
import org.vstu.compprehension.frontend.dto.InteractionDto;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto.AwaitingClarification;
import org.vstu.compprehension.frontend.dto.feedback.ClarificationAnswerDto;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto.Evaluated;
import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;
import org.vstu.compprehension.infrastructure.TestData;
import org.vstu.compprehension.repositories.data.QuestionDataRepository;
import org.vstu.compprehension.service.BktService;
import org.vstu.compprehension.strategies.BktStrategy;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;
import static org.vstu.compprehension.infrastructure.TestData.TypeEvaluationBank.*;
import static org.vstu.compprehension.infrastructure.TestData.Users.GLOBAL_STUDENT_ID;

@Transactional
class BktAttemptTest extends AbstractIntegrationTest {
    @Autowired private ExerciseAttemptFrontendService service;
    @Autowired private AttemptStageService stages;
    @Autowired private QuestionDataService questions;
    @Autowired private QuestionDataRepository repository;
    @Autowired private DomainFactory domains;
    @MockitoSpyBean private AbstractStrategyFactory strategies;
    @PersistenceContext private EntityManager entityManager;

    @AfterEach
    void resetCurrentUser() {
        TestUserService.reset();
    }

    /** Частичные решения сверх плана первого этапа не приносят баллы за второй. */
    @ParameterizedTest
    @ValueSource(strings = {"Accuracy", "BktStrategy"})
    void partialAnswersCannotEarnCreditForAnotherStage(@NotNull String gradingStrategyId) {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, gradingStrategyId, List.of(bktStage(1), bktStage(1)));
        setNumericSkillState(bkt, "mastered", 1);
        var length = new AnswerDto(LEN_SLOT, INT_TYPE, true, null);
        for (int i = 0; i < 6; i++) {
            long question = addProduct(attempt, 0);
            service.addQuestionAnswer(new InteractionDto(question, new AnswerDto[]{length}));
        }

        // Act.
        var first = solveProduct(addProduct(attempt, 0));
        long second = addProduct(attempt, 1);
        service.generateNextCorrectAnswer(second);
        var finished = service.generateNextCorrectAnswer(second);

        // Assert.
        assertEquals(0.5f, first.attemptGrade(), 0.0001f);
        assertEquals(Decision.FINISH, finished.feedback().getStrategyDecision());
        assertEquals(0.5f, finished.attemptGrade(), 0.0001f);
    }

    /** При оценке по правильности досрочный переход убирает оставшиеся вопросы из плана без бонуса BKT. */
    @Test
    void earlyCompletionWithAccuracyUsesOnlyAssignedQuestions() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "Accuracy", List.of(bktStage(3)));
        setNumericSkillState(bkt, "mastered", 0.8);

        // Act.
        var result = solveProduct(addProduct(attempt, 0));

        // Assert.
        assertEquals(Decision.FINISH, result.feedback().getStrategyDecision());
        assertEquals(0.5f, result.attemptGrade(), 0.0001f);
    }

    /** На статическом этапе BKT учитывает даже нулевой прогноз, а без прогноза сохраняет балл за верные шаги. */
    @ParameterizedTest
    @CsvSource({", 0.25", "0, 0", "0.5, 0.125"})
    void staticQuestionsContributeToBktGrade(@Nullable Double prediction, float expectedGrade) {
        // Arrange.
        var bkt = mock(BktService.class);
        var warmup = ExerciseStageData.builder().strategyId("StaticStrategy").numberOfQuestions(1)
                .skills(List.of(new ExerciseSkillDto("numeric_result_type", RoleInExercise.TARGETED))).build();
        var attempt = startAttempt(bkt, "BktStrategy", List.of(warmup, bktStage(1)));
        if (prediction == null) {
            when(bkt.getSkillStates("type_eval_dt", GLOBAL_STUDENT_ID, List.of("numeric_result_type")))
                    .thenReturn(List.of());
        } else {
            setNumericSkillState(bkt, "unmastered", prediction);
        }

        // Act.
        var result = solveProduct(addProduct(attempt, 0));

        // Assert.
        assertEquals(expectedGrade, result.attemptGrade(), 0.0001f);
        assertEquals(Decision.CONTINUE, result.feedback().getStrategyDecision());
        verify(bkt, times(2)).updateBktRoster(eq("type_eval_dt"), eq(GLOBAL_STUDENT_ID), eq(true), anyList());
    }

    /** Уточнение после перехода к другому вопросу передаёт модели навык выбранной ошибки ровно один раз. */
    @Test
    void delayedReasonObservesOriginalAnswerOnce() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(2)));
        var answer = prepareMisreadLengthClarification(addProduct(attempt, 0));
        verify(bkt, never()).updateBktRoster(anyString(), anyLong(), anyBoolean(), anyList());
        long next = addProduct(attempt, 0);
        service.addQuestionAnswer(new InteractionDto(next, new AnswerDto[]{new AnswerDto(LEN_SLOT, INT_TYPE, true, null)}));

        // Act.
        var feedback = service.answerClarification(answer);
        entityManager.clear();
        var retry = service.answerClarification(answer);

        // Assert.
        assertEquals(feedback, retry);
        verify(bkt).updateBktRoster("type_eval_dt", GLOBAL_STUDENT_ID, false, List.of("operand_identification"));
        verify(bkt).updateBktRoster(eq("type_eval_dt"), eq(GLOBAL_STUDENT_ID), eq(true),
                argThat(skills -> Set.copyOf(skills).equals(Set.of("length_applicability", "operand_identification"))));
    }

    /** Пропуски не отнимают баллы, а новое состояние навыка не открывает пройденный досрочно этап. */
    @Test
    void skippedQuestionsDoNotReduceBonusOrReopenPassedStage() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(2), bktStage(1)));
        setNumericSkillState(bkt, "mastered", 1);
        addProduct(attempt, 0);
        addProduct(attempt, 0);

        // Act.
        var first = solveProduct(addProduct(attempt, 0));
        setNumericSkillState(bkt, "unmastered", 0);
        entityManager.clear();
        var next = stages.findCurrentStage(attempt);
        var last = solveProduct(addProduct(attempt, next.getIndex()));

        // Assert.
        assertEquals(1, next.getIndex());
        assertEquals(0.5f, first.attemptGrade(), 0.0001f);
        assertEquals(1f / 3, last.attemptGrade(), 0.0001f);
        assertEquals(Decision.FINISH, last.feedback().getStrategyDecision());
    }

    /** Изменение навыка между ответом и выдачей вопроса не завершает этап задним числом. */
    @Test
    void masteryBetweenQuestionsDoesNotSkipAnUnfinishedStage() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(2), bktStage(1)));
        setNumericSkillState(bkt, "unmastered", 0.5);
        solveProduct(addProduct(attempt, 0));
        setNumericSkillState(bkt, "mastered", 1);

        // Act.
        var next = stages.findCurrentStage(attempt);

        // Assert.
        assertEquals(0, next.getIndex());
        solveProduct(addProduct(attempt, next.getIndex()));
        assertEquals(1, stages.findCurrentStage(attempt).getIndex());
        assertEquals(Decision.FINISH, solveProduct(addProduct(attempt, 1)).feedback().getStrategyDecision());
    }

    /** Освоение навыка на промежуточном шаге не даёт бонуса, а начатый вопрос не засчитывается дважды. */
    @Test
    void earlyCompletionBonusOnlyCoversQuestionsWithoutAnswers() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(4)));
        setNumericSkillState(bkt, "unmastered", 0.5);
        solveProduct(addProduct(attempt, 0));
        long second = addProduct(attempt, 0);
        setNumericSkillState(bkt, "mastered", 1);
        var length = new AnswerDto(LEN_SLOT, INT_TYPE, true, null);

        // Act.
        var partial = assertInstanceOf(Evaluated.class,
                service.addQuestionAnswer(new InteractionDto(second, new AnswerDto[]{length})));
        var finished = solveProduct(addProduct(attempt, 0));

        // Assert.
        assertEquals(Decision.CONTINUE, partial.feedback().getStrategyDecision());
        assertEquals((0.5f + 0.25f) / 4, partial.attemptGrade(), 0.0001f);
        assertEquals(Decision.FINISH, finished.feedback().getStrategyDecision());
        assertEquals((0.5f + 0.25f + 0.5f + 1f) / 4, finished.attemptGrade(), 0.0001f);
    }

    /** Позднее объяснение ошибки меняет оценку попытки, сохраняя переход на следующий этап. */
    @Test
    void lateClarificationChangesGradeWithoutReopeningPassedStage() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(2), bktStage(1)));
        setNumericSkillState(bkt, "mastered", 1);
        var answer = prepareMisreadLengthClarification(addProduct(attempt, 0));
        var firstStage = solveProduct(addProduct(attempt, 0));
        long next = addProduct(attempt, stages.findCurrentStage(attempt).getIndex());
        setNumericSkillState(bkt, "unmastered", 0);
        var length = new AnswerDto(LEN_SLOT, INT_TYPE, true, null);
        service.addQuestionAnswer(new InteractionDto(next, new AnswerDto[]{length}));
        entityManager.clear();

        // Act.
        var afterClarification = service.answerClarification(answer);

        // Assert.
        verify(bkt).updateBktRoster("type_eval_dt", GLOBAL_STUDENT_ID, false, List.of("operand_identification"));
        assertEquals(0.5f, firstStage.attemptGrade(), 0.0001f);
        assertEquals(0f, afterClarification.attemptGrade(), 0.0001f);
        assertEquals(1, stages.findCurrentStage(attempt).getIndex());
    }

    /** Перед фиксацией балла последнего этапа учитывается ошибка, оставшаяся без уточнения. */
    @Test
    void finalStageIncludesUnansweredClarificationsBeforeSavingGrade() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(2)));
        setNumericSkillState(bkt, "mastered", 1);
        prepareMisreadLengthClarification(addProduct(attempt, 0));

        // Act.
        var finished = solveProduct(addProduct(attempt, 0));
        entityManager.clear();

        // Assert.
        assertEquals(Decision.FINISH, finished.feedback().getStrategyDecision());
        assertEquals(0.25f, finished.attemptGrade(), 0.0001f);
        assertEquals(finished.attemptGrade(), service.getExerciseAttempt(attempt).getGrade());
    }

    /** Неуточнённая ошибка может отменить досрочное завершение, пока не выполнен весь план этапа. */
    @ParameterizedTest
    @CsvSource({"3, CONTINUE", "1, FINISH"})
    void unansweredErrorCanCancelEarlyCompletionOnlyBeforeQuestionLimit(int planned, @NotNull Decision expected) {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(planned)));
        long first = addProduct(attempt, 0);
        var length = new AnswerDto(LEN_SLOT, INT_TYPE, true, null);
        service.addQuestionAnswer(new InteractionDto(first, new AnswerDto[]{length}));

        // В обеих гипотезах нарушен один навык, поэтому модель узнает об ошибке даже без уточнения.
        var violations = List.of(ViolationData.builder().knowledgeName("numeric_result_type").build());
        var reasonings = List.of(
                new InteractionReasoningData(1, List.of(), true, false, "Тип левого операнда", violations, List.of()),
                new InteractionReasoningData(2, List.of(), true, false, "Тип правого операнда", violations, List.of()));
        var clarification = new HypothesisClarificationData("Почему?", "Произведение определено.", List.of(
                new HypothesisClarificationData.Option(1, "Левый операнд целый."),
                new HypothesisClarificationData.Option(2, "Правый операнд целый.")));
        var product = new SubmittedAnswerData.Pair((int) MUL_SLOT, (int) ERROR_TYPE, null);
        questions.recordInteraction(new NewInteractionData(first, InteractionType.SEND_RESPONSE,
                List.of(new NewInteractionAnswerData(null, product)), false, reasonings, clarification, 1));
        setNumericSkillState(bkt, "mastered", 1);
        doAnswer(call -> {
            setNumericSkillState(bkt, "unmastered", 0.5);
            return null;
        }).when(bkt).updateBktRoster("type_eval_dt", GLOBAL_STUDENT_ID, false, List.of("numeric_result_type"));

        // Act.
        var result = solveProduct(addProduct(attempt, 0));
        entityManager.clear();

        // Assert.
        assertEquals(expected, result.feedback().getStrategyDecision());
        assertEquals((0.25f + 0.5f) * 0.5f / planned, result.attemptGrade(), 0.0001f);
        var skipped = questions.getQuestion(first).getInteractions().getLast();
        assertEquals(expected, skipped.getFeedback().getStrategyDecision());
        assertEquals(result.attemptGrade(), service.getExerciseAttempt(attempt).getGrade());
        assertFalse(skipped.getClarification().isAnswered());
        assertNull(skipped.getClarification().chosenReasoning());
        if (expected == Decision.CONTINUE) {
            assertEquals(AttemptStatus.INCOMPLETE, service.getExerciseAttempt(attempt).getStatus());
            assertEquals(0, finishedEvents(attempt));
            var next = stages.findCurrentStage(attempt);
            assertTrue(next.getAttempt().completedStages().isEmpty());
            setNumericSkillState(bkt, "mastered", 1);
            var third = solveProduct(addProduct(attempt, next.getIndex()));
            assertEquals(Decision.FINISH, third.feedback().getStrategyDecision());
            assertEquals((0.25f + 0.5f + 0.5f) / planned, third.attemptGrade(), 0.0001f);
        }
        assertEquals(1, finishedEvents(attempt));
        verify(bkt).updateBktRoster("type_eval_dt", GLOBAL_STUDENT_ID, false, List.of("numeric_result_type"));
    }

    /** Подсказки не повышают оценку и не обучают модель на ответах системы. */
    @Test
    void hintsDoNotCountAsStudentAnswers() {
        // Arrange.
        var bkt = mock(BktService.class);
        var attempt = startAttempt(bkt, "BktStrategy", List.of(bktStage(1)));
        setNumericSkillState(bkt, "unmastered", 0.5);
        long question = addProduct(attempt, 0);

        // Act.
        service.generateNextCorrectAnswer(question);
        var finished = service.generateNextCorrectAnswer(question);

        // Assert.
        assertEquals(Decision.FINISH, finished.feedback().getStrategyDecision());
        assertEquals(0f, finished.attemptGrade());
        verify(bkt, never()).updateBktRoster(anyString(), anyLong(), anyBoolean(), anyList());
    }

    private long finishedEvents(long attemptId) {
        return ((Number) entityManager.createNativeQuery("""
                        select count(*) from outbox_event
                        where event_type = 'ATTEMPT_FINISHED' and payload->>'$.attemptId' = :attemptId
                        """).setParameter("attemptId", attemptId).getSingleResult()).longValue();
    }

    private static void setNumericSkillState(@NotNull BktService bkt, @NotNull String mastery, double prediction) {
        var state = SkillState.newBuilder().setSkill("numeric_result_type").setState(mastery)
                .setCorrectPrediction(prediction).build();
        when(bkt.getSkillStates("type_eval_dt", GLOBAL_STUDENT_ID, List.of("numeric_result_type")))
                .thenReturn(List.of(state));
    }

    private @NotNull ClarificationAnswerDto prepareMisreadLengthClarification(long questionId) {
        var submitted = new AnswerDto(LEN_SLOT, ERROR_TYPE, true, null);
        var pending = assertInstanceOf(AwaitingClarification.class,
                service.addQuestionAnswer(new InteractionDto(questionId, new AnswerDto[]{submitted}))).clarification();
        int misread = questions.getQuestion(questionId).getInteractions().getLast().getReasonings().stream()
                .filter(reason -> reason.getAssumptions().getFirst().hypothesis().equals("name_confused"))
                .findFirst().orElseThrow().getId();
        return new ClarificationAnswerDto(questionId, pending.interactionId(), misread);
    }

    private long startAttempt(@NotNull BktService bkt, @NotNull String gradingStrategyId,
                              @NotNull List<ExerciseStageData> plan) {
        TestUserService.actAs(GLOBAL_STUDENT_ID);
        var strategy = new BktStrategy(bkt, domains);
        doReturn(strategy).when(strategies).getLearningStrategy("BktStrategy");
        doReturn(strategy).when(strategies).getGradingStrategy("BktStrategy");
        var exercise = entityManager.find(ExerciseEntity.class, TestData.Exercises.TYPE_EVALUATION_ID);
        exercise.getOptions().setGradingStrategyId(gradingStrategyId);
        exercise.setStages(plan);
        entityManager.flush();
        return service.createExerciseAttempt(exercise.getId(), GLOBAL_STUDENT_ID, null).getAttemptId();
    }

    private static @NotNull ExerciseStageData bktStage(int count) {
        return ExerciseStageData.builder().strategyId("BktStrategy").numberOfQuestions(count)
                .skills(List.of(new ExerciseSkillDto("numeric_result_type", RoleInExercise.TARGETED))).build();
    }

    private long addProduct(long attempt, int stage) {
        var question = service.generateQuestionByMetadata(GRADE_COUNT_METADATA_ID, Language.RUSSIAN);
        var content = questions.getQuestion(question.getQuestionId()).getContent();
        return repository.save(QuestionData.of(content), null, attempt, stage).getId();
    }

    private @NotNull Evaluated solveProduct(long id) {
        var length = new AnswerDto(LEN_SLOT, INT_TYPE, true, null);
        var product = new AnswerDto(MUL_SLOT, INT_TYPE, true, null);
        service.addQuestionAnswer(new InteractionDto(id, new AnswerDto[]{length}));
        return assertInstanceOf(Evaluated.class, service.addQuestionAnswer(new InteractionDto(id,
                new AnswerDto[]{length, product})));
    }
}
