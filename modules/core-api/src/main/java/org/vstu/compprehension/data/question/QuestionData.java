package org.vstu.compprehension.data.question;

import lombok.Builder;
import lombok.Value;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Value
public class QuestionData {
    @Nullable Long id;
    @Nullable Date createdAt;
    @NotNull QuestionContentData content;
    @NotNull List<QuestionInteractionData> interactions;
    /** Состояние решения после последнего верного взаимодействия; null, если домен его не сохранил. */
    @Nullable List<BackendFactData> stateFacts;

    @Builder(toBuilder = true)
    public QuestionData(@Nullable Long id,
                        @Nullable Date createdAt,
                        @NotNull QuestionContentData content,
                        @Nullable List<QuestionInteractionData> interactions,
                        @Nullable List<BackendFactData> stateFacts) {
        this.id = id;
        this.createdAt = createdAt;
        this.content = Objects.requireNonNull(content, "content");
        this.interactions = interactions == null || interactions.isEmpty()
                ? List.of()
                : Collections.unmodifiableList(new ArrayList<>(interactions));
        this.stateFacts = stateFacts == null ? null : List.copyOf(stateFacts);
    }

    public static @NotNull QuestionData of(@NotNull QuestionContentData content) {
        return new QuestionData(null, null, content, null, null);
    }

    public @NotNull QuestionData withContent(@NotNull QuestionContentData newContent) {
        return new QuestionData(id, createdAt, newContent, interactions, stateFacts);
    }

    /** Вопрос с ещё одним взаимодействием, после которого домен не сохранил состояние решения. */
    public @NotNull QuestionData withInteraction(@NotNull QuestionInteractionData interaction) {
        return withInteraction(interaction, null);
    }

    /** Верное взаимодействие заменяет состояние решения своим, неверное его не меняет. */
    public @NotNull QuestionData withInteraction(@NotNull QuestionInteractionData interaction,
                                                 @Nullable List<BackendFactData> interactionStateFacts) {
        Set<Long> movedResponseIds = interaction.getResponses().stream()
                .map(ResponseData::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        var updated = new ArrayList<QuestionInteractionData>(interactions.size() + 1);
        for (QuestionInteractionData previous : interactions) {
            updated.add(withoutResponses(previous, movedResponseIds));
        }
        updated.add(interaction);
        return new QuestionData(id, createdAt, content, updated,
                interaction.isCorrect() ? interactionStateFacts : stateFacts);
    }

    public @NotNull Optional<QuestionInteractionData> latestCorrectInteraction() {
        return interactions.stream()
                .filter(QuestionInteractionData::isCorrect)
                .filter(QuestionInteractionData::allowsMoreSteps)
                .reduce((first, second) -> second);
    }

    /** Ответы последнего верного взаимодействия; пусто, если верных взаимодействий ещё не было. */
    public @NotNull List<ResponseData> latestCorrectResponses() {
        return latestCorrectInteraction()
                .map(QuestionInteractionData::getResponses)
                .orElseGet(List::of);
    }

    public @NotNull List<AnswerData> findLatestCorrectAnswers() {
        return latestCorrectInteraction()
                .map(QuestionInteractionData::getAnswers)
                .orElseGet(List::of);
    }

    /** Последний ответ, если студент ещё не ответил на уточняющий вопрос к нему. */
    public @NotNull Optional<QuestionInteractionData> findInteractionAwaitingClarification() {
        return interactions.isEmpty() ? Optional.empty()
                : Optional.of(interactions.getLast())
                        .filter(interaction -> interaction.getClarification() != null
                                && !interaction.getClarification().isAnswered());
    }

    public int correctInteractionsCount() {
        return (int) interactions.stream().filter(QuestionInteractionData::isCorrect).count();
    }

    public int erroneousInteractionsCount() {
        return interactions.size() - correctInteractionsCount();
    }

    private static @NotNull QuestionInteractionData withoutResponses(@NotNull QuestionInteractionData interaction,
                                                                    @NotNull Set<Long> responseIds) {
        if (responseIds.isEmpty() || interaction.getResponses().stream()
                .noneMatch(response -> responseIds.contains(response.getId()))) {
            return interaction;
        }
        return interaction.toBuilder()
                .responses(interaction.getResponses().stream()
                        .filter(response -> !responseIds.contains(response.getId()))
                        .toList())
                .build();
    }
}
