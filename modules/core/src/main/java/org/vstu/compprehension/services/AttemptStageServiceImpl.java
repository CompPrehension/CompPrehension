package org.vstu.compprehension.services;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategy;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategyFactory;
import org.vstu.compprehension.businesslogic.strategies.StrategyDecision;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionData;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.repositories.data.ExerciseAttemptDataRepository;
import org.vstu.compprehension.repositories.data.InteractionDataRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
class AttemptStageServiceImpl implements AttemptStageService {
    private final AbstractStrategyFactory strategyFactory;
    private final ExerciseAttemptDataRepository attempts;
    private final InteractionDataRepository interactions;
    private final @NotNull ExerciseAttemptDataService exerciseAttemptService;

    // Когда пройдены все этапы, вопросы, которые студент запрашивает сверх плана, задаются для последнего.
    public @NotNull AttemptStageData findCurrentStage(long attemptId) {
        var stages = toStages(attempts.getAttemptWithQuestions(attemptId));
        return stages.stream()
                .filter(stage -> !isPassed(stage))
                .findFirst()
                .orElse(stages.getLast());
    }

    // Оценка этапа весит столько, сколько вопросов на него запланировано; этап, где вопросов ещё не было, оценён нулём.
    public @NotNull StrategyDecision gradeAndDecide(long attemptId, long interactionId) {
        var current = attempts.getAttemptWithQuestions(attemptId, List.of(interactionId));
        var passed = new HashMap<>(current.passedStageGrades());
        var grade = evaluateStages(current, Set.of(interactionId), passed);
        int stageCount = current.exercise().stages().size();

        // Уточнения, оставшиеся без ответа, учитываем один раз перед публикацией итоговой оценки.
        var unanswered = passed.size() == stageCount
                ? attempts.findUnansweredInteractionIds(attemptId, interactionId) : List.<Long>of();
        if (!unanswered.isEmpty()) {
            var evaluating = new ArrayList<>(unanswered);
            evaluating.add(interactionId);
            grade = evaluateStages(attempts.getAttemptWithQuestions(attemptId, evaluating), Set.copyOf(unanswered), passed);
        }
        var result = new StrategyDecision(grade, passed.size() == stageCount ? Decision.FINISH : Decision.CONTINUE);
        // До учёта пропусков стратегия должна видеть только оценки, зафиксированные до этого ответа.
        exerciseAttemptService.saveProgress(attemptId, result, passed);
        for (long id : unanswered) {
            interactions.saveDecision(id, result.decision());
        }
        return result;
    }

    private float evaluateStages(@NotNull ExerciseAttemptWithQuestionsData attempt,
                                 @NotNull Set<Long> newAnswers, @NotNull Map<Integer, Float> passed) {
        float weightedGrade = 0;
        int plannedQuestions = 0;
        for (var stage : toStages(attempt)) {
            int planned = stage.getStage().getNumberOfQuestions();
            plannedQuestions += planned;
            if (stage.getQuestions().isEmpty()) {
                continue;
            }

            var strategy = findStrategy(stage);
            boolean changed = false;
            boolean completedQuestion = false;
            for (var question : stage.getQuestions()) {
                for (var answer : question.interactions()) {
                    if (newAnswers.contains(answer.interactionId())) {
                        strategy.observeAnswer(stage, answer);
                        changed = true;
                        completedQuestion |= question.isCompleted();
                    }
                }
            }

            // Изменение тех же навыков на другом этапе не пересматривает уже пройденный этап.
            boolean alreadyPassed = attempt.passedStageGrades().containsKey(stage.getIndex());
            if (alreadyPassed && !changed) {
                weightedGrade += passed.get(stage.getIndex()) * planned;
                continue;
            }

            // После учёта пропусков тот же завершённый вопрос ещё допускает досрочный переход,
            // но новые наблюдения могут изменить предварительное решение стратегии.
            boolean canFinishEarly = completedQuestion || passed.containsKey(stage.getIndex());
            var result = strategy.evaluate(stage, canFinishEarly);
            weightedGrade += result.grade() * planned;
            if (alreadyPassed || completedCount(stage) >= planned
                    || canFinishEarly && result.decision() == Decision.FINISH) {
                passed.put(stage.getIndex(), result.grade());
            } else {
                passed.remove(stage.getIndex());
            }
        }
        return weightedGrade / plannedQuestions;
    }

    // Этап заканчивается только на завершённом вопросе: когда заданы все запланированные вопросы
    // или стратегия решила, что этап пройден раньше.
    private static boolean isPassed(@NotNull AttemptStageData stage) {
        return stage.getAttempt().passedStageGrades().containsKey(stage.getIndex())
                || completedCount(stage) >= stage.getStage().getNumberOfQuestions();
    }

    private static long completedCount(@NotNull AttemptStageData stage) {
        return stage.getQuestions().stream().filter(AttemptQuestionData::isCompleted).count();
    }

    private @NotNull AbstractStrategy findStrategy(@NotNull AttemptStageData stage) {
        return strategyFactory.getStrategy(stage.getStage().getStrategyId());
    }

    private static @NotNull List<AttemptStageData> toStages(@NotNull ExerciseAttemptWithQuestionsData attempt) {
        int stageCount = attempt.exercise().stages().size();
        if (stageCount == 0) {
            throw new IllegalStateException("Exercise of attempt " + attempt.id() + " has no stages");
        }
        return IntStream.range(0, stageCount)
                .mapToObj(index -> new AttemptStageData(attempt, index))
                .toList();
    }
}
