package org.vstu.compprehension.frontend.dto.feedback;

import org.jetbrains.annotations.NotNull;

/** Результат ответа студента — запрос уточнения или итоговый отзыв. */
public sealed interface AnswerResultDto permits AnswerResultDto.AwaitingClarification, FeedbackDto {
    record AwaitingClarification(@NotNull ClarificationDto clarification) implements AnswerResultDto {}
}
