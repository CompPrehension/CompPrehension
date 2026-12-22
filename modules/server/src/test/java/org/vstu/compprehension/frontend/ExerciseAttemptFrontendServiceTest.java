package org.vstu.compprehension.frontend;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.vstu.compprehension.data.exercise.reaction.AnswerReactionSettings;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.authorization.TestUserService;
import org.vstu.compprehension.businesslogic.QuestionRequest;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.storage.QuestionBank;
import org.vstu.compprehension.data.exercise.ExerciseStageData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionInteractionData;
import org.vstu.compprehension.services.ExerciseAttemptDataService;
import org.vstu.compprehension.services.QuestionDataService;
import org.vstu.compprehension.data.questionoptions.MultiChoiceOptionsData;
import org.vstu.compprehension.entities.ExerciseEntity;
import org.vstu.compprehension.enums.AttemptStatus;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.frontend.dto.AnswerDto;
import org.vstu.compprehension.frontend.dto.InteractionDto;
import org.vstu.compprehension.frontend.dto.SupplementaryQuestionDto;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto.AwaitingClarification;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto.Evaluated;
import org.vstu.compprehension.frontend.dto.feedback.QuestionFeedbackDto;
import org.vstu.compprehension.frontend.dto.feedback.ClarificationAnswerDto;
import org.vstu.compprehension.frontend.dto.feedback.ClarificationDto;
import org.vstu.compprehension.data.question.Assumption;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.repositories.data.ExerciseAttemptDataRepository;
import org.vstu.compprehension.repositories.data.ExerciseDataRepository;
import org.vstu.compprehension.repositories.data.QuestionDataRepository;
import org.vstu.compprehension.data.question.InteractionReasoningData;
import org.vstu.compprehension.frontend.dto.feedback.FeedbackDto;
import org.vstu.compprehension.frontend.dto.question.MatchingQuestionDto;
import org.vstu.compprehension.frontend.dto.question.QuestionDto;
import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;
import org.vstu.compprehension.infrastructure.TestData.ExpressionBank.BankQuestion;
import org.vstu.compprehension.infrastructure.TestData;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional
class ExerciseAttemptFrontendServiceTest extends AbstractIntegrationTest {

    private static final String ORDER = "ORDER";
    private static final String MULTI_CHOICE = "MULTI_CHOICE";
    private static final float GRADE_DELTA = 0.0001f;

    @Autowired private ExerciseAttemptFrontendService service;
    @Autowired private AuthFrontendService authService;
    @Autowired private ExerciseAttemptDataService attemptDataService;
    @Autowired private QuestionDataService questionDataService;
    @Autowired private ExerciseAttemptDataRepository attemptRepository;
    @Autowired private QuestionDataRepository questionRepository;
    @PersistenceContext private EntityManager entityManager;

    @AfterEach
    void resetCurrentUser() {
        TestUserService.reset();
    }

    // ---- попытки ----

    /** Новая попытка вне курса. */
    @Test
    void createExerciseAttemptStartsIncompleteWithoutQuestions() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);

        // Act.
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Assert.
        assertNotNull(attempt.getAttemptId());
        assertEquals(TestData.Users.GLOBAL_STUDENT_ID, attempt.getUserId());
        assertEquals(TestData.Exercises.EXPRESSION_DT_ID, attempt.getExerciseId());
        assertNull(attempt.getCourseId());
        assertEquals(AttemptStatus.INCOMPLETE, attempt.getStatus());
        assertEquals(0, attempt.getQuestionIds().length);
    }

    /** Новая попытка внутри курса. */
    @Test
    void createExerciseAttemptInsideCourseKeepsCourse() {
        // Arrange.
        TestUserService.actAs(TestData.Users.MAIN_COURSE_STUDENT_ID);

        // Act.
        var attempt = service.createExerciseAttempt(TestData.Exercises.MAIN_COURSE_ID, TestData.Users.MAIN_COURSE_STUDENT_ID, TestData.Courses.MAIN_ID);

        // Assert.
        assertEquals(TestData.Courses.MAIN_ID, attempt.getCourseId());
        assertEquals(TestData.Exercises.MAIN_COURSE_ID, attempt.getExerciseId());
    }

    /** Чтение попытки по id. */
    @Test
    void getExerciseAttemptReturnsCreatedAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var created = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Act.
        var loaded = service.getExerciseAttempt(created.getAttemptId());

        // Assert.
        assertNotNull(loaded);
        assertEquals(created.getAttemptId(), loaded.getAttemptId());
        assertEquals(created.getUserId(), loaded.getUserId());
        assertEquals(created.getExerciseId(), loaded.getExerciseId());
        assertEquals(AttemptStatus.INCOMPLETE, loaded.getStatus());
    }

    /** Несуществующая попытка. */
    @Test
    void getExerciseAttemptReturnsNullForUnknownId() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);

        // Act.
        var loaded = service.getExerciseAttempt(Long.MIN_VALUE);

        // Assert.
        assertNull(loaded);
    }

    /** Незавершённой попытки ещё нет. */
    @Test
    void getExistingExerciseAttemptReturnsNullWhenNothingStarted() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);

        // Act.
        var existing = service.getExistingExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Assert.
        assertNull(existing);
    }

    /** Поиск своей незавершённой попытки. */
    @Test
    void getExistingExerciseAttemptFindsIncompleteAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var created = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Act.
        var existing = service.getExistingExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Assert.
        assertNotNull(existing);
        assertEquals(created.getAttemptId(), existing.getAttemptId());
    }

    /** Чужая попытка не находится. */
    @Test
    void getExistingExerciseAttemptIgnoresOtherUsersAttempts() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Act.
        var existing = service.getExistingExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.WITHOUT_ROLES_ID, null);

        // Assert.
        assertNull(existing);
    }

    /** Отладочная попытка: вопросы всех стадий созданы, но не решены. */
    @Test
    void createSolvedExerciseAttemptGeneratesAllStageQuestions() {
        // Arrange.
        setExpressionStages(2, 1);
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);

        // Act.
        var attempt = service.createSolvedExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID, null);

        // Assert.
        assertEquals(AttemptStatus.INCOMPLETE, attempt.getStatus());
        var questions = attemptDataService.getAttemptWithQuestions(attempt.getAttemptId()).questions();
        assertEquals(List.of(0, 0, 1), questions.stream().map(AttemptQuestionData::stageIndex).toList());
        assertTrue(questions.stream().allMatch(question -> question.interactions().isEmpty()));
        assertEquals(3, Arrays.stream(attempt.getQuestionIds()).map(id -> service.getQuestion(id).getQuestionMetadataId()).distinct().count());
    }

    /** Отладочная попытка получает последний подходящий вопрос, а банк — заявку на пополнение. */
    @Test
    void debugAttemptWithLastAvailableQuestionTriggersBankReplenishment(@Autowired @NotNull ExerciseDataRepository exercises,
                                                                      @Autowired @NotNull JdbcTemplate jdbc) {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        // Как при вызове из контроллера, у создания попытки нет внешней транзакции.
        TestTransaction.end();
        long exerciseId = exercises.copy(TestData.Exercises.TYPE_EVALUATION_ID, true);
        try {
            exercises.updateGeneratorSettings(exerciseId, 1, 1);

            // Act.
            var attempt = service.createSolvedExerciseAttempt(exerciseId, TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID, null);

            // Assert.
            assertEquals(1, attempt.getQuestionIds().length);
            assertEquals(TestData.TypeEvaluationBank.GRADE_COUNT_METADATA_ID,
                    service.getQuestion(attempt.getQuestionIds()[0]).getQuestionMetadataId());
            assertEquals(1, jdbc.queryForObject(
                    "select count(*) from question_generation_requests where exercise_attempt_id = ?", Integer.class, attempt.getAttemptId()));
        } finally {
            for (long id : jdbc.queryForList("select id from exercise_attempt where exercise_id = ?", Long.class, exerciseId)) {
                jdbc.update("delete a from answer_object a join question q on q.id = a.question_id where q.exercise_attempt_id = ?", id);
                jdbc.update("delete from question where exercise_attempt_id = ?", id);
                jdbc.update("delete from question_request_log where exercise_attempt_id = ?", id);
                jdbc.update("delete from question_generation_requests where exercise_attempt_id = ?", id);
            }
            exercises.delete(exerciseId);
        }
    }

    /** Владельцу открыты и попытка, и её вопрос. */
    @Test
    void ensureCanAccessAllowsAttemptOwner() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = service.generateQuestion(attempt.getAttemptId());

        // Act & Assert.
        assertDoesNotThrow(() -> authService.ensureCanReadAttempt(TestData.Users.GLOBAL_STUDENT_ID, attempt.getAttemptId()));
        assertDoesNotThrow(() -> authService.ensureCanWriteAttempt(TestData.Users.GLOBAL_STUDENT_ID, attempt.getAttemptId()));
        assertDoesNotThrow(() -> authService.ensureCanReadQuestion(TestData.Users.GLOBAL_STUDENT_ID, question.getQuestionId()));
        assertDoesNotThrow(() -> authService.ensureCanWriteQuestion(TestData.Users.GLOBAL_STUDENT_ID, question.getQuestionId()));
    }

    // ---- генерация вопросов ----

    /** Вопрос из банка привязывается к попытке. */
    @Test
    void generateQuestionTakesBankQuestionAndAttachesItToAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Act.
        var question = service.generateQuestion(attempt.getAttemptId());

        // Assert.
        var bankQuestion = TestData.ExpressionBank.byMetadataId(question.getQuestionMetadataId());
        assertEquals(ORDER, question.getType());
        assertEquals(bankQuestion.steps() + 1, question.getAnswers().length);
        assertFalse(question.getText().isBlank());
        assertArrayEquals(new Long[] { question.getQuestionId() }, service.getExerciseAttempt(attempt.getAttemptId()).getQuestionIds());
    }

    /** Банк понижает приоритет задания с уже отработанными навыками даже при совпадении законов. */
    @Test
    void bankPrefersFewerRepeatedSkillsWhenLawsAreTheSame(@Autowired @NotNull QuestionBank bank,
                                                          @Autowired @NotNull DomainFactory domains) {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var previous = TestData.ExpressionBank.ASSIGN_UNARY_MINUS_PLUS;
        var content = questionDataService.generateQuestion(previous.metadataId(), Language.ENGLISH).getContent();
        questionRepository.save(QuestionData.of(content), null, attempt.getAttemptId(), 0);
        var domain = domains.getDomain(TestData.Exercises.DOMAIN_ID);
        // Из двух кандидатов (i & -i) повторяет оба навыка выбора операнда, byte % 10 + '0' — только один.
        var request = QuestionRequest.builder().domainShortname(domain.getDomainId()).exerciseAttemptId(attempt.getAttemptId())
                .stepsMin(3).stepsMax(3).complexity(0.1f)
                .deniedQuestionMetaIds(List.of(TestData.ExpressionBank.MEMBER_ACCESS_PLUS.metadataId()))
                .targetSkills(List.of(domain.getSkill("central_operand_needed"), domain.getSkill("nearest_operand_needed")))
                .build();

        // Act.
        var result = bank.searchQuestions(request, 1, 0, 0);

        // Assert.
        assertEquals(TestData.ExpressionBank.MODULO_PLUS.metadataId(), result.getQuestions().getFirst().getId());
    }

    /** Второй вопрос попытки берётся из других метаданных. */
    @Test
    void generateQuestionDoesNotRepeatBankQuestionWithinAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);

        // Act.
        var first = service.generateQuestion(attempt.getAttemptId());
        var second = service.generateQuestion(attempt.getAttemptId());

        // Assert.
        assertNotEquals(first.getQuestionId(), second.getQuestionId());
        assertNotEquals(first.getQuestionMetadataId(), second.getQuestionMetadataId());
        assertArrayEquals(new Long[] { first.getQuestionId(), second.getQuestionId() },
                service.getExerciseAttempt(attempt.getAttemptId()).getQuestionIds());
    }

    /** Вопрос по метаданным, без попытки. */
    @Test
    void generateQuestionByMetadataBuildsQuestionWithoutAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);

        // Act.
        var question = service.generateQuestionByMetadata(TestData.ExpressionBank.MEMBER_ACCESS_PLUS.metadataId(), Language.ENGLISH);

        // Assert.
        assertNotNull(question.getQuestionId());
        assertEquals(TestData.ExpressionBank.MEMBER_ACCESS_PLUS.metadataId(), question.getQuestionMetadataId());
        assertEquals(ORDER, question.getType());
        assertArrayEquals(new String[] { "->", "+", "student_end_evaluation" },
                Arrays.stream(question.getAnswers()).map(a -> a.getText()).toArray(String[]::new));
        assertTrue(question.getText().contains("sb_w"));
    }

    /** Несуществующие метаданные. */
    @Test
    void generateQuestionByMetadataFailsForUnknownMetadata() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);

        // Act & Assert.
        var error = assertThrows(RuntimeException.class,
                () -> service.generateQuestionByMetadata(Integer.MIN_VALUE, Language.ENGLISH));
        assertTrue(error.getMessage().contains("not found"));
    }

    /** Повторное чтение созданного вопроса. */
    @Test
    void getQuestionReturnsGeneratedQuestion() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var generated = service.generateQuestionByMetadata(TestData.ExpressionBank.MUL_PLUS_MINUS.metadataId(), Language.ENGLISH);

        // Act.
        var loaded = service.getQuestion(generated.getQuestionId());

        // Assert.
        assertEquals(generated.getQuestionId(), loaded.getQuestionId());
        assertEquals(generated.getQuestionMetadataId(), loaded.getQuestionMetadataId());
        assertEquals(generated.getType(), loaded.getType());
        assertEquals(generated.getText(), loaded.getText());
        assertEquals(generated.getAnswers().length, loaded.getAnswers().length);
        assertEquals(0, loaded.getResponses().length);
    }

    // ---- ответы на вопрос без попытки ----

    /** Вне попытки банк отлаживают: верный ответ, к которому ведут и заблуждения, уточняется всеми рассуждениями. */
    @Test
    void correctAnswerWithoutAttemptIsClarifiedWithAllReasonings() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = service.generateQuestionByMetadata(TestData.TypeEvaluationBank.GRADE_COUNT_METADATA_ID, Language.ENGLISH);
        var lengthAsInt = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);

        // Act.
        var clarification = clarificationOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsInt })));

        // Assert.
        assertEquals(Set.of("rule", "name_confused + argument_type", "name_confused + inapplicable_call_gives_result"),
                offeredHypotheses(question.getQuestionId(), clarification));
    }

    /** Верный первый оператор. */
    @Test
    void addQuestionAnswerAcceptsCorrectFirstStepWithoutAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.ASSIGN_UNARY_MINUS_PLUS;
        var question = attemptlessQuestion(bankQuestion);

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(0))));

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(bankQuestion.steps() - 1, feedback.getStepsLeft());
        assertEquals(1, feedback.getCorrectSteps());
        assertEquals(0, feedback.getStepsWithErrors());
        assertEquals(Decision.CONTINUE, feedback.getStrategyDecision());
        assertAnswerIds(feedback, bankQuestion.operatorAt(0));
        assertSingleMessage(feedback, FeedbackDto.MessageType.SUCCESS);
    }

    /** Оператор вне очереди: ошибка приоритета. */
    @Test
    void addQuestionAnswerRejectsOperatorOutOfOrder() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.PARENTHESES_AND_UNARY_MINUS;
        var question = attemptlessQuestion(bankQuestion);

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(1))));

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals(bankQuestion.steps(), feedback.getStepsLeft());
        assertEquals(0, feedback.getCorrectSteps());
        assertEquals(1, feedback.getStepsWithErrors());
        assertEquals(0, feedback.getCorrectAnswers().length);
        assertSingleMessage(feedback, FeedbackDto.MessageType.ERROR);
        assertTrue(feedback.getMessages()[0].getKnowledge().stream()
                .anyMatch(law -> law.getName().equals("left_competing_to_right_precedence") && law.isCanCreateSupplementaryQuestion()));
    }

    /** Преждевременное «всё вычислено». */
    @Test
    void addQuestionAnswerRejectsEarlyFinish() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.MEMBER_ACCESS_PLUS;
        var question = attemptlessQuestion(bankQuestion);

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.endEvaluationAnswerId())));

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals(bankQuestion.steps(), feedback.getStepsLeft());
        assertEquals(1, feedback.getStepsWithErrors());
        assertSingleMessage(feedback, FeedbackDto.MessageType.ERROR);
        assertFalse(feedback.getMessages()[0].getKnowledge().isEmpty());
    }

    /** Полное решение по шагам. */
    @Test
    void addQuestionAnswerCompletesQuestionStepByStep() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.MUL_PLUS_MINUS;
        var question = attemptlessQuestion(bankQuestion);

        // Act.
        var feedback = solveByAnswers(question, bankQuestion);

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(0, feedback.getStepsLeft());
        assertEquals(bankQuestion.steps(), feedback.getCorrectSteps());
        assertEquals(0, feedback.getStepsWithErrors());
        assertAnswerIds(feedback, bankQuestion.evaluationOrder());
        assertNull(feedback.getMessages(), "о решении задачи сообщает интерфейс, у последнего ответа своего сообщения нет");
        assertEquals(bankQuestion.steps(), service.getQuestion(question.getQuestionId()).getResponses().length);
    }

    /** Ошибка после верного шага не отменяет его. */
    @Test
    void addQuestionAnswerKeepsEarlierCorrectStepsAfterMistake() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.ASSIGN_UNARY_MINUS_PLUS;
        var question = attemptlessQuestion(bankQuestion);
        var afterFirst = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(0))));

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(
                interaction(question, afterFirst.getCorrectAnswers(), bankQuestion.operatorAt(2))));

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals(1, feedback.getCorrectSteps());
        assertEquals(1, feedback.getStepsWithErrors());
        assertEquals(bankQuestion.steps() - 1, feedback.getStepsLeft());
        assertAnswerIds(feedback, bankQuestion.operatorAt(0));
    }

    /** Порядок ответов взаимодействия переживает перечитывание вопроса из базы. */
    @Test
    void addQuestionAnswerKeepsAnswerOrderWhenQuestionIsReloaded() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.ASSIGN_UNARY_MINUS_PLUS;
        var question = attemptlessQuestion(bankQuestion);
        var afterFirst = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(0))));
        var afterSecond = feedbackOf(service.addQuestionAnswer(
                interaction(question, afterFirst.getCorrectAnswers(), bankQuestion.operatorAt(1))));
        resetPersistenceContext();

        // Act.
        var reloaded = service.getQuestion(question.getQuestionId());
        var mistake = feedbackOf(service.addQuestionAnswer(
                interaction(question, reloaded.getResponses(), bankQuestion.endEvaluationAnswerId())));

        // Assert.
        assertAnswerIds(afterSecond, bankQuestion.operatorAt(0), bankQuestion.operatorAt(1));
        assertArrayEquals(new long[] {bankQuestion.operatorAt(0), bankQuestion.operatorAt(1)},
                Arrays.stream(reloaded.getResponses()).mapToLong(answer -> answer.getAnswer()[0]).toArray());
        assertFalse(mistake.isCorrect());
        assertAnswerIds(mistake, bankQuestion.operatorAt(0), bankQuestion.operatorAt(1));
    }

    // ---- подсказки ----

    /** Подсказка для вопроса без попытки. */
    @Test
    void generateNextCorrectAnswerWorksForQuestionWithoutAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.MEMBER_ACCESS_PLUS;
        var question = attemptlessQuestion(bankQuestion);

        // Act.
        var feedback = service.generateNextCorrectAnswer(question.getQuestionId()).feedback();

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(bankQuestion.steps() - 1, feedback.getStepsLeft());
        assertEquals(1, feedback.getCorrectSteps());
        assertEquals(0, feedback.getStepsWithErrors());
        assertEquals(Decision.CONTINUE, feedback.getStrategyDecision());
        assertAnswerIds(feedback, bankQuestion.operatorAt(0));
        assertSingleMessage(feedback, FeedbackDto.MessageType.SUCCESS);
    }

    /** Подсказка достраивает уже данные ответы. */
    @Test
    void generateNextCorrectAnswerCarriesOverAnswersAlreadyGiven() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.ASSIGN_UNARY_MINUS_PLUS;
        var question = attemptlessQuestion(bankQuestion);
        service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(0)));

        // Act.
        var feedback = service.generateNextCorrectAnswer(question.getQuestionId()).feedback();

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(bankQuestion.steps() - 2, feedback.getStepsLeft());
        assertEquals(2, feedback.getCorrectSteps());
        assertAnswerIds(feedback, bankQuestion.operatorAt(0), bankQuestion.operatorAt(1));
    }

    /** Решение подсказками до конца. */
    @Test
    void generateNextCorrectAnswerSolvesQuestionToTheEnd() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.MUL_PLUS_MINUS;
        var question = attemptlessQuestion(bankQuestion);

        // Act.
        var feedback = solveByHints(question);

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(0, feedback.getStepsLeft());
        assertEquals(bankQuestion.steps(), feedback.getCorrectSteps());
        assertAnswerIds(feedback, bankQuestion.evaluationOrder());
        var reloaded = service.getQuestion(question.getQuestionId());
        assertEquals(bankQuestion.steps(), reloaded.getResponses().length);
        var result = feedbackOf(reloaded.getFeedback());
        assertTrue(result.isCorrect());
        assertEquals(0, result.getStepsLeft());
    }

    /** Подсказка после ошибки начинает с верного шага. */
    @Test
    void generateNextCorrectAnswerIgnoresPreviousMistake() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.PARENTHESES_AND_UNARY_MINUS;
        var question = attemptlessQuestion(bankQuestion);
        service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(1)));

        // Act.
        var feedback = service.generateNextCorrectAnswer(question.getQuestionId()).feedback();

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(1, feedback.getCorrectSteps());
        assertEquals(1, feedback.getStepsWithErrors());
        assertEquals(bankQuestion.steps() - 1, feedback.getStepsLeft());
        assertAnswerIds(feedback, bankQuestion.operatorAt(0));
    }

    // ---- гипотезы о рассуждении студента ----

    /** Ответ студента сохраняется вместе с гипотезой, которой объясняется его рассуждение. */
    @Test
    void addQuestionAnswerRecordsHypothesesOfStudentReasoning() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = service.generateQuestionByMetadata(
                TestData.TypeEvaluationBank.AVERAGE_OF_GRADES_METADATA_ID, Language.ENGLISH);
        var lengthAsList = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT,
                TestData.TypeEvaluationBank.LIST_INT_TYPE, true, null);

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(
                new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsList })));

        // Assert.
        assertFalse(feedback.isCorrect());
        resetPersistenceContext();
        assertEquals(List.of("argument_type:false"), recordedHypotheses(question.getQuestionId()));
    }

    /** В домене потока управления на онтологии верный ответ без нарушений и записывается, и сообщается верным. */
    @Test
    void answerWithoutViolationsInOntologyControlFlowDomainIsCorrect() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = service.generateQuestionByMetadata(TestData.ControlFlowBank.FORMAT_FREE_METADATA_ID, Language.ENGLISH);

        // Act.
        var feedback = service.generateNextCorrectAnswer(question.getQuestionId()).feedback();

        // Assert.
        assertTrue(feedback.isCorrect());
        resetPersistenceContext();
        assertTrue(questionDataService.getQuestion(question.getQuestionId()).getInteractions().getLast().isCorrect());
    }

    /** Подсказку дала система, поэтому гипотез о рассуждении студента у неё нет. */
    @Test
    void generateNextCorrectAnswerRecordsNoHypotheses() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = service.generateQuestionByMetadata(
                TestData.TypeEvaluationBank.AVERAGE_OF_GRADES_METADATA_ID, Language.ENGLISH);

        // Act.
        var feedback = service.generateNextCorrectAnswer(question.getQuestionId()).feedback();

        // Assert.
        assertTrue(feedback.isCorrect());
        assertEquals(1, feedback.getCorrectAnswers().length);
        assertArrayEquals(new Long[] { TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE },
                feedback.getCorrectAnswers()[0].getAnswer());
        resetPersistenceContext();
        assertEquals(List.of(), recordedHypotheses(question.getQuestionId()));
    }

    /** Студент видит трассу решения вопроса на типы: значение верно решённой части выражения и после обновления страницы. */
    @Test
    void typeEvaluationTraceShowsValueOfSolvedOperationAndSurvivesReload() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = service.generateQuestionByMetadata(
                TestData.TypeEvaluationBank.AVERAGE_OF_GRADES_METADATA_ID, Language.ENGLISH);
        var lengthAsInt = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsInt })));

        // Assert.
        var expectedTrace = new String[] { "<code>len(grades)</code> вычислено: значение <code>3</code>, тип <code>int</code>" };
        assertArrayEquals(new String[0], question.getInitialTrace());
        assertArrayEquals(expectedTrace, feedback.getTrace());
        resetPersistenceContext();
        var restored = feedbackOf(service.getQuestion(question.getQuestionId()).getFeedback());
        assertArrayEquals(expectedTrace, restored.getTrace());
        assertEquals(1, restored.getCorrectAnswers().length);
        assertArrayEquals(lengthAsInt.getAnswer(), restored.getCorrectAnswers()[0].getAnswer());
    }

    // ---- уточняющий вопрос о рассуждении студента ----

    /** Уточнение без ответа возвращается с перезагруженным вопросом, чтобы студент не пропустил его. */
    @Test
    void getQuestionReturnsClarificationAwaitingAnswer() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = typeEvaluationQuestion();
        var asked = answerIntegerForTrueDivision(question);
        resetPersistenceContext();

        // Act.
        var reloaded = service.getQuestion(question.getQuestionId());

        // Assert.
        assertFalse(asked.prompt().isBlank());
        assertEquals(Set.of("operand_type", "foreign_semantics"), offeredHypotheses(question.getQuestionId(), asked));
        assertEquals(asked, clarificationOf(reloaded.getFeedback()));
        assertEquals(2, reloaded.getResponses().length);
        assertArrayEquals(new Long[] { TestData.TypeEvaluationBank.DIV_SLOT, TestData.TypeEvaluationBank.INT_TYPE },
                reloaded.getResponses()[1].getAnswer());
        assertArrayEquals(new String[]{"<code>len(grades)</code> вычислено: значение <code>3</code>, тип <code>int</code>"},
                reloaded.getInitialTrace());
    }

    /** После уточнения стратегии засчитывается только навык, связанный с выбранной ошибкой. */
    @Test
    void ambiguousErrorCountsSkillOfReasonNamedByStudent() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var lengthAsError = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.ERROR_TYPE, true, null);
        var clarification = clarificationOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsError })));
        var countedBeforeReason = attemptDataService.getAttemptWithQuestions(attempt.getAttemptId()).questions().getLast().interactions();

        // Act.
        service.answerClarification(new ClarificationAnswerDto(question.getQuestionId(), clarification.interactionId(),
                optionOf(question.getQuestionId(), clarification, "name_confused")));

        // Assert.
        assertEquals(Set.of("name_confused", "inapplicable_assumed"), offeredHypotheses(question.getQuestionId(), clarification));
        assertEquals(List.of(), countedBeforeReason);
        var counted = lastInteraction(attempt.getAttemptId());
        assertFalse(counted.isCorrect());
        assertEquals(List.of("operand_identification"), counted.violatedKnowledge());
    }

    /** Выбранная студентом причина записывается, и он получает объяснение именно этого заблуждения. */
    @Test
    void answerClarificationRecordsChosenHypothesisAndExplainsIt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = typeEvaluationQuestion();
        var asked = answerIntegerForTrueDivision(question);

        // Act.
        var feedback = service.answerClarification(
                new ClarificationAnswerDto(question.getQuestionId(), asked.interactionId(),
                        optionOf(question.getQuestionId(), asked, "foreign_semantics"))).feedback();

        // Assert.
        assertSingleMessage(feedback, FeedbackDto.MessageType.ERROR);
        resetPersistenceContext();
        assertEquals(List.of("foreign_semantics"), answeredClarifications(question.getQuestionId()));
        assertEquals(feedback, service.getQuestion(question.getQuestionId()).getFeedback());
    }

    /** «Другая причина» тоже закрывает уточнение, но гипотезу не подтверждает. */
    @Test
    void answerClarificationWithOtherReasonRecordsNoHypothesis() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = typeEvaluationQuestion();
        answerIntegerForTrueDivision(question);
        resetPersistenceContext();
        var asked = clarificationOf(service.getQuestion(question.getQuestionId()).getFeedback());

        // Act.
        var feedback = service.answerClarification(new ClarificationAnswerDto(question.getQuestionId(),
                asked.interactionId(), null)).feedback();

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals("Выражение <code>total / len(grades)</code> не может иметь тип <code>int</code>.",
                feedback.getMessages()[0].getMessage());
        assertEquals(1, feedback.getCorrectAnswers().length);
        resetPersistenceContext();
        assertEquals(Arrays.asList((String) null), answeredClarifications(question.getQuestionId()));
    }

    /** Вариант, которого не было в вопросе, выбрать нельзя. */
    @Test
    void answerClarificationRejectsOptionNotOffered() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = typeEvaluationQuestion();
        var asked = answerIntegerForTrueDivision(question);
        var answer = new ClarificationAnswerDto(question.getQuestionId(), asked.interactionId(), -1);

        // Act & Assert.
        assertThrows(IllegalArgumentException.class, () -> service.answerClarification(answer));
    }

    /** Единственное рассуждение с минимумом ошибок объясняется без уточнения. */
    @Test
    void wrongAnswerWithFewestErrorsReasoningIsExplainedWithoutClarification() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var lengthAsInt = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var afterLength = feedbackOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsInt })));
        var productAsError = new AnswerDto(TestData.TypeEvaluationBank.MUL_SLOT, TestData.TypeEvaluationBank.ERROR_TYPE, true, null);

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(),
                Stream.concat(Arrays.stream(afterLength.getCorrectAnswers()), Stream.of(productAsError))
                        .toArray(AnswerDto[]::new))));

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals(Map.of("inapplicable_assumed", true, "name_confused + inapplicable_assumed", false),
                questionDataService.getQuestion(question.getQuestionId()).getInteractions().getLast().getReasonings()
                        .stream()
                        .collect(Collectors.toMap(ExerciseAttemptFrontendServiceTest::nameOf,
                                InteractionReasoningData::isProbable)));
        assertEquals(List.of("numeric_result_type"), lastInteraction(attempt.getAttemptId()).violatedKnowledge());
    }

    /** В режиме ALL студент может выбрать и сочетание ошибок, и одиночную ошибку. */
    @Test
    void wrongAnswerOffersAllReasoningsWhenExerciseAdmitsAll() {
        // Arrange.
        setAnswerReaction("{\"reasoningSelection\": \"ALL\"}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var lengthAsInt = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var afterLength = feedbackOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsInt })));
        var productAsError = new AnswerDto(TestData.TypeEvaluationBank.MUL_SLOT, TestData.TypeEvaluationBank.ERROR_TYPE, true, null);

        // Act.
        var clarification = clarificationOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(),
                Stream.concat(Arrays.stream(afterLength.getCorrectAnswers()), Stream.of(productAsError))
                        .toArray(AnswerDto[]::new))));

        // Assert.
        assertEquals(Set.of("inapplicable_assumed", "name_confused + inapplicable_assumed"),
                offeredHypotheses(question.getQuestionId(), clarification));
        assertTrue(questionDataService.getQuestion(question.getQuestionId()).getInteractions().getLast().getReasonings()
                .stream().allMatch(InteractionReasoningData::isProbable));
    }

    /** Если упражнение допускает все рассуждения, верный ответ уточняется и сериями заблуждений, которые к нему привели. */
    @Test
    void correctAnswerOffersMisconceptionSeriesWhenExerciseAdmitsAll() {
        // Arrange.
        setAnswerReaction("{\"reasoningSelection\": \"ALL\", \"correctAnswerClarification\": {\"mode\": \"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());

        // Act.
        var clarification = clarificationOf(answerProductAfterConfirmingLength(question));

        // Assert.
        assertEquals(Set.of("rule", "operand_type", "name_confused + operand_type"),
                offeredHypotheses(question.getQuestionId(), clarification));
    }

    /** Неверный ответ с единственной причиной уточняется, если упражнение спрашивает всегда: студент может её отвергнуть. */
    @ParameterizedTest
    @CsvSource({
            "WHEN_AMBIGUOUS, false",
            "ALWAYS,         true",
    })
    void wrongAnswerWithSingleReasonIsClarifiedOnlyWhenExerciseAlwaysAsks(@NotNull String mode, boolean isClarified) {
        // Arrange.
        setAnswerReaction("{\"wrongAnswerClarification\": \"" + mode + "\"}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var lengthAsList = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.LIST_INT_TYPE, true, null);

        // Act.
        var feedback = service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsList }));

        // Assert.
        if (isClarified) {
            assertEquals(Set.of("argument_type"), offeredHypotheses(question.getQuestionId(), clarificationOf(feedback)));
        } else {
            assertFalse(feedbackOf(feedback).isCorrect());
        }
    }

    /** Студент отверг единственную причину ошибки, поэтому навык этой гипотезы ему не засчитывается. */
    @Test
    void otherReasonRejectsTheOnlyOfferedMisconception() {
        // Arrange.
        setAnswerReaction("{\"wrongAnswerClarification\":\"ALWAYS\"}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var lengthAsList = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.LIST_INT_TYPE, true, null);
        var asked = clarificationOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[]{lengthAsList})));

        // Act.
        var feedback = service.answerClarification(new ClarificationAnswerDto(question.getQuestionId(), asked.interactionId(), null)).feedback();
        resetPersistenceContext();

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals(List.of(), feedback.getMessages()[0].getKnowledge());
        assertEquals(List.of(), lastInteraction(attempt.getAttemptId()).violatedKnowledge());
    }

    // ---- уточнение рассуждения при верном ответе ----

    /** По умолчанию верный ответ не уточняется, даже если к нему ведёт и заблуждение. */
    @Test
    void correctAnswerReachedByMisconceptionIsNotClarifiedByDefault() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());

        // Act.
        var length = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var accepted = feedbackOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[]{length})));
        var feedback = feedbackOf(answerProductAsInteger(question, accepted));

        // Assert.
        assertTrue(feedback.isCorrect());
    }

    /** Если стратегия спрашивает всегда, верный ответ, к которому ведёт и заблуждение, сопровождает вопрос о рассуждении. */
    @Test
    void correctAnswerReachedByMisconceptionIsClarifiedWhenStrategyAlwaysAsks() {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\": {\"mode\": \"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());

        // Act.
        var clarification = clarificationOf(answerProductAfterConfirmingLength(question));

        // Assert.
        assertEquals(Set.of("rule", "operand_type"), offeredHypotheses(question.getQuestionId(), clarification));
    }

    /** Уточнения прекращаются после серии верных ответов заданной длины. */
    @ParameterizedTest
    @CsvSource({
            "1, false",
            "2, true",
    })
    void correctAnswerIsClarifiedUntilStreakOfCorrectAnswers(int streakLength, boolean isClarified) {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\": {\"mode\": \"UNTIL_STREAK\", \"streakLength\": "
                + streakLength + "}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());

        // Act.
        var feedback = answerProductAfterConfirmingLength(question);

        // Assert.
        if (isClarified) {
            assertInstanceOf(AwaitingClarification.class, feedback);
        } else {
            assertTrue(feedbackOf(feedback).isCorrect());
        }
    }

    /** Выбравший заблуждение после верного ответа узнаёт, что ответ верен, а рассуждение ошибочно. */
    @Test
    void answerClarificationOfCorrectAnswerExplainsMisreasoning() {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\": {\"mode\": \"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var asked = clarificationOf(answerProductAfterConfirmingLength(question));

        // Act.
        var feedback = service.answerClarification(new ClarificationAnswerDto(question.getQuestionId(), asked.interactionId(),
                optionOf(question.getQuestionId(), asked, "operand_type"))).feedback();

        // Assert.
        assertEquals("Выражение <code>len(grades) * grade</code> действительно имеет тип <code>int</code>, но рассуждение"
                + " ошибочно: тип результата задают правила арифметики, а не тип операнда, и оператор <code>*</code>"
                + " над целыми операндами даёт целое число.", feedback.getMessages()[0].getMessage());
        assertTrue(feedback.isCorrect());
        assertEquals(FeedbackDto.MessageType.WARNING, feedback.getMessages()[0].getType());
        resetPersistenceContext();
        assertEquals(List.of("rule", "operand_type"), answeredClarifications(question.getQuestionId()));
    }

    /** Серия продолжается, только если студент подтвердил верное рассуждение. */
    @ParameterizedTest
    @CsvSource(value = {
            "rule,                              false",
            "name_confused + argument_type, true",
            "null,                              true",
    }, nullValues = "null")
    void clarificationAnswerDecidesWhetherStreakContinues(@Nullable String chosenHypothesis, boolean isNextClarified) {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\": {\"mode\": \"UNTIL_STREAK\", \"streakLength\": 1}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var lengthAsInt = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var asked = clarificationOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsInt })));
        var accepted = service.answerClarification(new ClarificationAnswerDto(question.getQuestionId(), asked.interactionId(),
                optionOf(question.getQuestionId(), asked, chosenHypothesis))).feedback();
        resetPersistenceContext();

        // Act.
        var feedback = answerProductAsInteger(question, accepted);

        // Assert.
        if (isNextClarified) {
            assertInstanceOf(AwaitingClarification.class, feedback);
        } else {
            assertTrue(feedbackOf(feedback).isCorrect());
        }
    }

    /** Последний верный ответ можно засчитать без уточнения, повтор запроса не завершает попытку дважды. */
    @Test
    void skippingFinalClarificationFinishesAttemptOnceWithoutChoosingAReason() {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\":{\"mode\":\"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var asked = clarificationOf(answerProductAfterConfirmingLength(question));
        var skip = new ClarificationAnswerDto(question.getQuestionId(), asked.interactionId(), null, true);
        resetPersistenceContext();
        assertEquals(AttemptStatus.INCOMPLETE, service.getExerciseAttempt(attempt.getAttemptId()).getStatus());
        assertEquals(0, finishedEvents(attempt.getAttemptId()));
        assertEquals(asked, clarificationOf(service.getQuestion(question.getQuestionId()).getFeedback()));

        // Act.
        var result = service.answerClarification(skip);
        resetPersistenceContext();
        var retry = service.answerClarification(skip);

        // Assert.
        assertEquals(Decision.FINISH, result.feedback().getStrategyDecision());
        assertEquals(0.5f, result.attemptGrade(), GRADE_DELTA);
        assertEquals(result, retry);
        assertEquals(AttemptStatus.COMPLETED_BY_USER, service.getExerciseAttempt(attempt.getAttemptId()).getStatus());
        assertEquals(1, finishedEvents(attempt.getAttemptId()));
        var last = questionDataService.getQuestion(question.getQuestionId()).getInteractions().getLast();
        assertFalse(last.getClarification().isAnswered());
        assertNull(last.getClarification().chosenReasoning());
    }

    /** После завершения попытки можно повторить последний выбор причины, но нельзя его заменить. */
    @Test
    void finalClarificationCanBeRetriedButNotChanged() {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\":{\"mode\":\"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = gradeCountQuestion(attempt.getAttemptId());
        var questionId = question.getQuestionId();
        var asked = clarificationOf(answerProductAfterConfirmingLength(question));
        var answer = new ClarificationAnswerDto(questionId, asked.interactionId(), optionOf(questionId, asked, "rule"));
        var another = new ClarificationAnswerDto(questionId, asked.interactionId(), optionOf(questionId, asked, "operand_type"));
        var result = service.answerClarification(answer);
        resetPersistenceContext();

        // Act & Assert.
        assertEquals(Decision.FINISH, result.feedback().getStrategyDecision());
        assertEquals(result, service.answerClarification(answer));
        assertThrows(IllegalStateException.class, () -> service.answerClarification(another));
        assertEquals(1, finishedEvents(attempt.getAttemptId()));
        assertEquals(List.of("rule", "rule"), answeredClarifications(questionId));
    }

    /** После начала новой попытки неуточнённая ошибка видна без оценки и не меняет прежний балл. */
    @Test
    void systemClosedAttemptShowsVerdictAndKeepsLastGradeWithoutAnsweringClarification() {
        // Arrange.
        setAnswerReaction("{\"reasoningSelection\":\"ALL\"}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var questionId = gradeCountQuestion(attempt.getAttemptId()).getQuestionId();
        var length = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var accepted = feedbackOf(service.addQuestionAnswer(new InteractionDto(questionId, new AnswerDto[]{length})));
        var product = new AnswerDto(TestData.TypeEvaluationBank.MUL_SLOT, TestData.TypeEvaluationBank.ERROR_TYPE, true, null);
        var asked = clarificationOf(service.addQuestionAnswer(new InteractionDto(questionId,
                new AnswerDto[]{accepted.getCorrectAnswers()[0], product})));

        // Act.
        service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        resetPersistenceContext();
        var verdict = feedbackOf(service.getQuestion(questionId).getFeedback());

        // Assert.
        assertEquals(AttemptStatus.COMPLETED_BY_SYSTEM, service.getExerciseAttempt(attempt.getAttemptId()).getStatus());
        assertFalse(verdict.isCorrect());
        assertNull(verdict.getStrategyDecision());
        assertEquals(0.25, service.getExerciseAttempt(attempt.getAttemptId()).getGrade(), GRADE_DELTA);
        var answer = new ClarificationAnswerDto(questionId, asked.interactionId(), asked.options().getFirst().id());
        assertThrows(IllegalStateException.class, () -> service.answerClarification(answer));
        assertThrows(IllegalStateException.class, () -> service.answerClarification(
                new ClarificationAnswerDto(questionId, asked.interactionId(), null, true)));
        var unanswered = questionDataService.getQuestion(questionId).getInteractions().getLast();
        assertFalse(unanswered.getClarification().isAnswered());
        assertNull(unanswered.getClarification().chosenReasoning());
    }

    /** При начале новой попытки сохраняется оценка после пропуска уточнения к более раннему вопросу. */
    @Test
    void startingNewAttemptKeepsGradeFromEarlierQuestionClarification() {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\":{\"mode\":\"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        long attemptId = attempt.getAttemptId();
        assertNull(attempt.getGrade());
        var first = gradeCountQuestion(attemptId);
        var length = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var asked = clarificationOf(service.addQuestionAnswer(new InteractionDto(first.getQuestionId(), new AnswerDto[]{length})));
        var content = questionDataService.getQuestion(first.getQuestionId()).getContent();
        var second = questionRepository.save(QuestionData.of(content), null, attemptId, 0);
        assertEquals(0f, service.generateNextCorrectAnswer(second.getId()).attemptGrade());
        var skip = new ClarificationAnswerDto(first.getQuestionId(), asked.interactionId(), null, true);

        // Act.
        var result = service.answerClarification(skip);
        resetPersistenceContext();
        service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        resetPersistenceContext();
        var closed = service.getExerciseAttempt(attemptId);

        // Assert.
        assertEquals(Decision.CONTINUE, result.feedback().getStrategyDecision());
        assertEquals(0.25f, result.attemptGrade());
        assertEquals(AttemptStatus.COMPLETED_BY_SYSTEM, closed.getStatus());
        assertEquals(0.25f, closed.getGrade());
    }

    /** При завершении через уточнение первого вопроса итог попытки не зависит от оценки последнего выданного вопроса. */
    @Test
    void finishingOnEarlierClarificationRestoresFinalGrade() {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\":{\"mode\":\"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        long attemptId = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID,
                TestData.Users.GLOBAL_STUDENT_ID, null).getAttemptId();
        var first = gradeCountQuestion(attemptId);
        var asked = clarificationOf(answerProductAfterConfirmingLength(first));
        var content = questionDataService.getQuestion(first.getQuestionId()).getContent();
        var second = questionRepository.save(QuestionData.of(content), null, attemptId, 0);
        service.generateNextCorrectAnswer(second.getId());
        resetPersistenceContext();
        assertEquals(0.25f, service.getExerciseAttempt(attemptId).getGrade(), GRADE_DELTA);

        // Act.
        service.answerClarification(new ClarificationAnswerDto(first.getQuestionId(), asked.interactionId(), null, true));
        resetPersistenceContext();
        var completed = service.getExerciseAttempt(attemptId);

        // Assert.
        assertEquals(0.5, completed.getGrade(), GRADE_DELTA);
    }

    /** Уход с вопроса сохраняет уточнение, а при завершении учитываются все оставленные ответы без выдуманных причин. */
    @Test
    void finishingAnotherQuestionGradesBothUnansweredClarifications() {
        // Arrange.
        setAnswerReaction("{\"correctAnswerClarification\":{\"mode\":\"ALWAYS\"}}");
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.TYPE_EVALUATION_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var first = gradeCountQuestion(attempt.getAttemptId());
        var content = questionDataService.getQuestion(first.getQuestionId()).getContent();
        var length = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var asked = clarificationOf(service.addQuestionAnswer(new InteractionDto(first.getQuestionId(), new AnswerDto[]{length})));
        var second = questionRepository.save(QuestionData.of(content), null, attempt.getAttemptId(), 0);
        var error = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.ERROR_TYPE, true, null);
        clarificationOf(service.addQuestionAnswer(new InteractionDto(second.getId(), new AnswerDto[]{error})));
        var third = questionRepository.save(QuestionData.of(content), null, attempt.getAttemptId(), 0);
        resetPersistenceContext();
        assertEquals(asked, clarificationOf(service.getQuestion(first.getQuestionId()).getFeedback()));

        // Act.
        var result = solveByHints(service.getQuestion(third.getId()));
        resetPersistenceContext();

        // Assert.
        assertEquals(Decision.FINISH, result.getStrategyDecision());
        assertEquals(0.25f, service.getExerciseAttempt(attempt.getAttemptId()).getGrade(), GRADE_DELTA);
        assertTrue(feedbackOf(service.getQuestion(first.getQuestionId()).getFeedback()).isCorrect());
        assertFalse(feedbackOf(service.getQuestion(second.getId()).getFeedback()).isCorrect());
        var questions = attemptDataService.getAttemptWithQuestions(attempt.getAttemptId()).questions();
        assertEquals(Set.of("length_applicability", "operand_identification"),
                Set.copyOf(questions.getFirst().interactions().getFirst().appliedKnowledge()));
        assertEquals(List.of(), questions.get(1).interactions().getFirst().violatedKnowledge());
        for (long id : List.of(first.getQuestionId(), second.getId())) {
            var clarification = questionDataService.getQuestion(id).getInteractions().getLast().getClarification();
            assertFalse(clarification.isAnswered());
            assertNull(clarification.chosenReasoning());
        }
    }

    /** Открытое уточнение не позволяет заменить ответ в этом вопросе или получить за него подсказку. */
    @Test
    void pendingClarificationProtectsSubmittedAnswer() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = typeEvaluationQuestion();
        var asked = answerIntegerForTrueDivision(question);

        // Act & Assert.
        assertThrows(IllegalStateException.class, () -> service.generateNextCorrectAnswer(question.getQuestionId()));
        assertThrows(IllegalStateException.class, () -> service.addQuestionAnswer(anyAnswer(question)));
        assertEquals(asked, clarificationOf(service.getQuestion(question.getQuestionId()).getFeedback()));
    }

    /** Выбор с устаревшего экрана не закрывает новое уточнение с теми же вариантами. */
    @Test
    void staleReasonDoesNotAnswerNewClarification() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = typeEvaluationQuestion();
        var first = answerIntegerForTrueDivision(question);
        var old = new ClarificationAnswerDto(question.getQuestionId(), first.interactionId(), null);
        var feedback = service.answerClarification(old).feedback();
        var division = new AnswerDto(TestData.TypeEvaluationBank.DIV_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var second = clarificationOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(),
                new AnswerDto[]{feedback.getCorrectAnswers()[0], division})));

        // Act & Assert.
        assertThrows(IllegalStateException.class, () -> service.answerClarification(old));
        assertEquals(second, clarificationOf(service.getQuestion(question.getQuestionId()).getFeedback()));
    }

    private long finishedEvents(long attemptId) {
        return ((Number) entityManager.createNativeQuery("""
                        select count(*) from outbox_event
                        where event_type = 'ATTEMPT_FINISHED' and payload->>'$.attemptId' = :attemptId
                        """).setParameter("attemptId", attemptId).getSingleResult()).longValue();
    }

    // ---- оценка стратегией внутри попытки ----

    /** Верный ответ в попытке оценивается стратегией. */
    @Test
    void addQuestionAnswerInsideAttemptIsGradedByStrategy() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = service.generateQuestion(attempt.getAttemptId());
        var bankQuestion = TestData.ExpressionBank.byMetadataId(question.getQuestionMetadataId());

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(0))));

        // Assert.
        assertTrue(feedback.isCorrect());
        assertFalse(lastInteraction(attempt.getAttemptId()).appliedKnowledge().isEmpty());
        assertEquals(1f / 4 / TestData.Exercises.EXPRESSION_DT_QUESTIONS, service.getExerciseAttempt(attempt.getAttemptId()).getGrade(), GRADE_DELTA);
        assertEquals(Decision.CONTINUE, feedback.getStrategyDecision());
        assertEquals(AttemptStatus.INCOMPLETE, service.getExerciseAttempt(attempt.getAttemptId()).getStatus());
    }

    /** Ошибка в попытке: нулевая оценка. */
    @Test
    void wrongAnswerInsideAttemptGetsZeroGrade() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = service.generateQuestion(attempt.getAttemptId());
        var bankQuestion = TestData.ExpressionBank.byMetadataId(question.getQuestionMetadataId());

        // Act.
        var feedback = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(1))));

        // Assert.
        assertFalse(feedback.isCorrect());
        assertEquals(0f, service.getExerciseAttempt(attempt.getAttemptId()).getGrade(), GRADE_DELTA);
        assertEquals(Decision.CONTINUE, feedback.getStrategyDecision());
    }

    /** Подсказки не дают баллов. */
    @Test
    void hintsInsideAttemptDoNotRaiseGrade() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = service.generateQuestion(attempt.getAttemptId());

        // Act.
        var feedback = solveByHints(question);

        // Assert.
        assertEquals(0, feedback.getStepsLeft());
        assertEquals(0f, service.getExerciseAttempt(attempt.getAttemptId()).getGrade(), GRADE_DELTA);
    }

    /** Решён один вопрос из двух: попытка продолжается. */
    @Test
    void attemptStaysIncompleteWhileStageHasUnansweredQuestions() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = service.generateQuestion(attempt.getAttemptId());

        // Act.
        var feedback = solveByAnswers(question, TestData.ExpressionBank.byMetadataId(question.getQuestionMetadataId()));

        // Assert.
        assertEquals(0, feedback.getStepsLeft());
        assertEquals(Decision.CONTINUE, feedback.getStrategyDecision());
        var inProgress = service.getExerciseAttempt(attempt.getAttemptId());
        assertEquals(AttemptStatus.INCOMPLETE, inProgress.getStatus());
        assertTrue(inProgress.getQuestionIds().length < TestData.Exercises.EXPRESSION_DT_QUESTIONS);
        assertNotNull(service.getExistingExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null));
    }

    /** Решены все вопросы стадии: попытка завершена. */
    @Test
    void completingEveryStageQuestionFinishesAttempt() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var first = service.generateQuestion(attempt.getAttemptId());
        var firstBankQuestion = TestData.ExpressionBank.byMetadataId(first.getQuestionMetadataId());
        solveByAnswers(first, firstBankQuestion);
        var second = service.generateQuestion(attempt.getAttemptId());
        var secondBankQuestion = TestData.ExpressionBank.byMetadataId(second.getQuestionMetadataId());

        // Act.
        var feedback = solveByAnswers(second, secondBankQuestion);

        // Assert.
        assertEquals(Decision.FINISH, feedback.getStrategyDecision());
        assertEquals((firstBankQuestion.steps() + secondBankQuestion.steps()) / 4f / TestData.Exercises.EXPRESSION_DT_QUESTIONS,
                service.getExerciseAttempt(attempt.getAttemptId()).getGrade(), GRADE_DELTA);
        var finished = service.getExerciseAttempt(attempt.getAttemptId());
        assertEquals(AttemptStatus.COMPLETED_BY_USER, finished.getStatus());
        assertArrayEquals(new Long[] { first.getQuestionId(), second.getQuestionId() }, finished.getQuestionIds());
        assertNull(service.getExistingExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null));
    }

    /** Завершение попытки в другой вкладке закрывает оставшиеся вопросы для любых изменений. */
    @Test
    void completedAttemptRejectsAnswersHintsAndNewQuestions() {
        // Arrange.
        setExpressionStages(1);
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var open = service.generateQuestion(attempt.getAttemptId());
        var bank = TestData.ExpressionBank.byMetadataId(open.getQuestionMetadataId());
        var mistake = feedbackOf(service.addQuestionAnswer(interaction(open, bank.operatorAt(1))));
        var supplementary = supplementaryQuestion(service.generateSupplementaryQuestion(open.getQuestionId(), knowledgeOf(mistake)));
        var another = service.generateQuestion(attempt.getAttemptId());
        solveByAnswers(another, TestData.ExpressionBank.byMetadataId(another.getQuestionMetadataId()));
        resetPersistenceContext();

        // Act & Assert.
        assertEquals(AttemptStatus.COMPLETED_BY_USER, service.getExerciseAttempt(attempt.getAttemptId()).getStatus());
        assertThrows(IllegalStateException.class, () -> service.addQuestionAnswer(interaction(open, bank.operatorAt(0))));
        assertThrows(IllegalStateException.class, () -> service.generateNextCorrectAnswer(open.getQuestionId()));
        assertThrows(IllegalStateException.class, () -> service.generateQuestion(attempt.getAttemptId()));
        assertThrows(IllegalStateException.class, () -> service.generateSupplementaryQuestion(open.getQuestionId(), knowledgeOf(mistake)));
        assertThrows(IllegalStateException.class, () -> service.addSupplementaryQuestionAnswer(anyAnswer(supplementary)));
        assertEquals(1, questionDataService.getQuestion(open.getQuestionId()).getInteractions().size());
        assertEquals(1, finishedEvents(attempt.getAttemptId()));
    }

    /** Пройденный этап не завершает попытку: она закончена, только когда пройдены все этапы. */
    @Test
    void attemptFinishesOnlyWhenEveryStageIsPassed() {
        // Arrange.
        setExpressionStages(1, 1);
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var first = service.generateQuestion(attempt.getAttemptId());
        var afterFirstStage = solveByAnswers(first, TestData.ExpressionBank.byMetadataId(first.getQuestionMetadataId()));
        var second = service.generateQuestion(attempt.getAttemptId());

        // Act.
        var afterSecondStage = solveByAnswers(second, TestData.ExpressionBank.byMetadataId(second.getQuestionMetadataId()));

        // Assert.
        assertEquals(List.of(0, 1), attemptDataService.getAttemptWithQuestions(attempt.getAttemptId()).questions().stream()
                .map(AttemptQuestionData::stageIndex).toList());
        assertEquals(Decision.CONTINUE, afterFirstStage.getStrategyDecision());
        assertEquals(Decision.FINISH, afterSecondStage.getStrategyDecision());
        assertEquals(AttemptStatus.COMPLETED_BY_USER, service.getExerciseAttempt(attempt.getAttemptId()).getStatus());
    }

    /** Правка упражнения не меняет план и методику оценивания начатой попытки. */
    @Test
    void exerciseEditDoesNotChangeAttemptInProgress() {
        // Arrange.
        setExpressionStages(2);
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var exercise = entityManager.find(ExerciseEntity.class, TestData.Exercises.EXPRESSION_DT_ID);
        exercise.getOptions().setGradingStrategyId("Accuracy");
        entityManager.flush();
        var attemptId = service.createExerciseAttempt(exercise.getId(), TestData.Users.GLOBAL_STUDENT_ID, null).getAttemptId();
        var first = service.generateQuestion(attemptId);
        var firstBankQuestion = TestData.ExpressionBank.byMetadataId(first.getQuestionMetadataId());
        solveByAnswers(first, firstBankQuestion);
        exercise.getOptions().setGradingStrategyId("GradeConfidenceBaseStrategy");
        setExpressionStages(3);
        resetPersistenceContext();
        var second = service.generateQuestion(attemptId);
        var secondBankQuestion = TestData.ExpressionBank.byMetadataId(second.getQuestionMetadataId());

        // Act.
        var feedback = solveByAnswers(second, secondBankQuestion);

        // Assert.
        assertEquals(Decision.FINISH, feedback.getStrategyDecision());
        assertEquals((firstBankQuestion.steps() + secondBankQuestion.steps()) / 4f / 2,
                service.getExerciseAttempt(attemptId).getGrade(), GRADE_DELTA);
    }

    /** Правильные шаги оцениваются относительно плана всего упражнения. */
    @Test
    void correctAnswersCountTowardsEntireExercisePlan() {
        // Arrange.
        setExpressionStages(1, 3);
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = service.generateQuestion(attempt.getAttemptId());
        var bankQuestion = TestData.ExpressionBank.byMetadataId(question.getQuestionMetadataId());

        // Act.
        solveByAnswers(question, bankQuestion);

        // Assert.
        var questionScore = Math.min(1f, bankQuestion.steps() / 4f);
        assertEquals(questionScore / 4, service.getExerciseAttempt(attempt.getAttemptId()).getGrade(), GRADE_DELTA);
    }

    // ---- дополнительные вопросы ----

    /** После ошибки выдаётся доп. вопрос. */
    @Test
    void generateSupplementaryQuestionAfterMistakeReturnsQuestion() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.PARENTHESES_AND_UNARY_MINUS;
        var question = attemptlessQuestion(bankQuestion);
        var mistake = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(1))));

        // Act.
        var supplementary = service.generateSupplementaryQuestion(question.getQuestionId(), knowledgeOf(mistake));

        // Assert.
        var supplementaryQuestion = supplementaryQuestion(supplementary);
        assertNotEquals(question.getQuestionId(), supplementaryQuestion.getQuestionId());
        assertFalse(supplementaryQuestion.getText().isBlank());
        assertTrue(supplementaryQuestion.getAnswers().length > 0);
        assertEquals(supplementaryQuestion.getQuestionId(), service.getQuestion(supplementaryQuestion.getQuestionId()).getQuestionId());
    }

    /** Ответ на доп. вопрос оценивается, и цепочка продолжается. */
    @Test
    void addSupplementaryQuestionAnswerReturnsFeedbackAndAdvancesChain() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.PARENTHESES_AND_UNARY_MINUS;
        var question = attemptlessQuestion(bankQuestion);
        var laws = knowledgeOf(feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(1)))));
        var supplementary = supplementaryQuestion(service.generateSupplementaryQuestion(question.getQuestionId(), laws));

        // Act.
        var feedback = service.addSupplementaryQuestionAnswer(anyAnswer(supplementary));

        // Assert.
        assertNotNull(feedback.getAction());
        assertFalse(feedback.getMessage().getMessage().isBlank());
        assertDoesNotThrow(() -> service.generateSupplementaryQuestion(question.getQuestionId(), laws));
    }

    /** Переключатели доп. вопроса с множественным выбором читаются как значения, а не как объекты ответа. */
    @Test
    void multiChoiceSupplementaryAnswerIsReadAsSwitchValues() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.MEMBER_ACCESS_PLUS;
        var question = attemptlessQuestion(bankQuestion);
        var laws = knowledgeOf(feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.endEvaluationAnswerId()))));
        var supplementary = supplementaryQuestion(service.generateSupplementaryQuestion(question.getQuestionId(), laws));
        var everythingSwitchedOn = new InteractionDto(supplementary.getQuestionId(), Arrays.stream(supplementary.getAnswers())
                .map(answer -> new AnswerDto(answer.getId(), (long) MultiChoiceOptionsData.SWITCH_ON, true, null))
                .toArray(AnswerDto[]::new));

        // Act.
        var feedback = service.addSupplementaryQuestionAnswer(everythingSwitchedOn);

        // Assert.
        assertEquals(MULTI_CHOICE, supplementary.getType());
        assertEquals(FeedbackDto.MessageType.SUCCESS, feedback.getMessage().getType());
    }

    /** Обычный вопрос за доп. вопрос не принимается. */
    @Test
    void addSupplementaryQuestionAnswerForOrdinaryQuestionFails() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.MEMBER_ACCESS_PLUS;
        var question = attemptlessQuestion(bankQuestion);

        // Act & Assert.
        assertThrows(IllegalArgumentException.class,
                () -> service.addSupplementaryQuestionAnswer(interaction(question, bankQuestion.operatorAt(0))));
    }

    /** Доп. вопрос не попадает в список вопросов попытки. */
    @Test
    void supplementaryQuestionInsideAttemptDoesNotBecomeAttemptQuestion() {
        // Arrange.
        TestUserService.actAs(TestData.Users.GLOBAL_STUDENT_ID);
        var attempt = service.createExerciseAttempt(TestData.Exercises.EXPRESSION_DT_ID, TestData.Users.GLOBAL_STUDENT_ID, null);
        var question = service.generateQuestion(attempt.getAttemptId());
        var bankQuestion = TestData.ExpressionBank.byMetadataId(question.getQuestionMetadataId());
        var mistake = feedbackOf(service.addQuestionAnswer(interaction(question, bankQuestion.operatorAt(1))));

        // Act.
        var supplementary = service.generateSupplementaryQuestion(question.getQuestionId(), knowledgeOf(mistake));

        // Assert.
        supplementaryQuestion(supplementary);
        assertArrayEquals(new Long[] { question.getQuestionId() }, service.getExerciseAttempt(attempt.getAttemptId()).getQuestionIds());
    }

    // ---- вспомогательное ----

    private QuestionDto attemptlessQuestion(BankQuestion bankQuestion) {
        return service.generateQuestionByMetadata(bankQuestion.metadataId(), Language.ENGLISH);
    }

    private static InteractionDto interaction(QuestionDto question, long... answerIds) {
        return interaction(question, new AnswerDto[0], answerIds);
    }

    private static InteractionDto interaction(QuestionDto question, AnswerDto[] alreadyGiven, long... answerIds) {
        var fresh = LongStream.of(answerIds).mapToObj(id -> new AnswerDto(id, id, true, null));
        return new InteractionDto(question.getQuestionId(),
                Stream.concat(Arrays.stream(alreadyGiven), fresh).toArray(AnswerDto[]::new));
    }

    private FeedbackDto solveByAnswers(QuestionDto question, BankQuestion bankQuestion) {
        FeedbackDto feedback = null;
        var given = new AnswerDto[0];
        for (int step = 0; step < bankQuestion.steps(); step++) {
            feedback = feedbackOf(service.addQuestionAnswer(interaction(question, given, bankQuestion.operatorAt(step))));
            assertTrue(feedback.isCorrect(), "шаг " + step + " для " + bankQuestion.expression());
            given = feedback.getCorrectAnswers();
        }
        return feedback;
    }

    /** Сброс кэша контекста. */
    private void resetPersistenceContext() {
        entityManager.flush();
        entityManager.clear();
    }

    private FeedbackDto solveByHints(QuestionDto question) {
        var feedback = service.generateNextCorrectAnswer(question.getQuestionId()).feedback();
        while (feedback.getStepsLeft() > 0) {
            feedback = service.generateNextCorrectAnswer(question.getQuestionId()).feedback();
        }
        return feedback;
    }

    private static @NotNull FeedbackDto feedbackOf(@Nullable AnswerResultDto result) {
        return assertInstanceOf(Evaluated.class, result).feedback();
    }

    private static @NotNull FeedbackDto feedbackOf(@Nullable QuestionFeedbackDto result) {
        return assertInstanceOf(FeedbackDto.class, result);
    }

    private static @NotNull ClarificationDto clarificationOf(@Nullable Object result) {
        return assertInstanceOf(AwaitingClarification.class, result).clarification();
    }

    private static String @NotNull [] knowledgeOf(@NotNull FeedbackDto mistake) {
        return Arrays.stream(mistake.getMessages())
                .flatMap(message -> message.getKnowledge().stream())
                .filter(law -> law.isCanCreateSupplementaryQuestion())
                .map(law -> law.getName())
                .toArray(String[]::new);
    }

    private static QuestionDto supplementaryQuestion(SupplementaryQuestionDto supplementary) {
        return assertInstanceOf(SupplementaryQuestionDto.Question.class, supplementary).question();
    }

    private static InteractionDto anyAnswer(QuestionDto question) {
        var right = question instanceof MatchingQuestionDto matching ? matching.getGroups()[0].getId() : question.getAnswers()[0].getId();
        return new InteractionDto(question.getQuestionId(), Arrays.stream(question.getAnswers())
                .map(answer -> new AnswerDto(answer.getId(), right, true, null))
                .toArray(AnswerDto[]::new));
    }

    // Идентификатор варианта с этими гипотезами в заданном вопросе; без гипотез — «другая причина».
    private @Nullable Integer optionOf(long questionId, @NotNull ClarificationDto clarification, @Nullable String hypotheses) {
        var reasonings = questionDataService.getQuestion(questionId).getInteractions().getLast().getReasonings();
        return hypotheses == null ? null : clarification.options().stream()
                .filter(option -> nameOf(reasonings, option.id()).equals(hypotheses))
                .map(ClarificationDto.Option::id)
                .findFirst()
                .orElseThrow();
    }

    // Вариант уточнения называет рассуждение последнего ответа его идентификатором.
    private @NotNull Set<String> offeredHypotheses(long questionId, @NotNull ClarificationDto clarification) {
        var reasonings = questionDataService.getQuestion(questionId).getInteractions().getLast().getReasonings();
        return clarification.options().stream()
                .map(option -> nameOf(reasonings, option.id()))
                .collect(Collectors.toSet());
    }

    // Рассуждение называется своими гипотезами через « + », от внешнего допущения к вложенному.
    private static @NotNull String nameOf(@NotNull InteractionReasoningData reasoning) {
        return reasoning.getAssumptions().stream().map(Assumption::hypothesis).collect(Collectors.joining(" + "));
    }

    private static @NotNull String nameOf(@NotNull List<InteractionReasoningData> reasonings, int id) {
        return nameOf(reasonings.stream().filter(reasoning -> reasoning.getId() == id).findFirst().orElseThrow());
    }

    private @NotNull QuestionDto typeEvaluationQuestion() {
        return service.generateQuestionByMetadata(
                TestData.TypeEvaluationBank.AVERAGE_OF_GRADES_METADATA_ID, Language.ENGLISH);
    }

    /** Верный тип len(grades), затем int для total / len(grades): ошибка, которую объясняют два заблуждения. */
    private @NotNull ClarificationDto answerIntegerForTrueDivision(@NotNull QuestionDto question) {
        var lengthAsInt = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var afterLength = feedbackOf(service.addQuestionAnswer(
                new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsInt })));
        assertTrue(afterLength.isCorrect());
        var divisionAsInt = new AnswerDto(TestData.TypeEvaluationBank.DIV_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        return clarificationOf(service.addQuestionAnswer(new InteractionDto(question.getQuestionId(),
                Stream.concat(Arrays.stream(afterLength.getCorrectAnswers()), Stream.of(divisionAsInt))
                        .toArray(AnswerDto[]::new))));
    }

    private void setAnswerReaction(@NotNull String settings) {
        var exercise = entityManager.find(ExerciseEntity.class, TestData.Exercises.TYPE_EVALUATION_ID);
        try {
            exercise.setOptions(exercise.getOptions().withAnswerReaction(new ObjectMapper().readValue(settings,
                    AnswerReactionSettings.class)));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
        entityManager.flush();
    }

    /** Упражнение выражений из этапов статической стратегии с тем же содержанием и заданным числом вопросов. */
    private void setExpressionStages(int... numbersOfQuestions) {
        var exercise = entityManager.find(ExerciseEntity.class, TestData.Exercises.EXPRESSION_DT_ID);
        var content = exercise.getStages().getFirst();
        exercise.setStages(Arrays.stream(numbersOfQuestions)
                .mapToObj(numberOfQuestions -> new ExerciseStageData(TestData.Exercises.STRATEGY_ID,
                        numberOfQuestions, content.getComplexity(), content.getLaws(), content.getConcepts(), content.getSkills()))
                .toList());
        entityManager.flush();
    }

    private @NotNull AttemptQuestionInteractionData lastInteraction(long attemptId) {
        return attemptDataService.getAttemptWithQuestions(attemptId).questions().getLast().interactions().getLast();
    }

    private @NotNull QuestionDto gradeCountQuestion(long attemptId) {
        var question = service.generateQuestion(attemptId);
        assertEquals(TestData.TypeEvaluationBank.GRADE_COUNT_METADATA_ID, question.getQuestionMetadataId());
        return question;
    }

    private @NotNull AnswerResultDto answerProductAfterConfirmingLength(@NotNull QuestionDto question) {
        var lengthAsInt = new AnswerDto(TestData.TypeEvaluationBank.LEN_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        var afterLength = service.addQuestionAnswer(
                new InteractionDto(question.getQuestionId(), new AnswerDto[] { lengthAsInt }));
        var clarification = clarificationOf(afterLength);
        var accepted = service.answerClarification(new ClarificationAnswerDto(question.getQuestionId(),
                clarification.interactionId(), optionOf(question.getQuestionId(), clarification, "rule")));
        return answerProductAsInteger(question, accepted.feedback());
    }

    private @NotNull AnswerResultDto answerProductAsInteger(@NotNull QuestionDto question, @NotNull FeedbackDto accepted) {
        var productAsInt = new AnswerDto(TestData.TypeEvaluationBank.MUL_SLOT, TestData.TypeEvaluationBank.INT_TYPE, true, null);
        return service.addQuestionAnswer(new InteractionDto(question.getQuestionId(),
                Stream.concat(Arrays.stream(accepted.getCorrectAnswers()), Stream.of(productAsInt))
                        .toArray(AnswerDto[]::new)));
    }

    private @NotNull List<String> answeredClarifications(long questionId) {
        return questionDataService.getQuestion(questionId).getInteractions().stream()
                .filter(interaction -> interaction.getClarification() != null && interaction.getClarification().isAnswered())
                .map(interaction -> {
                    var chosen = interaction.getClarification().chosenReasoning();
                    return chosen == null ? null : nameOf(interaction.getReasonings(), chosen);
                })
                .toList();
    }

    private @NotNull List<String> recordedHypotheses(long questionId) {
        return questionDataService.getQuestion(questionId).getInteractions().stream()
                .flatMap(interaction -> interaction.getReasonings().stream())
                .filter(reasoning -> !reasoning.getAssumptions().isEmpty())
                .map(reasoning -> nameOf(reasoning) + ":" + reasoning.isCorrect())
                .toList();
    }

    private static void assertAnswerIds(FeedbackDto feedback, long... expected) {
        assertArrayEquals(expected, Arrays.stream(feedback.getCorrectAnswers())
                .mapToLong(answer -> answer.getAnswer()[0])
                .toArray());
        assertTrue(Arrays.stream(feedback.getCorrectAnswers())
                .allMatch(answer -> answer.getAnswer()[0].equals(answer.getAnswer()[1])));
    }

    private static void assertSingleMessage(FeedbackDto feedback, FeedbackDto.MessageType type) {
        assertEquals(1, feedback.getMessages().length);
        assertEquals(type, feedback.getMessages()[0].getType());
        assertFalse(feedback.getMessages()[0].getMessage().isBlank());
    }
}
