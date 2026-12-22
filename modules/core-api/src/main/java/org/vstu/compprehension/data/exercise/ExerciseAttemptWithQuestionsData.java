package org.vstu.compprehension.data.exercise;

import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.data.exerciseattempt.AttemptExerciseData;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionData;

import java.util.List;
import java.util.Set;

public record ExerciseAttemptWithQuestionsData(
        long id,
        long userId,
        @NotNull AttemptExerciseData exercise,
        @NotNull List<AttemptQuestionData> questions,
        @With @NotNull Set<Integer> completedStages) {
}
