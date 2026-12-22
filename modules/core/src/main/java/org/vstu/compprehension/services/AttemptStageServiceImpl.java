package org.vstu.compprehension.services;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategyFactory;
import org.vstu.compprehension.businesslogic.strategies.GradingStrategy;
import org.vstu.compprehension.data.exerciseattempt.AttemptEvaluation;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionData;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.repositories.data.ExerciseAttemptDataRepository;
import org.vstu.compprehension.repositories.data.InteractionDataRepository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
    @Override
    public @NotNull AttemptStageData findCurrentStage(long attemptId) {
        var stages = toStages(attempts.getAttemptWithQuestions(attemptId));
        return stages.stream()
                .filter(stage -> !isPassed(stage))
                .findFirst()
                .orElse(stages.getLast());
    }

    @Override
    public @NotNull AttemptEvaluation gradeAndDecide(long attemptId, long interactionId) {
        var attempt = attempts.getAttemptWithQuestions(attemptId, List.of(interactionId));
        var grading = strategyFactory.getGradingStrategy(attempt.exercise().gradingStrategyId());
        var completed = new HashSet<>(attempt.completedStages());
        int stageCount = attempt.exercise().stages().size();
        updateStages(attempt, grading, Set.of(interactionId), completed);

        // Уточнения, оставшиеся без ответа, учитываем один раз перед публикацией итоговой оценки.
        var unanswered = completed.size() == stageCount
                ? attempts.findUnansweredInteractionIds(attemptId, interactionId) : List.<Long>of();
        if (!unanswered.isEmpty()) {
            var evaluating = new ArrayList<>(unanswered);
            evaluating.add(interactionId);
            attempt = attempts.getAttemptWithQuestions(attemptId, evaluating);
            updateStages(attempt, grading, Set.copyOf(unanswered), completed);
        }

        var grade = grading.grade(attempt.withCompletedStages(Set.copyOf(completed)));
        var result = new AttemptEvaluation(grade, completed.size() == stageCount ? Decision.FINISH : Decision.CONTINUE);
        exerciseAttemptService.saveProgress(attemptId, result, completed);
        for (long id : unanswered) {
            interactions.saveDecision(id, result.decision());
        }
        return result;
    }

    private void updateStages(@NotNull ExerciseAttemptWithQuestionsData attempt, @NotNull GradingStrategy grading,
                              @NotNull Set<Long> newAnswers, @NotNull Set<Integer> completed) {
        var stages = toStages(attempt);
        // Обновляем модель до проверки переходов. Одно уточнение может затронуть навыки нескольких этапов.
        var eligibleForEarlyFinish = new HashSet<>(completed);
        for (var stage : stages) {
            if (observeAnswers(stage, grading, newAnswers)) {
                eligibleForEarlyFinish.add(stage.getIndex());
            }
        }

        for (var stage : stages) {
            int index = stage.getIndex();
            if (isPassed(stage)) {
                completed.add(index);
            } else if (eligibleForEarlyFinish.contains(index)) {
                // Уточнения могут изменить предварительное решение, пока переход ещё не сохранён.
                var learning = strategyFactory.getLearningStrategy(stage.getStage().getStrategyId());
                if (learning.decide(stage) == Decision.FINISH) {
                    completed.add(index);
                } else {
                    completed.remove(index);
                }
            }
        }
    }

    private boolean observeAnswers(@NotNull AttemptStageData stage, @NotNull GradingStrategy grading,
                                   @NotNull Set<Long> newAnswers) {
        boolean finishedQuestion = false;
        for (var question : stage.getQuestions()) {
            for (var answer : question.interactions()) {
                if (!newAnswers.contains(answer.interactionId())) {
                    continue;
                }
                var learning = strategyFactory.getLearningStrategy(stage.getStage().getStrategyId());
                learning.observeAnswer(stage, answer);
                // Одна модель знаний может одновременно отвечать за подбор вопросов и оценку.
                if (grading != learning) {
                    grading.observeAnswer(stage, answer);
                }
                finishedQuestion |= question.isCompleted();
            }
        }
        return finishedQuestion;
    }

    // Этап заканчивается только на завершённом вопросе: когда заданы все запланированные вопросы
    // или стратегия решила, что этап пройден раньше.
    private static boolean isPassed(@NotNull AttemptStageData stage) {
        return stage.getAttempt().completedStages().contains(stage.getIndex())
                || completedCount(stage) >= stage.getStage().getNumberOfQuestions();
    }

    private static long completedCount(@NotNull AttemptStageData stage) {
        return stage.getQuestions().stream().filter(AttemptQuestionData::isCompleted).count();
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
