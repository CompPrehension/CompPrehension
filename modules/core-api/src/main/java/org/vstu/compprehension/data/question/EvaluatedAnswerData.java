package org.vstu.compprehension.data.question;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Отзыв на ответ и обновлённая оценка попытки, если вопрос решается в упражнении. */
public record EvaluatedAnswerData(@NotNull AnswerFeedbackData feedback, @Nullable Float attemptGrade) {}
