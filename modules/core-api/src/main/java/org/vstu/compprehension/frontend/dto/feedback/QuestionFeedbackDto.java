package org.vstu.compprehension.frontend.dto.feedback;

/** Последний отзыв или ожидающее уточнение при открытии вопроса. */
public sealed interface QuestionFeedbackDto permits AnswerResultDto.AwaitingClarification, FeedbackDto {}
