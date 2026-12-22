package org.vstu.compprehension.frontend.mappers;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.data.question.QuestionViewData;
import org.vstu.compprehension.frontend.dto.SupplementaryFeedbackDto;
import org.vstu.compprehension.frontend.dto.SupplementaryQuestionDto;
import org.vstu.compprehension.frontend.dto.feedback.FeedbackDto;
import org.vstu.compprehension.frontend.dto.question.QuestionDto;
import org.vstu.compprehension.mappers.Mapper;

@Component
@RequiredArgsConstructor
class SupplementaryQuestionDtoMapperImpl implements SupplementaryQuestionDtoMapper {

    private final @NotNull Mapper<QuestionViewData, QuestionDto> questionDtoMapper;

    @Override
    public @NotNull SupplementaryQuestionDto.Question map(@NotNull QuestionViewData question) {
        return new SupplementaryQuestionDto.Question(questionDtoMapper.map(question));
    }

    @Override
    public @NotNull SupplementaryQuestionDto.Feedback map(@NotNull String finalMessage) {
        // TODO вынести в сервисный слой
        return map(new SupplementaryFeedbackDto(FeedbackDto.Message.Success(finalMessage), SupplementaryFeedbackDto.Action.Finish));
    }

    @Override
    public @NotNull SupplementaryQuestionDto.Feedback map(@NotNull SupplementaryFeedbackDto feedback) {
        return new SupplementaryQuestionDto.Feedback(feedback);
    }
}
