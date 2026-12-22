package org.vstu.compprehension.frontend.mappers;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.data.question.QuestionViewData;
import org.vstu.compprehension.frontend.dto.SupplementaryFeedbackDto;
import org.vstu.compprehension.frontend.dto.SupplementaryQuestionDto;
import org.vstu.compprehension.mappers.Mapping;

public interface SupplementaryQuestionDtoMapper extends Mapping {
    @NotNull SupplementaryQuestionDto.Question map(@NotNull QuestionViewData question);

    @NotNull SupplementaryQuestionDto.Feedback map(@NotNull String finalMessage);

    @NotNull SupplementaryQuestionDto.Feedback map(@NotNull SupplementaryFeedbackDto feedback);
}
