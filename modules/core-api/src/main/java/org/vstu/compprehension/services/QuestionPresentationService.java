package org.vstu.compprehension.services;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.businesslogic.strategies.StrategyDecision;
import org.vstu.compprehension.data.question.AnswerFeedbackData;
import org.vstu.compprehension.data.question.EvaluatedAnswerData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.QuestionInteractionData;
import org.vstu.compprehension.data.question.QuestionViewData;
import org.vstu.compprehension.data.question.ResponseData;
import org.vstu.compprehension.enums.Language;

import java.util.List;

public interface QuestionPresentationService {
    @NotNull QuestionViewData prepareQuestion(@NotNull QuestionData question, @NotNull Language language);

    @NotNull QuestionViewData.ClarificationRequest prepareClarification(@NotNull QuestionInteractionData interaction);

    @NotNull AnswerFeedbackData restoreFeedback(@NotNull QuestionData question, @NotNull Language language);

    @NotNull EvaluatedAnswerData prepareFeedback(@NotNull QuestionData question, @NotNull Language language,
                                               @Nullable List<AnswerFeedbackData.Message> messages,
                                               @NotNull List<ResponseData> correctResponses, boolean correct,
                                               int stepsLeft, @Nullable StrategyDecision decision);
}
