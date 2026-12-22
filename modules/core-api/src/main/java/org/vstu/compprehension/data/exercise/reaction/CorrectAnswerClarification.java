package org.vstu.compprehension.data.exercise.reaction;

import org.jetbrains.annotations.NotNull;

import java.io.Serializable;
import java.util.Objects;

/** Когда спрашивать о рассуждении, если к верному ответу ведут и заблуждения. */
public record CorrectAnswerClarification(@NotNull Mode mode, int streakLength) implements Serializable {

    public CorrectAnswerClarification {
        Objects.requireNonNull(mode);
        if (streakLength < 1) {
            throw new IllegalArgumentException("Expected a positive streak length");
        }
    }

    public enum Mode {
        NEVER,
        ALWAYS,
        UNTIL_STREAK
    }
}
