package org.vstu.compprehension.strategies;

import lombok.extern.log4j.Log4j2;
import lombok.val;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.enums.InteractionType;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.enums.RoleInExercise;
import org.vstu.compprehension.service.BktService;
import org.vstu.compprehension.frontend.dto.ExerciseSkillDto;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionInteractionData;
import org.vstu.compprehension.businesslogic.QuestionRequest;
import org.vstu.compprehension.businesslogic.Skill;
import org.vstu.compprehension.businesslogic.SkillMasteryState;
import org.vstu.compprehension.bkt.grpc.SkillState;
import org.vstu.compprehension.businesslogic.domains.Domain;
import org.vstu.compprehension.businesslogic.domains.DomainBase;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.strategies.GradingStrategy;
import org.vstu.compprehension.businesslogic.strategies.StrategyOptions;
import org.vstu.compprehension.businesslogic.strategies.LearningStrategyBase;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.vstu.compprehension.businesslogic.strategies.AnswerAccuracy;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;
import org.vstu.compprehension.data.exercise.ExerciseStageData;

@Log4j2
public class BktStrategy extends LearningStrategyBase implements GradingStrategy {

    private final BktService bktService;
    private final DomainFactory domainFactory;
    private final StrategyOptions options;

    @Autowired
    public BktStrategy(BktService bktService, DomainFactory domainFactory) {
        this.bktService = bktService;
        this.domainFactory = domainFactory;
        this.options = StrategyOptions.builder()
                .visibleToUser(true)
                .build();
    }

    @NotNull
    @Override
    public String getStrategyId() {
        return "BktStrategy";
    }

    @NotNull
    @Override
    public String getDisplayName(Language language) {
        if (language == Language.RUSSIAN) {
            return "Стратегия на основе BKT";
        }
        return "BKT based strategy";
    }

    @Nullable
    @Override
    public String getDescription(Language language) {
        if (language == Language.RUSSIAN) {
            return "Модель BKT обновляет прогноз верного ответа по целевым навыкам после каждого ответа студента.";
        }
        return "BKT updates the predicted probability of a correct answer for target skills after each student response.";
    }

    @NotNull
    @Override
    public StrategyOptions getOptions() {
        return options;
    }

    @Override
    public @NotNull QuestionRequest generateQuestionRequest(@NotNull AttemptStageData stage) {
        val attempt = stage.getAttempt();
        val domain = domainFactory.getDomain(attempt.exercise().domainId());

        val stageTargetSkills = getTargetSkills(stage.getStage());

        val userId = attempt.userId();

        val questionTargetSkillsNames =
                bktService.chooseBestQuestion(domain.getDomainId(), userId, stageTargetSkills);
        val questionTargetSkills = questionTargetSkillsNames.stream()
                .map(domain::getSkill)
                .toList();

        QuestionRequest qr = initQuestionRequest(stage, domain);

        if (!questionTargetSkills.isEmpty()) {

            // Заменяем Target-skills на список от BKT
            val denied = new HashSet<>(qr.getDeniedSkills());
            Set<Skill> allowed = new HashSet<>();
            allowed.addAll(qr.getAllowedSkills());
            allowed.addAll(getExerciseStageSkillsWithImplied(stage.getStage().getSkills(), domain, RoleInExercise.TARGETED));
            questionTargetSkills.forEach(allowed::remove);
            denied.forEach(allowed::remove);

            qr = qr.toBuilder()
                    .targetSkills(questionTargetSkills)
                    .allowedSkills(List.copyOf(allowed))
                    .build();
        }

        return adjustQuestionRequest(qr, stage);
    }

    @Override
    public @NotNull Decision decide(@NotNull AttemptStageData stage) {
        var attempt = stage.getAttempt();
        var targets = getTargetSkills(stage.getStage());
        if (targets.isEmpty()) {
            return Decision.CONTINUE;
        }
        var mastered = bktService.getSkillStates(attempt.exercise().domainId(), attempt.userId(), targets).stream()
                .filter(state -> SkillMasteryState.fromValue(state.getState()) == SkillMasteryState.MASTERED)
                .map(SkillState::getSkill)
                .collect(Collectors.toSet());
        return mastered.containsAll(targets) ? Decision.FINISH : Decision.CONTINUE;
    }

    @Override
    public float grade(@NotNull ExerciseAttemptWithQuestionsData attempt) {
        var domain = (DomainBase) domainFactory.getDomain(attempt.exercise().domainId());
        var stages = attempt.exercise().stages();
        var targets = stages.stream().map(this::getTargetSkills).toList();
        var skills = targets.stream().flatMap(Collection::stream).distinct().toList();
        var states = skills.isEmpty() ? List.<SkillState>of()
                : bktService.getSkillStates(domain.getDomainId(), attempt.userId(), skills);
        var bySkill = states.stream().collect(Collectors.toMap(SkillState::getSkill, state -> state));
        int[] answered = new int[stages.size()];
        float[] points = new float[stages.size()];
        for (var question : attempt.questions()) {
            var index = question.stageIndex();
            if (index == null || question.interactions().isEmpty()) {
                continue;
            }
            answered[index]++;
            // Ожидаемая корректность по target-навыкам вопроса
            double expected = 1.0; // вопрос без target-умений
            if (question.metadata() != null && question.metadata().skillBits() != null) {
                // Без прогноза сохраняем балл за верные шаги. Нулевой прогноз учитываем наравне с остальными.
                expected = domain.skillsFromBitmask(question.metadata().skillBits()).stream()
                        .flatMap(skill -> skill.getClosestVisibleParents().stream()) // BKT учитывает только главные навыки
                        .map(Skill::getName)
                        .filter(targets.get(index)::contains)
                        .map(bySkill::get)
                        .filter(Objects::nonNull)
                        .mapToDouble(SkillState::getCorrectPrediction)
                        .min().orElse(1.0);
            }
            float accuracy = AnswerAccuracy.scoreQuestion(question);
            points[index] += accuracy == 1f ? 1f : (float) expected * accuracy;
        }

        float score = 0;
        int planned = 0;
        for (int i = 0; i < stages.size(); i++) {
            int limit = stages.get(i).getNumberOfQuestions();
            planned += limit;
            if (attempt.completedStages().contains(i)) {
                points[i] += Math.max(0, limit - answered[i]); // Считаем, что все не выданные вопросы решены верно
            }
            score += Math.min(points[i], limit);
        }
        return score / planned;
    }

    @Override
    public void observeAnswer(@NotNull AttemptStageData stage, @NotNull AttemptQuestionInteractionData answered) {
        if (answered.type() != InteractionType.SEND_RESPONSE) {
            return;
        }
        var exerciseAttempt = stage.getAttempt();
        var domain = domainFactory.getDomain(exerciseAttempt.exercise().domainId());
        Set<String> observedSkills = new HashSet<>(answered.isCorrect() ? answered.appliedKnowledge() : answered.violatedKnowledge());
        val engagedSkills = calculateEngagedSkills(domain, observedSkills, answered.isCorrect())
                .stream()
                .map(Skill::getName)
                .toList();
        if (engagedSkills.isEmpty()) {
            return;
        }
        bktService.updateBktRoster(
                domain.getDomainId(),
                exerciseAttempt.userId(),
                answered.isCorrect(),
                engagedSkills
        );
    }

    private @NotNull List<String> getTargetSkills(@NotNull ExerciseStageData stage) {
        return stage
                .getSkills()
                .stream()
                .filter(skill -> skill.getKind().equals(RoleInExercise.TARGETED))
                .map(ExerciseSkillDto::getName)
                .distinct()
                .toList();
    }

    /**
     * Вычисляет навыки, которые считаются задействованными (примененными/нарушенными)
     * студентом при выборе ответа.
     * Некоторые навыки считаются примененными/нарушенными,
     * даже если в узел дерева с этим навыком интерпретатор не заходил
     * @param domain Домен
     * @param observedSkills Список наблюдаемых, в ответе студента, навыков (например, из трассы интерпретатора)
     * @param isCorrect Корректен ли ответ студента
     * @return Список задействованных навыков
     */
    private @NotNull List<Skill> calculateEngagedSkills(@NotNull Domain domain, @NotNull Set<String> observedSkills, boolean isCorrect) {
        // TODO: логика работы этого метода привязана к дереву и связи между навыками
        //  должны строиться на уровне редактора деревьев, потом просто импортироваться
        //  вместе с деревом, запрашиваться у домена и использоваться.
        //  Но редактор пока этого не поддерживает (и не понятно, когда его доработают),
        //  поэтому пока захардкодил связи между навыками тут для домена выражений
        if (!domain.getDomainId().equals("expression_dt")) {
            return observedSkills.stream().sorted().map(domain::getSkill).filter(Objects::nonNull).toList();
        }
        return observedSkills
                .stream()
                .distinct()
                .flatMap(skill -> switch (skill) {
                    // 1 (номер на схеме дерева)
                    case "central_operand_needed" -> Stream.of("central_operand_needed");

                    // 2
                    case "is_central_operand_evaluated" -> isCorrect ?
                            Stream.of("is_central_operand_evaluated") :
                            Stream.of("is_central_operand_evaluated", "central_operand_needed");

                    // 3
                    case "nearest_operand_needed",
                         "left_operand_needed",
                         "right_operand_needed" -> Stream.of("nearest_operand_needed");

                    // 4
                    case "competing_operator_present",
                         "left_competing_operator_present",
                         "right_competing_operator_present" -> Stream.of("competing_operator_present");

                    // 5
                    case "current_operator_enclosed",
                         "left_operator_enclosed",
                         "right_operator_enclosed" -> Stream.of("current_operator_enclosed");

                    // 6
                    case "order_determined_by_parentheses",
                         "is_current_parenthesized_left_not",
                         "is_current_parenthesized_right_not",
                         "is_left_parenthesized_current_not",
                         "is_right_parenthesized_current_not" -> isCorrect ?
                            Stream.of("order_determined_by_parentheses") :
                            Stream.of("order_determined_by_parentheses", "competing_operator_present", "nearest_operand_needed");

                    // 7
                    case "order_determined_by_precedence",
                         "left_competing_to_right_precedence",
                         "right_competing_to_left_precedence" ->  isCorrect ?
                            Stream.of("order_determined_by_precedence", "order_determined_by_parentheses") :
                            Stream.of("order_determined_by_precedence", "order_determined_by_parentheses", "current_operator_enclosed", "competing_operator_present", "nearest_operand_needed");

                    // 8
                    case "associativity_without_opposing_operand",
                         "associativity_without_left_opposing_operand",
                         "associativity_without_right_opposing_operand" -> isCorrect ?
                            Stream.of("associativity_without_opposing_operand") :
                            Stream.of("associativity_without_opposing_operand", "order_determined_by_precedence", "order_determined_by_parentheses", "current_operator_enclosed", "competing_operator_present", "nearest_operand_needed");

                    // 9, 10
                    case "order_determined_by_associativity",
                         "left_competing_to_right_associativity" -> isCorrect ?
                            Stream.of("left_competing_to_right_associativity", "right_competing_to_left_associativity", "associativity_without_opposing_operand", "order_determined_by_precedence", "order_determined_by_parentheses") :
                            Stream.of("left_competing_to_right_associativity", "right_competing_to_left_associativity", "order_determined_by_precedence", "order_determined_by_parentheses", "current_operator_enclosed", "competing_operator_present", "nearest_operand_needed");
                    // 9, 10
                    case "right_competing_to_left_associativity" -> isCorrect ?
                            Stream.of("right_competing_to_left_associativity", "associativity_without_opposing_operand", "order_determined_by_precedence", "order_determined_by_parentheses") :
                            Stream.of("right_competing_to_left_associativity", "order_determined_by_precedence", "order_determined_by_parentheses", "current_operator_enclosed", "competing_operator_present", "nearest_operand_needed");

                    // 11
                    case "strict_order_operators_present",
                         "expression_strict_order_operators_present",
                         "earlyfinish_strict_order_operators_present" -> Stream.of("strict_order_operators_present");

                    // 12
                    case "is_current_operator_strict_order",
                         "is_current_operator_strict_order_while_solving",
                         "is_current_operator_strict_order_while_earlyfinish" -> Stream.of("is_current_operator_strict_order", "strict_order_first_operand_to_be_evaluated", "should_strict_order_current_operand_be_omitted", "no_omitted_operands_despite_strict_order", "is_first_operand_of_strict_order_operator_fully_evaluated");

                    // 13
                    case "strict_order_first_operand_to_be_evaluated",
                         "strict_order_first_operand_to_be_evaluated_while_solving",
                         "strict_order_first_operand_to_be_evaluated_while_earlyfinish" -> Stream.of("strict_order_first_operand_to_be_evaluated", "should_strict_order_current_operand_be_omitted", "no_omitted_operands_despite_strict_order", "is_first_operand_of_strict_order_operator_fully_evaluated");

                    // 14
                    case "is_first_operand_of_strict_order_operator_fully_evaluated" -> isCorrect ?
                            Stream.of("is_first_operand_of_strict_order_operator_fully_evaluated", "strict_order_first_operand_to_be_evaluated", "should_strict_order_current_operand_be_omitted", "no_omitted_operands_despite_strict_order") :
                            Stream.of("is_first_operand_of_strict_order_operator_fully_evaluated", "strict_order_first_operand_to_be_evaluated", "is_current_operator_strict_order", "strict_order_operators_present");

                    // 15
                    case "no_omitted_operands_despite_strict_order",
                         "no_omitted_operands_despite_strict_order_while_solving",
                         "no_omitted_operands_despite_strict_order_while_earlyfinish" -> Stream.of("no_omitted_operands_despite_strict_order", "strict_order_first_operand_to_be_evaluated", "should_strict_order_current_operand_be_omitted");

                    // 16
                    case "should_strict_order_current_operand_be_omitted",
                         "should_strict_order_current_operand_be_omitted_while_solving",
                         "should_strict_order_current_operand_be_omitted_while_earlyfinish" -> isCorrect ?
                            Stream.of("should_strict_order_current_operand_be_omitted", "no_omitted_operands_despite_strict_order", "strict_order_first_operand_to_be_evaluated") :
                            Stream.of("should_strict_order_current_operand_be_omitted", "no_omitted_operands_despite_strict_order", "strict_order_first_operand_to_be_evaluated", "is_current_operator_strict_order", "strict_order_operators_present");

                    // 17
                    case "are_central_operands_strict_order" -> Stream.of("are_central_operands_strict_order");

                    // 18
                    case "no_current_in_many_central_operands" -> Stream.of("no_current_in_many_central_operands");

                    // 19
                    case "no_comma_in_central_operands" -> Stream.of("no_comma_in_central_operands");

                    // 20
                    case "previous_central_operands_are_unevaluated" -> isCorrect ?
                            Stream.of("previous_central_operands_are_unevaluated") :
                            Stream.of("previous_central_operands_are_unevaluated", "no_comma_in_central_operands", "no_current_in_many_central_operands", "are_central_operands_strict_order");

                    default -> Stream.of();
                })
                .distinct()
                .map(domain::getSkill)
                .filter(Objects::nonNull)
                .toList();
    }
}
