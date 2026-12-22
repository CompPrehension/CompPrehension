package org.vstu.compprehension.businesslogic.strategies;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.data.exerciseattempt.AttemptQuestionData;
import org.vstu.compprehension.enums.InteractionType;

public final class AnswerAccuracy {
    private AnswerAccuracy() {
    }

    public static float scoreQuestion(@NotNull AttemptQuestionData question) {
        long correct = question.interactions().stream()
                .filter(answer -> answer.type() == InteractionType.SEND_RESPONSE && answer.isCorrect())
                .count();
        // Первые три верных шага сами по себе ещё не дают полный балл за вопрос.
        return (float) correct / Math.max(4, question.interactions().size());
    }
}
