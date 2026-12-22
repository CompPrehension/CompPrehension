package org.vstu.compprehension.businesslogic.strategies;

import org.jetbrains.annotations.NotNull;

import java.util.Set;

public interface AbstractStrategyFactory {
    @NotNull Set<String> getLearningStrategyIds();
    @NotNull LearningStrategy getLearningStrategy(@NotNull String strategyId);

    @NotNull Set<String> getGradingStrategyIds();
    @NotNull GradingStrategy getGradingStrategy(@NotNull String strategyId);
}
