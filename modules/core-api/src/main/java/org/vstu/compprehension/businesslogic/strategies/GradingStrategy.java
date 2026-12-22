package org.vstu.compprehension.businesslogic.strategies;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.data.exercise.ExerciseAttemptWithQuestionsData;

/** Оценивание попытки по результатам всего упражнения. */
public interface GradingStrategy extends AbstractStrategy {
    float grade(@NotNull ExerciseAttemptWithQuestionsData attempt);
}
