package org.vstu.compprehension.controllers;

import org.jetbrains.annotations.NotNull;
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

    /** При повторном открытии карточки сохраняются выбранные преподавателем стратегия этапа и режимы уточнения. */
    @Test
    void exerciseCardKeepsStageStrategyAndClarificationSettings() throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var card = loadCard();
        ((ObjectNode) card.get("stages").get(0)).put("strategyId", ADAPTIVE_STRATEGY_ID);
        card.withObject("options").set("answerReaction", objectMapper.readTree("""
                {
                    "reasoningSelection": "ALL",
                    "wrongAnswerClarification": "ALWAYS",
                    "correctAnswerClarification": {"mode": "UNTIL_STREAK", "streakLength": 3}
                }
                """));

        // Act.
        var saved = saveCard(card);

        // Assert.
        saved.andExpect(status().isOk());
        mockMvc.perform(get("/api/exercise").param("id", String.valueOf(TestData.Exercises.GLOBAL_POOL_ID)))
                .andExpect(jsonPath("$.stages[0].strategyId").value(ADAPTIVE_STRATEGY_ID))
                .andExpect(jsonPath("$.options.answerReaction.reasoningSelection").value("ALL"))
                .andExpect(jsonPath("$.options.answerReaction.wrongAnswerClarification").value("ALWAYS"))
                .andExpect(jsonPath("$.options.answerReaction.correctAnswerClarification.mode").value("UNTIL_STREAK"))
                .andExpect(jsonPath("$.options.answerReaction.correctAnswerClarification.streakLength").value(3));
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
    void invalidReactionIsRejected(@NotNull String settings) throws Exception {
        // Arrange.
        actingAs(TestData.Users.GLOBAL_EXERCISE_AUTHOR_ID);
        var card = loadCard();
        card.withObject("options").set("answerReaction", objectMapper.readTree(settings));

        // Act.
        var saved = saveCard(card);

        // Assert.
        saved.andExpect(status().isBadRequest());
    }

    private @NotNull ObjectNode loadCard() throws Exception {
        return (ObjectNode) objectMapper.readTree(mockMvc.perform(get("/api/exercise")
                        .param("id", String.valueOf(TestData.Exercises.GLOBAL_POOL_ID)))
                .andReturn().getResponse().getContentAsString());
    }

    private @NotNull ResultActions saveCard(@NotNull ObjectNode card) throws Exception {
        return mockMvc.perform(post("/api/exercise")
                .contentType(MediaType.APPLICATION_JSON)
                .content(card.toString()));
    }
}
