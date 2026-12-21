package org.vstu.compprehension.frontend.dto.feedback;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Результат ответа студента — запрос уточнения или итоговый отзыв. */
public sealed interface AnswerResultDto {
    record AwaitingClarification(@NotNull ClarificationDto clarification) implements AnswerResultDto, QuestionFeedbackDto {}
    record Evaluated(@NotNull FeedbackDto feedback, @Nullable Float attemptGrade) implements AnswerResultDto {}
}
