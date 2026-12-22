package org.vstu.compprehension.frontend.dto.feedback;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Уточняющий вопрос о рассуждении студента; объяснения вариантов студенту не отправляются до выбора. */
public record ClarificationDto(long interactionId, @NotNull String prompt, @NotNull List<Option> options) {

    /** @param id идентификатор рассуждения, о котором вариант */
    public record Option(int id, @NotNull String reason) {
    }
}
