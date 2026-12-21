package org.vstu.compprehension.services;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.authorization.TestUserService;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.businesslogic.domains.Domain;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.domains.Judgement;
import org.vstu.compprehension.businesslogic.domains.Reasoning;
import org.vstu.compprehension.businesslogic.domains.ReasoningInquiry;
import org.vstu.compprehension.data.question.AnswerObjectData;
import org.vstu.compprehension.data.question.Assumption;
import org.vstu.compprehension.data.question.BackendFactData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.data.questionoptions.MultiChoiceOptionsData;
import org.vstu.compprehension.enums.QuestionType;
import org.vstu.compprehension.frontend.ExerciseAttemptFrontendService;
import org.vstu.compprehension.frontend.dto.AnswerDto;
import org.vstu.compprehension.frontend.dto.InteractionDto;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto;
import org.vstu.compprehension.frontend.dto.feedback.ClarificationAnswerDto;
import org.vstu.compprehension.frontend.dto.feedback.FeedbackDto;
import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;
import org.vstu.compprehension.infrastructure.TestData;
import org.vstu.compprehension.repositories.data.QuestionDataRepository;
import org.vstu.compprehension.businesslogic.strategies.StrategyDecision;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.strategies.StaticStrategy;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Transactional
class QuestionStateFactsTest extends AbstractIntegrationTest {

    private static final int OPTION_ID = 0;
    private static final List<BackendFactData> FIRST_STATE = List.of(new BackendFactData("act_1", "executesId", "1"));
    private static final List<BackendFactData> SECOND_STATE = List.of(new BackendFactData("act_2", "executesId", "2"));

    @Autowired private QuestionDataService questionService;
    @Autowired private QuestionDataRepository questionRepository;
    @Autowired private ExerciseAttemptFrontendService attemptService;
    @MockitoSpyBean private DomainFactory domainFactory;
    @MockitoSpyBean private StaticStrategy strategy;
    @PersistenceContext private EntityManager entityManager;

    @AfterEach
    void resetCurrentUser() {
        TestUserService.reset();
    }

    /** У нового вопроса можно сохранить исходное состояние решения. */
    @Test
    void newQuestionKeepsInitialState() {
        // Arrange.
        var question = singleOptionQuestion(FIRST_STATE);

        // Act.
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertEquals(FIRST_STATE, reloaded.getStateFacts());
    }

    /** Сохранение существующего вопроса записывает изменённое состояние решения. */
    @Test
    void savingExistingQuestionReplacesStoredState() {
        // Arrange.
        var stored = singleOptionQuestion(List.of(new BackendFactData("act_1", "executesId", "1")));
        var question = questionService.getQuestion(stored.getId());
        question.getStateFacts().getFirst().setObject("2");

        // Act.
        var saved = questionService.saveQuestion(question, null, null);
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertEquals(List.of(new BackendFactData("act_1", "executesId", "2")), reloaded.getStateFacts());
        assertEquals(saved.getStateFacts(), reloaded.getStateFacts());
    }

    /** Стратегия читает новое состояние верного ответа в той же транзакции, в которой он записан. */
    @Test
    void strategyReadsStateOfCorrectAnswerInSameTransaction() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = attemptService.createExerciseAttempt(
                TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = questionRepository.save(newQuestion(null), null, attempt.getAttemptId(), 0);
        var grade = 0.75f;
        questionService.getQuestion(question.getId());
        doAnswer(call -> {
            assertEquals(FIRST_STATE, questionService.getQuestion(question.getId()).getStateFacts());
            return new StrategyDecision(grade, Decision.CONTINUE);
        }).when(strategy).evaluate(any(), anyBoolean());

        // Act.
        var feedback = submitAnswer(question, List.of(), FIRST_STATE);
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(grade, attemptService.getExerciseAttempt(attempt.getAttemptId()).getGrade());
        assertEquals(FIRST_STATE, reloaded.getStateFacts());
    }

    /** Следующий верный ответ заменяет состояние решения своим. */
    @Test
    void nextCorrectAnswerReplacesState() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var question = singleOptionQuestion(FIRST_STATE);

        // Act.
        var feedback = submitAnswer(question, List.of(), SECOND_STATE);
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(SECOND_STATE, reloaded.getStateFacts());
    }

    /** Если студент пришёл к верному ответу по ошибочной причине, уточнение сохраняет трассу засчитанного шага. */
    @Test
    void clarifyingMisconceptionBehindCorrectAnswerKeepsAcceptedState() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var question = singleOptionQuestion(FIRST_STATE);
        var correct = new Reasoning(0, List.of(new Assumption("rule", true)), "По правилу",
                Explanation.empty(Explanation.Type.HINT), List.of(), List.of("rule"));
        var mistaken = new Reasoning(1, List.of(new Assumption("guess", false)), "По догадке",
                new Explanation(Explanation.Type.ERROR, "Совпадение"), List.of(), List.of());
        var inquiry = new ReasoningInquiry("Почему?", Explanation.empty(Explanation.Type.ERROR));
        var asked = assertInstanceOf(AnswerResultDto.AwaitingClarification.class,
                submitAnswer(question, new Judgement.Reasoned(List.of(correct, mistaken), inquiry, 1, SECOND_STATE)));

        // Act.
        attemptService.answerClarification(new ClarificationAnswerDto(question.getId(), asked.clarification().interactionId(), mistaken.id()));
        entityManager.clear();

        // Assert.
        assertEquals(SECOND_STATE, questionService.getQuestion(question.getId()).getStateFacts());
    }

    /** Неверный ответ не меняет состояние решения. */
    @Test
    void wrongAnswerKeepsState() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var question = singleOptionQuestion(FIRST_STATE);

        // Act.
        var feedback = submitAnswer(question, List.of(ViolationData.builder().knowledgeName("some_law").build()), null);
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals(FIRST_STATE, reloaded.getStateFacts());
    }

    /** Верный ответ без состояния сбрасывает прежнее: оно относится к другим ответам. */
    @Test
    void correctAnswerWithoutStateClearsState() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var question = singleOptionQuestion(FIRST_STATE);

        // Act.
        var feedback = submitAnswer(question, List.of(), null);
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertTrue(feedback.isCorrect());
        assertNull(reloaded.getStateFacts());
    }

    private @NotNull FeedbackDto submitAnswer(@NotNull QuestionData question, @NotNull List<ViolationData> violations,
                                              @Nullable List<BackendFactData> stateFacts) {
        var result = new Judgement.Verdict(violations.isEmpty(), new Explanation(Explanation.Type.ERROR, "Неверный ответ"),
                violations, List.of(), 1, stateFacts);
        return assertInstanceOf(AnswerResultDto.Evaluated.class, submitAnswer(question, result)).feedback();
    }

    private @NotNull AnswerResultDto submitAnswer(@NotNull QuestionData question, @NotNull Judgement result) {
        var domain = mock(Domain.class);
        when(domain.resolveTags(List.of())).thenReturn(List.of());
        when(domain.judgeAnswer(any(), any(), any(), any())).thenReturn(result);
        doReturn(domain).when(domainFactory).getDomain(TestData.Exercises.DOMAIN_ID);

        var answer = new AnswerDto((long) OPTION_ID, (long) MultiChoiceOptionsData.SWITCH_ON, true, null);
        return attemptService.addQuestionAnswer(new InteractionDto(question.getId(), new AnswerDto[]{answer}));
    }

    private @NotNull QuestionData singleOptionQuestion(@NotNull List<BackendFactData> stateFacts) {
        return questionService.saveQuestion(newQuestion(stateFacts), null, null);
    }

    private @NotNull QuestionData newQuestion(@Nullable List<BackendFactData> stateFacts) {
        var option = AnswerObjectData.builder()
                .answerId(OPTION_ID)
                .hyperText("the only option")
                .domainInfo("")
                .build();
        var content = QuestionContentData.builder()
                .domainId(TestData.Exercises.DOMAIN_ID)
                .questionType(QuestionType.MULTI_CHOICE)
                .questionText("Pick it")
                .questionDomainType("StateFactsTest")
                .options(new MultiChoiceOptionsData())
                .answerObjects(List.of(option))
                .build();
        return QuestionData.builder().content(content).stateFacts(stateFacts).build();
    }
}
