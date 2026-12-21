package org.vstu.compprehension.services;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.strategies.StrategyDecision;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.data.question.*;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.enums.QuestionType;
import org.vstu.compprehension.frontend.dto.SupplementaryFeedbackDto;
import org.vstu.compprehension.frontend.dto.SupplementaryQuestionDto;

import java.util.List;
import java.util.Optional;

public interface QuestionDataService {
     QuestionData generateQuestion(long exerciseAttemptId);

     /** Индекс этапа для каждого вопроса при генерации целой попытки без ответов. */
     int @NotNull [] getPlannedQuestionStageIndexes(long exerciseAttemptId);

     @NotNull QuestionData generateQuestionForStage(long exerciseAttemptId, int stageIndex);

     QuestionData generateQuestion(int questionMetadataId, Language lang);

     @NotNull SupplementaryQuestionDto generateSupplementaryQuestion(long sourceQuestionId, @NotNull ViolationData violation, Language lang);

     SupplementaryFeedbackDto judgeSupplementaryQuestion(long supplementaryQuestionId, List<? extends AnswerData> responses, Language language);

     QuestionType getQuestionType(long questionId);

     List<AnswerData> resolveAnswers(long questionId, List<SubmittedAnswerData> answers);

     @NotNull QuestionInteractionData recordInteraction(@NotNull NewInteractionData interaction);

     void updateStateFacts(long questionId, @Nullable List<BackendFactData> stateFacts);

     void gradeInteraction(long interactionId, @NotNull StrategyDecision decision);

     /** Записать ответ студента на уточняющий вопрос взаимодействия: идентификатор выбранного рассуждения, без него — другая причина. */
     void answerClarification(long interactionId, @Nullable Integer chosenReasoning);

     QuestionData getQuestion(Long questionId);

     @NotNull QuestionData getQuestionForClarification(long questionId);

     QuestionData getSolvedQuestion(Long questionId);

     Optional<Long> findQuestionOwnerUserId(Long questionId);

     @NotNull QuestionData saveQuestion(@NotNull QuestionData question, @Nullable QuestionRequestLogData questionRequestLog, @Nullable Long exerciseAttemptId);
}
