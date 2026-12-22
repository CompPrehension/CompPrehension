package org.vstu.compprehension.strategies;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.strategies.AnswerAccuracy;
import org.vstu.compprehension.businesslogic.strategies.GradingStrategy;
import org.vstu.compprehension.businesslogic.strategies.StrategyOptions;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;
import org.vstu.compprehension.data.exercise.ExerciseOptionsData;
import org.vstu.compprehension.enums.Language;

public class AccuracyGradingStrategy implements GradingStrategy {
    private final @NotNull StrategyOptions options = StrategyOptions.builder().visibleToUser(true).build();

    @Override
    public @NotNull String getStrategyId() {
        return ExerciseOptionsData.ACCURACY_GRADING;
    }

    @Override
    public @NotNull String getDisplayName(@NotNull Language language) {
        return language == Language.RUSSIAN ? "По правильности ответов" : "Answer accuracy";
    }

    @Override
    public @NotNull String getDescription(@NotNull Language language) {
        return language == Language.RUSSIAN
                ? "Учитываются верные шаги во всех вопросах упражнения. Для полного балла за вопрос нужно не менее четырёх верных шагов без ошибок и подсказок."
                : "Correct steps count across all stages. Full credit for a question requires at least four correct steps without mistakes or hints.";
    }

    @Override
    public @NotNull StrategyOptions getOptions() {
        return options;
    }

    @Override
    public float grade(@NotNull ExerciseAttemptWithQuestionsData attempt) {
        var stages = attempt.exercise().stages();
        int[] answered = new int[stages.size()];
        float[] points = new float[stages.size()];
        for (var question : attempt.questions()) {
            var index = question.stageIndex();
            if (index == null || question.interactions().isEmpty()) {
                continue;
            }
            answered[index]++;
            points[index] += AnswerAccuracy.scoreQuestion(question);
        }
        float score = 0;
        int planned = 0;
        for (int i = 0; i < stages.size(); i++) {
            int limit = stages.get(i).getNumberOfQuestions();
            // При досрочном переходе оставшиеся вопросы больше не входят в план.
            if (attempt.completedStages().contains(i)) {
                limit = Math.min(answered[i], limit);
            }
            planned += limit;
            // Начатых вопросов может быть больше лимита, если студент пропускал их после первых шагов.
            score += Math.min(points[i], limit);
        }
        return score / planned;
    }
}
