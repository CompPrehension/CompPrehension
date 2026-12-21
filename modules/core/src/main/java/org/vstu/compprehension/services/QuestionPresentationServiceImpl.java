package org.vstu.compprehension.services;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.vstu.compprehension.businesslogic.HyperText;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.strategies.StrategyDecision;
import org.vstu.compprehension.data.question.AnswerFeedbackData;
import org.vstu.compprehension.data.question.EvaluatedAnswerData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.QuestionInteractionData;
import org.vstu.compprehension.data.question.QuestionViewData;
import org.vstu.compprehension.data.question.ResponseData;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.repositories.data.QuestionDataRepository;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
class QuestionPresentationServiceImpl implements QuestionPresentationService {
    private final @NotNull DomainFactory domainFactory;
    private final @NotNull QuestionDataRepository questions;

    @Override
    public @NotNull QuestionViewData prepareQuestion(@NotNull QuestionData question, @NotNull Language language) {
        var content = question.getContent();
        var domain = domainFactory.getDomain(content.getDomainId());
        var styleDomainId = domain.getQuestionStyle() == null ? null : domain.getDomainId();
        var history = question.getInteractions();
        QuestionViewData.Progress progress;
        if (history.isEmpty()) {
            progress = new QuestionViewData.Initial(getSolutionTrace(question, language));
        } else if (history.getLast().isAwaitingClarification()
                && !questions.isInCompletedAttempt(question.getId())) {
            // До выбора причины показываем только уже подтверждённую часть решения.
            var pending = history.getLast();
            var trace = history.size() > 1 && content.getOptions().isShowTrace()
                    ? getSolutionTrace(question.toBuilder().interactions(history.subList(0, history.size() - 1))
                            .stateFacts(null).build(), language)
                    : null;
            progress = new QuestionViewData.AwaitingClarification(prepareClarification(pending), pending.getResponses(), trace);
        } else {
            progress = restoreFeedback(question, language);
        }
        return new QuestionViewData(question.getId(), content, domain.getQuestionText(content), styleDomainId, progress);
    }

    @Override
    public @NotNull QuestionViewData.ClarificationRequest prepareClarification(@NotNull QuestionInteractionData interaction) {
        var content = Objects.requireNonNull(interaction.getClarification()).content();
        var options = content.options().stream()
                .map(option -> new QuestionViewData.ClarificationRequest.Option(option.reasoning(),
                        Objects.requireNonNull(interaction.getReasonings().stream()
                                .filter(reasoning -> reasoning.getId() == option.reasoning())
                                .findFirst().orElseThrow().getReason())))
                .toList();
        return new QuestionViewData.ClarificationRequest(interaction.getId(), content.prompt(), options);
    }

    @Override
    public @NotNull AnswerFeedbackData restoreFeedback(@NotNull QuestionData question, @NotNull Language language) {
        var last = question.getInteractions().getLast();
        var feedback = Objects.requireNonNull(last.getFeedback());
        var messages = last.getClarification() == null ? null : clarificationMessages(question, last);
        int correctSteps = question.correctInteractionsCount();
        return new AnswerFeedbackData(correctSteps, question.getInteractions().size() - correctSteps,
                getSolutionTrace(question, language), messages, question.latestCorrectResponses(), last.isCorrect(),
                feedback.getInteractionsLeft(), feedback.getStrategyDecision());
    }

    @Override
    public @NotNull EvaluatedAnswerData prepareFeedback(@NotNull QuestionData question, @NotNull Language language,
                                                      @Nullable List<AnswerFeedbackData.Message> messages,
                                                      @NotNull List<ResponseData> correctResponses, boolean correct,
                                                      int stepsLeft, @Nullable StrategyDecision decision) {
        int correctSteps = question.correctInteractionsCount();
        var feedback = new AnswerFeedbackData(correctSteps, question.getInteractions().size() - correctSteps,
                getSolutionTrace(question, language), messages, correctResponses, correct, stepsLeft,
                decision == null ? Decision.CONTINUE : decision.decision());
        return new EvaluatedAnswerData(feedback, decision == null ? null : decision.grade());
    }

    private @NotNull List<AnswerFeedbackData.Message> clarificationMessages(@NotNull QuestionData question,
                                                                           @NotNull QuestionInteractionData last) {
        var clarification = Objects.requireNonNull(last.getClarification());
        var chosen = clarification.chosenReasoning();
        var content = clarification.content();
        var message = chosen == null ? content.statement() : content.options().stream()
                .filter(option -> option.reasoning() == chosen)
                .findFirst().orElseThrow().explanation();
        if (message == null || message.isBlank()) {
            return List.of();
        }
        if (last.isCorrect()) {
            boolean misconception = chosen != null && last.getReasonings().stream()
                    .anyMatch(reasoning -> reasoning.getId() == chosen && !reasoning.isCorrect());
            return List.of(new AnswerFeedbackData.Message(misconception
                    ? AnswerFeedbackData.MessageType.WARNING : AnswerFeedbackData.MessageType.SUCCESS, message, null));
        }
        var domain = domainFactory.getDomain(question.getContent().getDomainId());
        var knowledge = last.getViolations().stream()
                .map(v -> new AnswerFeedbackData.Knowledge(v.getKnowledgeName(),
                        domain.needSupplementaryQuestion(v.getKnowledgeName(), v.getInteractionType())))
                .toList();
        return List.of(AnswerFeedbackData.Message.error(message, knowledge));
    }

    private @Nullable String[] getSolutionTrace(@NotNull QuestionData question, @NotNull Language language) {
        if (!question.getContent().getOptions().isShowTrace()) {
            return null;
        }
        return domainFactory.getDomain(question.getContent().getDomainId())
                .getFullSolutionTrace(question, language).stream()
                .map(HyperText::getText)
                .toArray(String[]::new);
    }
}
