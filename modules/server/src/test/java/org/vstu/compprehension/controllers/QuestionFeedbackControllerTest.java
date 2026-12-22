package org.vstu.compprehension.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.vstu.compprehension.authorization.AbstractAuthorizationTest;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.frontend.ExerciseAttemptFrontendService;
import org.vstu.compprehension.frontend.dto.AnswerDto;
import org.vstu.compprehension.frontend.dto.InteractionDto;
import org.vstu.compprehension.infrastructure.TestData;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QuestionFeedbackControllerTest extends AbstractAuthorizationTest {

    @Autowired private ObjectMapper objectMapper;
    @Autowired private ExerciseAttemptFrontendService service;

    /** По нарушенному правилу из объяснения ошибки студент может запросить дополнительный вопрос. */
    @Test
    void supplementaryQuestionIsRequestedByViolatedKnowledge() throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var bankQuestion = TestData.ExpressionBank.PARENTHESES_AND_UNARY_MINUS;
        var question = service.generateQuestionByMetadata(bankQuestion.metadataId(), Language.ENGLISH);
        var answerId = bankQuestion.operatorAt(1);
        var mistake = new InteractionDto(question.getQuestionId(), new AnswerDto[] { new AnswerDto(answerId, answerId, true, null) });

        // Act & Assert.
        var response = mockMvc.perform(post("/api/question/addQuestionAnswer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mistake)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedback.messages[0].knowledge[0].canCreateSupplementaryQuestion").value(true))
                .andReturn().getResponse().getContentAsString();
        var violated = objectMapper.readTree(response).at("/feedback/messages/0/knowledge/0/name").asString();
        var result = mockMvc.perform(post("/api/question/generateSupplementaryQuestion")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("questionId", question.getQuestionId(),
                        "violatedKnowledge", new String[] { violated }))));
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("QUESTION"))
                .andExpect(jsonPath("$.question.domainId").value(TestData.Exercises.DOMAIN_ID))
                .andExpect(jsonPath("$.question.hasDomainStyle").value(false));
    }
}
