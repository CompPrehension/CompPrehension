package org.vstu.compprehension.businesslogic.strategies;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.QuestionRequest;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.enums.Decision;

/** Подбор вопросов и досрочное завершение этапа. */
public interface LearningStrategy extends AbstractStrategy {
    @NotNull QuestionRequest generateQuestionRequest(@NotNull AttemptStageData stage);

    default @NotNull Decision decide(@NotNull AttemptStageData stage) {
        return Decision.CONTINUE;
    }
}
