package org.vstu.compprehension.data.exerciseattempt;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.data.exercise.reaction.AnswerReactionSettings;
import org.vstu.compprehension.data.exercise.ExerciseStageData;

import java.io.Serializable;
import java.util.List;

/** Настройки упражнения, по которым идёт попытка: какими они были, когда попытка началась. */
public record AttemptExerciseData(
        @NotNull String domainId,
        @NotNull List<ExerciseStageData> stages,
        @NotNull List<String> tags,
        @NotNull String gradingStrategyId,
        @NotNull AnswerReactionSettings answerReaction) implements Serializable {
    public AttemptExerciseData {
        // У попыток, начатых до появления настроек реакции, в снимке нет этого поля.
        if (answerReaction == null) {
            answerReaction = AnswerReactionSettings.DEFAULT;
        }
    }
}
