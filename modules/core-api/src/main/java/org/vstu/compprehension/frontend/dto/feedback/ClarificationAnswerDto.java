package org.vstu.compprehension.frontend.dto.feedback;

import org.jetbrains.annotations.Nullable;

/** Ответ студента на уточняющий вопрос: идентификатор выбранного варианта; не указан, если причина другая. */
public record ClarificationAnswerDto(long questionId, long interactionId, @Nullable Integer option, boolean skip) {
    public ClarificationAnswerDto(long questionId, long interactionId, @Nullable Integer option) {
        this(questionId, interactionId, option, false);
    }

    public ClarificationAnswerDto {
        if (skip && option != null) {
            throw new IllegalArgumentException("A skipped clarification cannot have a selected reason");
        }
    }
}
