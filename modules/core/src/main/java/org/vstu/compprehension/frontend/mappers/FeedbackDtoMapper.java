package org.vstu.compprehension.frontend.mappers;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.data.question.AnswerFeedbackData;
import org.vstu.compprehension.data.question.EvaluatedAnswerData;
import org.vstu.compprehension.data.question.QuestionViewData;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto;
import org.vstu.compprehension.frontend.dto.feedback.FeedbackDto;
import org.vstu.compprehension.mappers.Mapping;

public interface FeedbackDtoMapper extends Mapping {

    @NotNull AnswerResultDto.AwaitingClarification map(@NotNull QuestionViewData.ClarificationRequest pending);

    @NotNull AnswerResultDto.Evaluated map(@NotNull EvaluatedAnswerData result);

    @NotNull FeedbackDto map(@NotNull AnswerFeedbackData feedback);
}
