package org.vstu.compprehension.data.exerciseattempt;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.enums.Decision;

/** Текущая оценка попытки и решение о её завершении. */
public record AttemptEvaluation(float grade, @NotNull Decision decision) {
}
