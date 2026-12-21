package org.vstu.compprehension.data.question;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.enums.Decision;

/** Оценка и остаток шагов по итогам взаимодействия. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeedbackData {
    private Long id;
    private float grade;
    private int interactionsLeft;
    private @Nullable Decision strategyDecision;
}
