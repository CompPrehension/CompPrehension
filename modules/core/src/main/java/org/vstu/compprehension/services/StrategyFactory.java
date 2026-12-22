package org.vstu.compprehension.services;

import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategy;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategyFactory;
import org.vstu.compprehension.businesslogic.strategies.GradingStrategy;
import org.vstu.compprehension.businesslogic.strategies.LearningStrategy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
class StrategyFactory implements AbstractStrategyFactory {
    private final @NotNull Map<String, LearningStrategy> learning = new LinkedHashMap<>();
    private final @NotNull Map<String, GradingStrategy> grading = new LinkedHashMap<>();

    StrategyFactory(@NotNull List<LearningStrategy> learning, @NotNull List<GradingStrategy> grading) {
        learning.forEach(strategy -> this.learning.put(strategy.getStrategyId(), strategy));
        grading.forEach(strategy -> this.grading.put(strategy.getStrategyId(), strategy));
    }

    @Override
    public @NotNull Set<String> getLearningStrategyIds() {
        return learning.keySet();
    }

    @Override
    public @NotNull LearningStrategy getLearningStrategy(@NotNull String strategyId) {
        return resolve(learning, strategyId);
    }

    @Override
    public @NotNull Set<String> getGradingStrategyIds() {
        return grading.keySet();
    }

    @Override
    public @NotNull GradingStrategy getGradingStrategy(@NotNull String strategyId) {
        return resolve(grading, strategyId);
    }

    private static <T extends AbstractStrategy> @NotNull T resolve(@NotNull Map<String, T> strategies, @NotNull String id) {
        var strategy = strategies.get(id);
        if (strategy == null) {
            throw new NoSuchBeanDefinitionException("Couldn't resolve strategy with id " + id);
        }
        return strategy;
    }
}
