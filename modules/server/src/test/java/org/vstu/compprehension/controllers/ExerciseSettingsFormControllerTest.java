package org.vstu.compprehension.controllers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.vstu.compprehension.authorization.AbstractAuthorizationTest;
import org.vstu.compprehension.infrastructure.TestData;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExerciseSettingsFormControllerTest extends AbstractAuthorizationTest {

    private static final String ADAPTIVE_STRATEGY_ID = "GradeConfidenceBaseStrategy";

    @Autowired private ObjectMapper objectMapper;

    /** Настройки реакции на ответы, заданные в форме упражнения, сохраняются через карточку и возвращаются с ней. */
    @Test
    void answerReactionIsSavedAndReturnedWithExerciseCard() throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var card = loadCard();
        card.withObject("options").set("answerReaction",
                objectMapper.readTree("{\"correctAnswerClarification\": {\"mode\": \"ALWAYS\"}}"));

        // Act.
        var saved = saveCard(card);

        // Assert.
        saved.andExpect(status().isOk());
        mockMvc.perform(get("/api/exercise").param("id", String.valueOf(TestData.Exercises.GLOBAL_POOL_ID)))
                .andExpect(jsonPath("$.options.answerReaction.reasoningSelection").value("FEWEST_ERRORS"))
                .andExpect(jsonPath("$.options.answerReaction.wrongAnswerClarification").value("WHEN_AMBIGUOUS"))
                .andExpect(jsonPath("$.options.answerReaction.correctAnswerClarification.mode").value("ALWAYS"))
                .andExpect(jsonPath("$.options.answerReaction.correctAnswerClarification.streakLength").value(7));
    }

    /** Стратегия, выбранная для этапа в форме упражнения, сохраняется в карточке упражнения. */
    @Test
    void stageStrategyIsSavedAndReturnedWithExerciseCard() throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var card = loadCard();
        var stage = (ObjectNode) card.get("stages").get(0);
        stage.put("strategyId", ADAPTIVE_STRATEGY_ID);

        // Act.
        var saved = saveCard(card);

        // Assert.
        saved.andExpect(status().isOk());
        mockMvc.perform(get("/api/exercise").param("id", String.valueOf(TestData.Exercises.GLOBAL_POOL_ID)))
                .andExpect(jsonPath("$.stages[0].strategyId").value(ADAPTIVE_STRATEGY_ID));
    }

    /** Неверные режимы и нецелые длины серии не должны молча заменяться допустимыми значениями. */
    @ParameterizedTest
    @ValueSource(strings = {
            "null", "{\"unknownSetting\":true}", "{\"reasoningSelection\":null}",
            "{\"wrongAnswerClarification\":0}", "{\"correctAnswerClarification\":null}",
            "{\"correctAnswerClarification\":{\"mode\":\"SOMETIMES\"}}",
            "{\"correctAnswerClarification\":{\"streakLength\":0}}",
            "{\"correctAnswerClarification\":{\"streakLength\":1.5}}",
            "{\"correctAnswerClarification\":{\"streakLength\":\"2\"}}",
            "{\"correctAnswerClarification\":{\"streakLength\":null}}"
    })
    void invalidReactionIsRejected(String settings) throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var card = loadCard();
        card.withObject("options").set("answerReaction", objectMapper.readTree(settings));

        // Act.
        var saved = saveCard(card);

        // Assert.
        saved.andExpect(status().isBadRequest());
    }

    private ObjectNode loadCard() throws Exception {
        return (ObjectNode) objectMapper.readTree(mockMvc.perform(get("/api/exercise")
                        .param("id", String.valueOf(TestData.Exercises.GLOBAL_POOL_ID)))
                .andReturn().getResponse().getContentAsString());
    }

    private ResultActions saveCard(ObjectNode card) throws Exception {
        return mockMvc.perform(post("/api/exercise")
                .contentType(MediaType.APPLICATION_JSON)
                .content(card.toString()));
    }
}
