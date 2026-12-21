package org.vstu.compprehension.entities;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.persistence.*;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.enums.Decision;

@Entity
@Data
@NoArgsConstructor @AllArgsConstructor @Builder
@Table(name = "feedback")
public class FeedbackEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "grade", nullable = false)
    private float grade;

    @Column(name = "interactions_left", nullable = false)
    private int interactionsLeft;

    @Column(name = "strategy_decision")
    @Enumerated(EnumType.STRING)
    private @Nullable Decision strategyDecision;
}
