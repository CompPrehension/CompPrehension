package org.vstu.compprehension.data.exercise.reaction;

import com.fasterxml.jackson.annotation.JsonCreator;
import org.jetbrains.annotations.NotNull;

import java.io.Serializable;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Как тренажёр в упражнении реагирует на ответы студента, которые объясняют рассуждения. */
public record AnswerReactionSettings(
        @NotNull ReasoningSelection reasoningSelection,
        @NotNull WrongAnswerClarification wrongAnswerClarification,
        @NotNull CorrectAnswerClarification correctAnswerClarification) implements Serializable {

    private static final @NotNull Set<String> FIELDS = Set.of(
            "reasoningSelection", "wrongAnswerClarification", "correctAnswerClarification");
    private static final @NotNull Set<String> CORRECT_FIELDS = Set.of("mode", "streakLength");

    public static final @NotNull AnswerReactionSettings DEFAULT = new AnswerReactionSettings(
            ReasoningSelection.FEWEST_ERRORS, WrongAnswerClarification.WHEN_AMBIGUOUS,
            new CorrectAnswerClarification(CorrectAnswerClarification.Mode.NEVER, 7));

    public AnswerReactionSettings {
        Objects.requireNonNull(reasoningSelection);
        Objects.requireNonNull(wrongAnswerClarification);
        Objects.requireNonNull(correctAnswerClarification);
    }

    // В старых карточках части полей нет. Автоприведение Jackson могло бы принять номер вместо режима
    // или округлить дробную длину серии до целой ещё до проверки.
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static @NotNull AnswerReactionSettings fromJson(@NotNull Map<String, Object> fields) {
        if (!FIELDS.containsAll(fields.keySet())
                || !(fields.getOrDefault("reasoningSelection", DEFAULT.reasoningSelection.name()) instanceof String selection)
                || !(fields.getOrDefault("wrongAnswerClarification", DEFAULT.wrongAnswerClarification.name()) instanceof String wrong)
                || !(fields.getOrDefault("correctAnswerClarification", Map.of()) instanceof Map<?, ?> correct)) {
            throw new IllegalArgumentException("Invalid answer reaction settings");
        }
        var defaults = DEFAULT.correctAnswerClarification;
        var mode = correct.containsKey("mode") ? correct.get("mode") : defaults.mode().name();
        var length = correct.containsKey("streakLength") ? correct.get("streakLength") : defaults.streakLength();
        if (!CORRECT_FIELDS.containsAll(correct.keySet())
                || !(mode instanceof String name) || !(length instanceof Integer streakLength)) {
            throw new IllegalArgumentException("Invalid correct answer clarification settings");
        }
        return new AnswerReactionSettings(ReasoningSelection.valueOf(selection), WrongAnswerClarification.valueOf(wrong),
                new CorrectAnswerClarification(CorrectAnswerClarification.Mode.valueOf(name), streakLength));
    }
}
