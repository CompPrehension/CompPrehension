package org.vstu.compprehension.data.question;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Вопрос с доступной студенту частью решения. */
public record QuestionViewData(long questionId, @NotNull QuestionContentData content, @NotNull String questionText,
                               @Nullable String styleDomainId, @NotNull Progress progress) {
    public sealed interface Progress permits Initial, AwaitingClarification, AnswerFeedbackData {}

    public record Initial(@Nullable String[] trace) implements Progress {}

    public record AwaitingClarification(@NotNull ClarificationRequest request, @NotNull List<ResponseData> responses,
                                        @Nullable String[] trace) implements Progress {}

    public record ClarificationRequest(long interactionId, @NotNull String prompt, @NotNull List<Option> options) {
        public record Option(int id, @NotNull String reason) {}
    }
}
