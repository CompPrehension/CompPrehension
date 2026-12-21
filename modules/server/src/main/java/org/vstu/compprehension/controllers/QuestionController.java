package org.vstu.compprehension.controllers;

import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.vstu.compprehension.frontend.AuthFrontendService;
import org.vstu.compprehension.frontend.ExerciseAttemptFrontendService;
import org.vstu.compprehension.frontend.UserFrontendService;
import org.vstu.compprehension.frontend.dto.InteractionDto;
import org.vstu.compprehension.frontend.dto.SupplementaryFeedbackDto;
import org.vstu.compprehension.frontend.dto.SupplementaryQuestionDto;
import org.vstu.compprehension.frontend.dto.SupplementaryQuestionRequestDto;
import org.vstu.compprehension.frontend.dto.feedback.AnswerResultDto;
import org.vstu.compprehension.frontend.dto.feedback.ClarificationAnswerDto;
import org.vstu.compprehension.frontend.dto.feedback.FeedbackDto;
import org.vstu.compprehension.frontend.dto.question.QuestionDto;
import org.vstu.compprehension.businesslogic.auth.AuthObjects.SystemCapability;

@Controller
@RequestMapping("api/question")
@Log4j2
@RequiredArgsConstructor
public class QuestionController {
    private final ExerciseAttemptFrontendService exerciseAttemptService;
    private final UserFrontendService userService;
    private final AuthFrontendService authService;

    /**
     * Add an answer to the question
     * @param interaction Interaction object
     * @return Feedback
     * @throws Exception Something got wrong
     */
    @RequestMapping(value = {"addQuestionAnswer"}, method = { RequestMethod.POST }, produces = "application/json",
            consumes = "application/json")
    @ResponseBody
    public @NotNull AnswerResultDto addQuestionAnswer(@RequestBody @NotNull InteractionDto interaction) throws Exception {
        var userId = userService.getCurrentUserId();
        authService.ensureCanWriteQuestion(userId, interaction.getQuestionId());
        return exerciseAttemptService.addQuestionAnswer(interaction);
    }

    /** Ответ студента на уточняющий вопрос о причине его ответа. */
    @RequestMapping(value = {"answerClarification"}, method = { RequestMethod.POST }, produces = "application/json",
            consumes = "application/json")
    @ResponseBody
    public @NotNull FeedbackDto answerClarification(@RequestBody @NotNull ClarificationAnswerDto answer) {
        var userId = userService.getCurrentUserId();
        authService.ensureCanWriteQuestion(userId, answer.questionId());
        return exerciseAttemptService.answerClarification(answer);
    }

    /**
     * Add an answer to the question
     * @param interaction Interaction object
     * @return Feedback
     * @throws Exception Something got wrong
     */
    @RequestMapping(value = {"addSupplementaryQuestionAnswer"}, method = { RequestMethod.POST }, produces = "application/json",
            consumes = "application/json")
    @ResponseBody
    public SupplementaryFeedbackDto addSupplementaryQuestionAnswer(@RequestBody InteractionDto interaction) throws Exception {
        var userId = userService.getCurrentUserId();
        authService.ensureCanWriteQuestion(userId, interaction.getQuestionId());
        return exerciseAttemptService.addSupplementaryQuestionAnswer(interaction);
    }

    /**
     * Generate new question for exercise attempt
     * @param attemptId Exercise attempt id
     * @return Question
     * @throws Exception Something got wrong
     */
    @RequestMapping(value = {"generate"}, method = { RequestMethod.GET })
    @ResponseBody
    public QuestionDto generateQuestion(@RequestParam Long attemptId) throws Exception {
        var userId = userService.getCurrentUserId();
        authService.ensureCanWriteAttempt(userId, attemptId);
        return exerciseAttemptService.generateQuestion(attemptId);
    }

    /**
     * Generate new question by metadata
     * @param metadataId Exercise attempt id
     * @return Question
     * @throws Exception Something got wrong
     */
    @RequestMapping(value = {"generateByMetadata"}, method = { RequestMethod.GET })
    @ResponseBody
    public QuestionDto generateQuestionByMetadata(@RequestParam Integer metadataId) throws Exception {
        var userId = userService.getCurrentUserId();
        authService.ensureAuthorized(userId, SystemCapability.DEBUG_BANK_QUESTION);

        return exerciseAttemptService.generateQuestionByMetadata(metadataId, userService.getCurrentUserLanguage());
    }

    /**
     * Generate new supplementary question
     * @param questionRequest QuestionRequest
     * @return Question
     * @throws Exception Something got wrong
     */
    @RequestMapping(value = {"generateSupplementaryQuestion"}, method = { RequestMethod.POST })
    @ResponseBody
    public SupplementaryQuestionDto generateSupplementaryQuestion(@RequestBody SupplementaryQuestionRequestDto questionRequest) throws Exception {
        var userId = userService.getCurrentUserId();
        authService.ensureCanWriteQuestion(userId, questionRequest.getQuestionId());
        return exerciseAttemptService.generateSupplementaryQuestion(questionRequest.getQuestionId(), questionRequest.getViolatedKnowledge());
    }

    /**
     * Get question by id
     * @param questionId Question Id
     * @return Question
     * @throws Exception Something got wrong
     */
    @RequestMapping(method = { RequestMethod.GET })
    @ResponseBody
    public QuestionDto getQuestion(@RequestParam Long questionId) throws Exception {
        var userId = userService.getCurrentUserId();
        authService.ensureCanReadQuestion(userId, questionId);
        return exerciseAttemptService.getQuestion(questionId);
    }

    /**
     * Generate next correct answer
     * @param questionId Question Id
     * @return Next correct answer
     * @throws Exception Something got wrong
     */
    @RequestMapping(value = {"generateNextCorrectAnswer"}, method = { RequestMethod.GET })
    @ResponseBody
    public FeedbackDto generateNextCorrectAnswer(@RequestParam Long questionId) throws Exception {
        var userId = userService.getCurrentUserId();
        authService.ensureCanWriteQuestion(userId, questionId);
        return exerciseAttemptService.generateNextCorrectAnswer(questionId);
    }
}
