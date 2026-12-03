package org.vstu.compprehension.services;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.data.question.AnswerObjectData;
import org.vstu.compprehension.data.question.BackendFactData;
import org.vstu.compprehension.data.question.NewInteractionAnswerData;
import org.vstu.compprehension.data.question.NewInteractionData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.SubmittedAnswerData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.data.questionoptions.MultiChoiceOptionsData;
import org.vstu.compprehension.enums.InteractionType;
import org.vstu.compprehension.enums.QuestionType;
import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;
import org.vstu.compprehension.infrastructure.TestData;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Transactional
class QuestionStateFactsTest extends AbstractIntegrationTest {

    private static final int OPTION_ID = 0;
    private static final List<BackendFactData> FIRST_STATE = List.of(new BackendFactData("act_1", "executesId", "1"));
    private static final List<BackendFactData> SECOND_STATE = List.of(new BackendFactData("act_2", "executesId", "2"));

    @Autowired private QuestionDataService questionService;
    @PersistenceContext private EntityManager entityManager;

    /** Состояние решения после верного ответа видно при следующем чтении вопроса в той же транзакции. */
    @Test
    void stateOfCorrectAnswerIsReadBackInSameTransaction() {
        // Arrange.
        var question = singleOptionQuestion();
        questionService.getQuestion(question.getId());

        // Act.
        recordAnswer(question, List.of(), FIRST_STATE);
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertEquals(FIRST_STATE, reloaded.getStateFacts());
    }

    /** Следующий верный ответ заменяет состояние решения своим. */
    @Test
    void nextCorrectAnswerReplacesState() {
        // Arrange.
        var question = singleOptionQuestion();
        recordAnswer(question, List.of(), FIRST_STATE);

        // Act.
        recordAnswer(question, List.of(), SECOND_STATE);
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertEquals(SECOND_STATE, reloaded.getStateFacts());
    }

    /** Неверный ответ не меняет состояние решения. */
    @Test
    void wrongAnswerKeepsState() {
        // Arrange.
        var question = singleOptionQuestion();
        recordAnswer(question, List.of(), FIRST_STATE);

        // Act.
        recordAnswer(question, List.of(ViolationData.builder().lawName("some_law").build()), null);
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertEquals(FIRST_STATE, reloaded.getStateFacts());
    }

    /** Верный ответ без состояния сбрасывает прежнее: оно относится к другим ответам. */
    @Test
    void correctAnswerWithoutStateClearsState() {
        // Arrange.
        var question = singleOptionQuestion();
        recordAnswer(question, List.of(), FIRST_STATE);

        // Act.
        recordAnswer(question, List.of(), null);
        entityManager.clear();
        var reloaded = questionService.getQuestion(question.getId());

        // Assert.
        assertNull(reloaded.getStateFacts());
    }

    private void recordAnswer(QuestionData question, List<ViolationData> violations, List<BackendFactData> stateFacts) {
        questionService.recordInteraction(new NewInteractionData(question.getId(), InteractionType.SEND_RESPONSE,
                List.of(new NewInteractionAnswerData(null,
                        new SubmittedAnswerData.Choice(OPTION_ID, MultiChoiceOptionsData.SWITCH_ON, null))),
                violations, List.of(), 1), stateFacts);
    }

    private QuestionData singleOptionQuestion() {
        var option = AnswerObjectData.builder()
                .answerId(OPTION_ID)
                .hyperText("the only option")
                .domainInfo("")
                .build();
        return questionService.saveQuestion(QuestionData.of(QuestionContentData.builder()
                .domainId(TestData.Exercises.DOMAIN_ID)
                .questionType(QuestionType.MULTI_CHOICE)
                .questionText("Pick it")
                .questionDomainType("StateFactsTest")
                .options(new MultiChoiceOptionsData())
                .answerObjects(List.of(option))
                .build()), null, null);
    }
}
