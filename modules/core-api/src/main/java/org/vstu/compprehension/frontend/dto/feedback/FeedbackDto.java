package org.vstu.compprehension.frontend.dto.feedback;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.enums.Decision;
import org.vstu.compprehension.frontend.dto.AnswerDto;

import java.util.List;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public final class FeedbackDto implements AnswerResultDto {
    @JsonProperty("isCorrect")
    private boolean isCorrect;
    private Float grade;
    private Integer correctSteps;
    private Integer stepsLeft;
    private Integer stepsWithErrors;
    private AnswerDto[] correctAnswers;
    private Message[] messages;
    private Decision strategyDecision;
    @Nullable
    private String[] trace;

    public enum MessageType {
        @JsonProperty("ERROR")
        ERROR,
        @JsonProperty("SUCCESS")
        SUCCESS,
        WARNING,
    }

    @Data
    @AllArgsConstructor
    public static class Message {
        @NotNull private MessageType type;
        @NotNull private String message;
        @Nullable private List<FeedbackKnowledgeDto> knowledge;

        public static Message Success(@NotNull String message) {
            return new Message(MessageType.SUCCESS, message, null);
        }
        public static Message Success(@NotNull String message, @Nullable List<FeedbackKnowledgeDto> knowledge) {
            return new Message(MessageType.SUCCESS, message, knowledge);
        }
        public static Message Error(@NotNull String message, @Nullable List<FeedbackKnowledgeDto> knowledge) {
            return new Message(MessageType.ERROR, message, knowledge);
        }
    }
}
