package org.vstu.compprehension.businesslogic.strategies;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.businesslogic.QuestionRequest;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionInteractionData;
import org.vstu.compprehension.enums.Language;

public interface AbstractStrategy {

    @NotNull String getStrategyId();

    @NotNull String getDisplayName(Language language);

    @Nullable String getDescription(Language language);

    @NotNull StrategyOptions getOptions();

    QuestionRequest generateQuestionRequest(@NotNull AttemptStageData stage);

    /** Учесть новое наблюдение в модели студента. */
    default void observeAnswer(@NotNull AttemptStageData stage, @NotNull AttemptQuestionInteractionData answer) {
    }

    /**
     * Оценка этапа и решение о досрочном завершении по одному состоянию знаний.
     * @param canFinishEarly последний шаг вопроса или пересчёт уже пройденного этапа
     */
    @NotNull StrategyDecision evaluate(@NotNull AttemptStageData stage, boolean canFinishEarly);
}
