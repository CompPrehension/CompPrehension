package org.vstu.compprehension.frontend.mappers;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.data.question.AnswerFeedbackData;
import org.vstu.compprehension.data.question.QuestionViewData;
import org.vstu.compprehension.data.question.ResponseData;
import org.vstu.compprehension.frontend.dto.AnswerDto;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto;
import org.vstu.compprehension.frontend.dto.feedback.ClarificationDto;
import org.vstu.compprehension.frontend.dto.feedback.FeedbackDto;
import org.vstu.compprehension.frontend.dto.feedback.FeedbackKnowledgeDto;
import org.vstu.compprehension.mappers.Mapper;

import java.util.List;

@Component
@RequiredArgsConstructor
class FeedbackDtoMapperImpl implements FeedbackDtoMapper {

    private final Mapper<ResponseData, AnswerDto> answerDtoMapper;

    @Override
    public @NotNull FeedbackDto map(@NotNull AnswerFeedbackData feedback) {
        return FeedbackDto.builder()
                .isCorrect(feedback.correct())
                .grade(feedback.grade())
                .correctSteps(feedback.correctSteps())
                .stepsWithErrors(feedback.stepsWithErrors())
                .stepsLeft(feedback.stepsLeft())
                .correctAnswers(toAnswerDtos(feedback.correctAnswers()))
                .messages(toMessageDtos(feedback.messages()))
                .strategyDecision(feedback.strategyDecision())
                .trace(feedback.trace())
                .build();
    }

    @Override
    public @NotNull AnswerResultDto.AwaitingClarification map(@NotNull QuestionViewData.ClarificationRequest pending) {
        var options = pending.options().stream()
                .map(option -> new ClarificationDto.Option(option.id(), option.reason()))
                .toList();
        return new AnswerResultDto.AwaitingClarification(new ClarificationDto(pending.interactionId(), pending.prompt(), options));
    }

    private @Nullable AnswerDto[] toAnswerDtos(@Nullable List<ResponseData> responses) {
        return responses == null ? null : responses.stream().map(answerDtoMapper::map).toArray(AnswerDto[]::new);
    }

    private @Nullable FeedbackDto.Message[] toMessageDtos(@Nullable List<AnswerFeedbackData.Message> messages) {
        return messages == null ? null : messages.stream().map(this::map).toArray(FeedbackDto.Message[]::new);
    }

    private @NotNull FeedbackDto.Message map(@NotNull AnswerFeedbackData.Message source) {
        List<FeedbackKnowledgeDto> laws = source.knowledge() == null ? null
                : source.knowledge().stream().map(this::map).toList();
        return new FeedbackDto.Message(FeedbackDto.MessageType.valueOf(source.type().name()), source.text(), laws);
    }

    private @NotNull FeedbackKnowledgeDto map(@NotNull AnswerFeedbackData.Knowledge source) {
        return new FeedbackKnowledgeDto(source.name(), source.canCreateSupplementaryQuestion());
    }
}
