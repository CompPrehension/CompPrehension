package org.vstu.compprehension.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.vstu.compprehension.authorization.AbstractAuthorizationTest;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.frontend.ExerciseAttemptFrontendService;
import org.vstu.compprehension.infrastructure.TestData;
import org.vstu.compprehension.services.QuestionDataService;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DomainControllerTest extends AbstractAuthorizationTest {
    @Autowired private ExerciseAttemptFrontendService service;
    @Autowired private QuestionDataService questions;

    /** Вопрос отдаётся отдельно от стилей домена, браузер может проверить актуальность CSS. */
    @Test
    void questionIdentifiesDomainWithRevalidatedStyle() throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var question = service.generateQuestionByMetadata(TestData.TypeEvaluationBank.GRADE_COUNT_METADATA_ID, Language.RUSSIAN);
        var stored = questions.getQuestion(question.getQuestionId()).getContent().getQuestionText();
        var url = "/api/domains/type_eval_dt/question-style";

        // Act.
        var reopened = mockMvc.perform(get("/api/question").param("questionId", question.getQuestionId().toString()));
        var changed = mockMvc.perform(get(url).header(HttpHeaders.IF_NONE_MATCH, "\"previous-version\""));
        var tag = changed.andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        var unchanged = mockMvc.perform(get(url).header(HttpHeaders.IF_NONE_MATCH, tag));

        // Assert.
        assertTrue(stored.contains("class=\"comp-ph-typed-expr\""));
        assertFalse(stored.contains("<style"));
        reopened.andExpect(status().isOk())
                .andExpect(jsonPath("$.domainId").value("type_eval_dt"))
                .andExpect(jsonPath("$.hasDomainStyle").value(true))
                .andExpect(jsonPath("$.text").value(stored));
        changed.andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(content().string(containsString(".comp-ph-typed-expr")));
        unchanged.andExpect(status().isNotModified()).andExpect(content().string(""));
    }

    /** Для домена без таблицы стилей запрос CSS возвращает 404. */
    @Test
    void domainWithoutQuestionStyleHasNoStylesheet() throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_STUDENT_ID);

        // Act & Assert.
        mockMvc.perform(get("/api/domains/{id}/question-style", TestData.Exercises.DOMAIN_ID))
                .andExpect(status().isNotFound());
    }
}
