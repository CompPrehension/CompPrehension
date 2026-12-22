package org.vstu.compprehension.businesslogic.strategies;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionInteractionData;
import org.vstu.compprehension.enums.Language;

public interface AbstractStrategy {

    @NotNull String getStrategyId();

    @NotNull String getDisplayName(@NotNull Language language);

    @Nullable String getDescription(@NotNull Language language);

    @NotNull StrategyOptions getOptions();

    /** Учесть новое наблюдение в модели студента. */
    default void observeAnswer(@NotNull AttemptStageData stage, @NotNull AttemptQuestionInteractionData answer) {
    }
}
