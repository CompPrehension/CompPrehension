package org.vstu.compprehension.strategies;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.vstu.compprehension.businesslogic.DomainItemFlag;
import org.vstu.compprehension.businesslogic.Law;
import org.vstu.compprehension.businesslogic.Skill;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.domains.ProgrammingLanguageExpressionDTDomain;
import org.vstu.compprehension.businesslogic.domains.ProgrammingLanguageExpressionDomain;
import org.vstu.compprehension.businesslogic.domains.TypeEvaluationDTDomain;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;
import org.vstu.compprehension.data.exercise.ExerciseOptionsData;
import org.vstu.compprehension.data.exercise.ExerciseStageData;
import org.vstu.compprehension.data.exercise.reaction.AnswerReactionSettings;
import org.vstu.compprehension.data.exerciseattempt.AttemptExerciseData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionInteractionData;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.enums.InteractionType;
import org.vstu.compprehension.frontend.dto.ExerciseLawDto;
import org.vstu.compprehension.frontend.dto.ExerciseSkillDto;
import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;
import org.vstu.compprehension.infrastructure.TestData;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.vstu.compprehension.enums.RoleInExercise.FORBIDDEN;
import static org.vstu.compprehension.enums.RoleInExercise.PERMITTED;
import static org.vstu.compprehension.enums.RoleInExercise.TARGETED;

class GradeConfidenceBaseStrategyTest extends AbstractIntegrationTest {

    @Autowired private @NotNull GradeConfidenceBaseStrategy strategy;
    @Autowired private @NotNull DomainFactory domainFactory;

    /** Практика одного навыка на разных этапах пополняет общую историю освоения. */
    @Test
    void skillPracticeAcrossStagesCountsTowardsOneTarget() {
        // Arrange.
        var skill = "numeric_result_type";
        var targets = List.of(new ExerciseSkillDto(skill, TARGETED));
        var stages = List.of(
                ExerciseStageData.builder().strategyId("StaticStrategy").skills(targets).build(),
                ExerciseStageData.builder().strategyId(strategy.getStrategyId()).skills(targets).build());
        var exercise = new AttemptExerciseData(TypeEvaluationDTDomain.DOMAIN_ID, stages, List.of(),
                strategy.getStrategyId(), AnswerReactionSettings.DEFAULT);
        var questions = List.of(
                new AttemptQuestionData(1, null, null, null, 0, List.of(correctAnswer(1, skill))),
                new AttemptQuestionData(2, null, null, null, 1, List.of(correctAnswer(2, skill), correctAnswer(3, skill))));
        var attempt = new ExerciseAttemptWithQuestionsData(1, TestData.Users.GLOBAL_STUDENT_ID, exercise, questions, Set.of(0));

        // Act.
        var grade = strategy.grade(attempt);

        // Assert.
        assertEquals(1f, grade);
        assertEquals(Decision.CONTINUE, strategy.decide(new AttemptStageData(attempt, 1)));
    }

    /** Верное определение типа произведения даёт баллы за арифметику, но не за деление. */
    @Test
    void correctProductOnlyCountsTowardsThePracticedSkill() {
        // Arrange.
        var question = new AttemptQuestionData(1, "grade_count", null, null, 0,
                List.of(correctAnswer(1, "length_applicability"), correctAnswer(2, "numeric_result_type")));
        var arithmetic = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .skills(List.of(new ExerciseSkillDto("numeric_result_type", TARGETED))).build();
        var division = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .skills(List.of(new ExerciseSkillDto("true_division_result", TARGETED))).build();

        // Act.
        var productGrade = strategy.grade(attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, arithmetic, List.of(question)).getAttempt());
        var divisionGrade = strategy.grade(attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, division, List.of(question)).getAttempt());

        // Assert.
        assertEquals(4f / 9, productGrade, 0.00001f);
        assertEquals(0f, divisionGrade);
    }

    /** Подсказки не дают баллов и не заменяют самостоятельную практику для завершения этапа. */
    @Test
    void hintsDoNotCountTowardsSkillMastery() {
        // Arrange.
        var skill = "numeric_result_type";
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId()).numberOfQuestions(5)
                .skills(List.of(new ExerciseSkillDto(skill, TARGETED))).build();
        var questions = new ArrayList<AttemptQuestionData>();
        for (int id = 1; id <= 3; id++) {
            var hint = new AttemptQuestionInteractionData(id, 1, InteractionType.REQUEST_CORRECT_ANSWER, 0,
                    true, List.of(), List.of(skill), null);
            questions.add(new AttemptQuestionData(id, null, null, null, 0, List.of(hint)));
        }
        var hintsOnly = attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, stage, List.copyOf(questions));
        questions.add(new AttemptQuestionData(4, null, null, null, 0, List.of(correctAnswer(4, skill))));
        var withAnswer = attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, stage, questions);

        // Act.
        var afterHints = strategy.grade(hintsOnly.getAttempt());
        var afterAnswer = strategy.grade(withAnswer.getAttempt());

        // Assert.
        assertEquals(0f, afterHints);
        assertEquals(Decision.CONTINUE, strategy.decide(hintsOnly));
        assertEquals(4f / 9, afterAnswer, 0.00001f);
        assertEquals(Decision.CONTINUE, strategy.decide(withAnswer));
    }

    /** Ошибки после возврата к первому вопросу входят в последние три применения навыка. */
    @Test
    void returningToAnEarlierQuestionKeepsRecentMistakesInTheGrade() {
        // Arrange.
        var skill = "numeric_result_type";
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId()).numberOfQuestions(5)
                .skills(List.of(new ExerciseSkillDto(skill, TARGETED))).build();
        var second = new AttemptQuestionData(2, null, null, null, 0, List.of(correctAnswer(1, skill)));
        var third = new AttemptQuestionData(3, null, null, null, 0, List.of(correctAnswer(2, skill)));
        var first = new AttemptQuestionData(1, null, null, null, 0, List.of(
                new AttemptQuestionInteractionData(3, 1, InteractionType.SEND_RESPONSE, 1, false, List.of(skill), List.of(), null),
                new AttemptQuestionInteractionData(4, 2, InteractionType.SEND_RESPONSE, 1, false, List.of(skill), List.of(), null),
                correctAnswer(5, skill)));
        var attempt = attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, stage, List.of(first, second, third));

        // Act.
        var result = strategy.grade(attempt.getAttempt());

        // Assert.
        assertEquals(4f / 9, result, 0.00001f);
        assertEquals(Decision.CONTINUE, strategy.decide(attempt));
    }

    /** Для досрочного завершения нужна практика по каждой цели этапа, разрешённые навыки необязательны. */
    @Test
    void earlyCompletionRequiresEnoughPracticeForEachTargetSkill() {
        // Arrange.
        var questions = List.of(
                new AttemptQuestionData(1, null, null, null, 0, List.of(correctAnswer(1, "numeric_result_type"))),
                new AttemptQuestionData(2, null, null, null, 0, List.of(correctAnswer(2, "numeric_result_type"))),
                new AttemptQuestionData(3, null, null, null, 0, List.of(correctAnswer(3, "numeric_result_type"),
                        correctAnswer(4, "length_applicability"))));
        var arithmetic = new ExerciseSkillDto("numeric_result_type", TARGETED);
        var singleTarget = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .skills(List.of(arithmetic, new ExerciseSkillDto("length_applicability", PERMITTED))).build();
        var bothTargets = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .skills(List.of(arithmetic, new ExerciseSkillDto("length_applicability", TARGETED))).build();

        var mastered = attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, singleTarget, questions);
        var practicing = attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, bothTargets, questions);

        // Act & Assert.
        assertEquals(1f, strategy.grade(mastered.getAttempt()));
        assertEquals(Decision.FINISH, strategy.decide(mastered));
        assertEquals(13f / 18, strategy.grade(practicing.getAttempt()), 0.00001f);
        assertEquals(Decision.CONTINUE, strategy.decide(practicing));
    }

    /** После пропуска студент получает вопрос на неизученный навык с учётом ограничений банка. */
    @Test
    void skippedQuestionPreservesWeakSkillAndBankRestrictions() {
        // Arrange.
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .skills(List.of(new ExerciseSkillDto("order_determined_by_precedence", TARGETED),
                        new ExerciseSkillDto("is_central_operand_evaluated", TARGETED),
                        new ExerciseSkillDto("nearest_operand_needed", FORBIDDEN)))
                .laws(List.of(new ExerciseLawDto("error_base_higher_precedence_left", TARGETED))).build();
        var precedence = new AttemptQuestionInteractionData(1, 1, InteractionType.SEND_RESPONSE, 0, true,
                List.of(), List.of("left_competing_to_right_precedence", "right_competing_to_left_precedence"), null);
        var answered = new AttemptQuestionData(1, null, null, null, 0, List.of(precedence));
        var skipped = new AttemptQuestionData(2, null, null, null, 0, List.of());
        var attempt = attemptStage(ProgrammingLanguageExpressionDTDomain.DOMAIN_ID, stage, List.of(answered, skipped));

        // Act.
        var request = strategy.generateQuestionRequest(attempt);

        // Assert.
        assertEquals(2f / 9, request.getComplexity(), 0.00001f);
        assertEquals(List.of("is_central_operand_evaluated"), request.getTargetSkills().stream().map(Skill::getName).toList());
        assertEquals(List.of("left_operand_needed", "nearest_operand_needed", "right_operand_needed"),
                request.getDeniedSkills().stream().map(Skill::getName).sorted().toList());
        assertEquals(List.of("error_base_higher_precedence_left"), request.getTargetLaws().stream().map(Law::getName).toList());
    }

    /** Без явных целей этап завершается после освоения всех доступных преподавателю навыков. */
    @Test
    void visibleSkillsAreEnoughToFinishAStageWithoutExplicitTargets() {
        // Arrange.
        var domain = domainFactory.getDomain(ProgrammingLanguageExpressionDTDomain.DOMAIN_ID);
        var visible = domain.getKnowledge().stream().map(Skill.class::cast)
                .filter(skill -> skill.hasFlag(DomainItemFlag.VISIBLE_TO_TEACHER)).map(Skill::getName).toList();
        var answers = List.of(
                new AttemptQuestionInteractionData(1, 1, InteractionType.SEND_RESPONSE, 2, true, List.of(), visible, null),
                new AttemptQuestionInteractionData(2, 2, InteractionType.SEND_RESPONSE, 1, true, List.of(), visible, null),
                new AttemptQuestionInteractionData(3, 3, InteractionType.SEND_RESPONSE, 0, true, List.of(), visible, null));
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId()).build();
        var question = new AttemptQuestionData(1, null, null, null, 0, answers);
        var attempt = attemptStage(domain.getDomainId(), stage, List.of(question));

        // Act.
        var result = strategy.grade(attempt.getAttempt());

        // Assert.
        assertEquals(1f, result);
        assertEquals(Decision.FINISH, strategy.decide(attempt));
    }

    /** Ошибка в одном сравнении приоритетов сохраняется, даже если другое сравнение в том же ответе верно. */
    @Test
    void failedComparisonCountsAsOneErrorForTheParentSkill() {
        // Arrange.
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .skills(List.of(new ExerciseSkillDto("order_determined_by_precedence", TARGETED),
                        new ExerciseSkillDto("central_operand_needed", TARGETED))).build();
        var missed = List.of("left_competing_to_right_precedence");
        var applied = List.of("right_competing_to_left_precedence");
        var answers = List.of(
                new AttemptQuestionInteractionData(1, 1, InteractionType.SEND_RESPONSE, 1, false, missed, applied, null),
                new AttemptQuestionInteractionData(2, 2, InteractionType.SEND_RESPONSE, 1, false, missed, applied, null),
                new AttemptQuestionInteractionData(3, 3, InteractionType.SEND_RESPONSE, 1, false, missed, applied, null));
        var question = new AttemptQuestionData(1, null, null, null, 0, answers);
        var attempt = attemptStage(ProgrammingLanguageExpressionDTDomain.DOMAIN_ID, stage, List.of(question));

        // Act.
        var request = strategy.generateQuestionRequest(attempt);

        // Assert.
        assertEquals(0f, request.getComplexity());
        assertEquals(List.of("order_determined_by_precedence"), request.getTargetSkills().stream().map(Skill::getName).toList());
    }

    /** При упрощении после серии ошибок попутные навыки не становятся целями этапа. */
    @Test
    void repeatedErrorsKeepTheFocusOnTargetSkills() {
        // Arrange.
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .skills(List.of(new ExerciseSkillDto("numeric_result_type", TARGETED),
                        new ExerciseSkillDto("true_division_result", TARGETED),
                        new ExerciseSkillDto("length_applicability", PERMITTED),
                        new ExerciseSkillDto("negation_result", FORBIDDEN))).build();
        var mistakes = List.of("numeric_result_type", "length_applicability", "negation_result");
        var answers = List.of(
                new AttemptQuestionInteractionData(1, 1, InteractionType.SEND_RESPONSE, 1, false, mistakes, List.of(), null),
                new AttemptQuestionInteractionData(2, 2, InteractionType.SEND_RESPONSE, 1, false, mistakes, List.of(), null),
                new AttemptQuestionInteractionData(3, 3, InteractionType.SEND_RESPONSE, 1, false, mistakes, List.of(), null));
        var question = new AttemptQuestionData(1, null, null, null, 0, answers);
        var attempt = attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, stage, List.of(question));

        // Act.
        var request = strategy.generateQuestionRequest(attempt);

        // Assert.
        assertEquals(List.of("numeric_result_type"), request.getTargetSkills().stream().map(Skill::getName).toList());
    }

    /** В домене с законами после отработки приоритета слева следующая цель — приоритет справа. */
    @Test
    void unpracticedLawBecomesTheNextTarget() {
        // Arrange.
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId())
                .laws(List.of(new ExerciseLawDto("error_base_higher_precedence_left", TARGETED),
                        new ExerciseLawDto("error_base_higher_precedence_right", TARGETED))).build();
        var answered = new AttemptQuestionData(1, null, null, null, 0,
                List.of(correctAnswer(1, "error_base_higher_precedence_left")));
        var attempt = attemptStage(ProgrammingLanguageExpressionDomain.DOMAIN_ID, stage, List.of(answered));

        // Act.
        var request = strategy.generateQuestionRequest(attempt);

        // Assert.
        assertEquals(2f / 9, request.getComplexity(), 0.00001f);
        assertEquals(List.of("error_base_higher_precedence_right"), request.getTargetLaws().stream().map(Law::getName).toList());
    }

    /** Если все навыки запрещены, этап не даёт баллов и не завершается досрочно. */
    @Test
    void allSkillsForbiddenLeavesNoTargets() {
        // Arrange.
        var forbidden = domainFactory.getDomain(TypeEvaluationDTDomain.DOMAIN_ID).getKnowledge().stream()
                .map(skill -> new ExerciseSkillDto(skill.getName(), FORBIDDEN)).toList();
        var stage = ExerciseStageData.builder().strategyId(strategy.getStrategyId()).skills(forbidden).build();
        var attempt = attemptStage(TypeEvaluationDTDomain.DOMAIN_ID, stage, List.of());

        // Act.
        var result = strategy.grade(attempt.getAttempt());
        var request = strategy.generateQuestionRequest(attempt);

        // Assert.
        assertEquals(0f, result);
        assertEquals(Decision.CONTINUE, strategy.decide(attempt));
        assertEquals(0f, request.getComplexity());
        assertEquals(List.of(), request.getTargetSkills());
    }

    private static @NotNull AttemptStageData attemptStage(@NotNull String domainId, @NotNull ExerciseStageData stage,
                                                           @NotNull List<AttemptQuestionData> questions) {
        var exercise = new AttemptExerciseData(domainId, List.of(stage), List.of(), ExerciseOptionsData.ACCURACY_GRADING, AnswerReactionSettings.DEFAULT);
        var attempt = new ExerciseAttemptWithQuestionsData(1, TestData.Users.GLOBAL_STUDENT_ID, exercise, questions, Set.of());
        return new AttemptStageData(attempt, 0);
    }

    private static @NotNull AttemptQuestionInteractionData correctAnswer(int order, @NotNull String applied) {
        return new AttemptQuestionInteractionData(order, order, InteractionType.SEND_RESPONSE, 0, true,
                List.of(), List.of(applied), null);
    }
}
