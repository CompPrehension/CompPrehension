package org.vstu.compprehension.frontend.mappers;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.data.question.AnswerObjectData;
import org.vstu.compprehension.data.question.AnswerFeedbackData;
import org.vstu.compprehension.data.question.QuestionViewData;
import org.vstu.compprehension.data.question.ResponseData;
import org.vstu.compprehension.frontend.dto.AnswerDto;
import org.vstu.compprehension.frontend.dto.QuestionAnswerDto;
import org.vstu.compprehension.frontend.dto.feedback.QuestionFeedbackDto;
import org.vstu.compprehension.frontend.dto.question.MatchingQuestionDto;
import org.vstu.compprehension.frontend.dto.question.QuestionDto;
import org.vstu.compprehension.mappers.Mapper;

import java.util.List;

@Component
@RequiredArgsConstructor
class QuestionDtoMapperImpl implements Mapper<QuestionViewData, QuestionDto> {

    private final Mapper<ResponseData, AnswerDto> answerDtoMapper;
    private final FeedbackDtoMapper feedbackDtoMapper;

    @Override
    public @NotNull QuestionDto map(@NotNull QuestionViewData question) {
        var content = question.content();
        QuestionFeedbackDto feedback;
        AnswerDto[] responses;
        String[] initialTrace;
        switch (question.progress()) {
            case QuestionViewData.Initial initial -> {
                feedback = null;
                responses = new AnswerDto[0];
                initialTrace = initial.trace();
            }
            case QuestionViewData.AwaitingClarification pending -> {
                feedback = feedbackDtoMapper.map(pending.request());
                responses = pending.responses().stream().map(answerDtoMapper::map).toArray(AnswerDto[]::new);
                initialTrace = pending.trace();
            }
            case AnswerFeedbackData evaluated -> {
                var result = feedbackDtoMapper.map(evaluated);
                feedback = result;
                responses = result.getCorrectAnswers();
                initialTrace = result.getTrace();
            }
        }

        var text = question.styleDomainId() == null ? question.questionText()
                : "<link rel=\"stylesheet\" href=\"/api/domains/" + question.styleDomainId() + "/question-style\">" + question.questionText();
        List<AnswerObjectData> answers = content.getAnswerObjects();
        Integer metadataId = content.getMetadata() == null ? -1 : content.getMetadata().getId();

        return switch (content.getQuestionType()) {
            case ORDER, MULTI_CHOICE, SINGLE_CHOICE -> QuestionDto.builder()
                    .questionId(question.questionId())
                    .questionMetadataId(metadataId)
                    .type(content.getQuestionType().toString())
                    .answers(toAnswerDtos(answers))
                    .text(text)
                    .options(content.getOptions())
                    .responses(responses)
                    .feedback(feedback)
                    .initialTrace(initialTrace)
                    .build();
            case MATCHING -> MatchingQuestionDto.builder()
                    .questionId(question.questionId())
                    .questionMetadataId(metadataId)
                    .type(content.getQuestionType().toString())
                    .answers(toAnswerDtos(answers.stream().filter(a -> !a.isRightCol()).toList()))
                    .groups(toAnswerDtos(answers.stream().filter(AnswerObjectData::isRightCol).toList()))
                    .text(text)
                    .options(content.getOptions())
                    .responses(responses)
                    .feedback(feedback)
                    .initialTrace(initialTrace)
                    .build();
            default -> throw new UnsupportedOperationException(
                    "No DTO shape for question type " + content.getQuestionType());
        };
    }

    private @NotNull QuestionAnswerDto[] toAnswerDtos(@NotNull List<AnswerObjectData> answers) {
        return answers.stream()
                .map(a -> new QuestionAnswerDto((long) a.getAnswerId(), a.getHyperText()))
                .toArray(QuestionAnswerDto[]::new);
    }
}
