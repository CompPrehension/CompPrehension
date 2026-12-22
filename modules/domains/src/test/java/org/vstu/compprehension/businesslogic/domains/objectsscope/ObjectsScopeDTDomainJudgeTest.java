package org.vstu.compprehension.businesslogic.domains.objectsscope;

import org.junit.jupiter.api.Test;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.enums.Language;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.answers;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.verdict;
import static org.vstu.compprehension.businesslogic.domains.objectsscope.ObjectsScopeDomainFixture.LIFE_TIME_GLOBAL_VARIABLE;
import static org.vstu.compprehension.businesslogic.domains.objectsscope.ObjectsScopeDomainFixture.answer;
import static org.vstu.compprehension.businesslogic.domains.objectsscope.ObjectsScopeDomainFixture.bankQuestion;
import static org.vstu.compprehension.businesslogic.domains.objectsscope.ObjectsScopeDomainFixture.domain;

class ObjectsScopeDTDomainJudgeTest {

    /** Завершать трассу до конца времени жизни глобальной переменной нельзя. */
    @Test
    void endBeforeGlobalVariableStepsIsExplainedByGlobalLifetime() {
        // Arrange.
        var question = bankQuestion(LIFE_TIME_GLOBAL_VARIABLE);

        // Act.
        var judgement = verdict(domain().judgeAnswer(question, answers(answer(question, "EndObject")), List.of(), Language.RUSSIAN));

        // Assert.
        assertFalse(judgement.isAnswerCorrect());
        assertEquals(List.of("incorrectSteps"), judgement.violations().stream().map(ViolationData::getKnowledgeName).toList());
        var explanation = judgement.explanation().toHyperText(Language.RUSSIAN).getText();
        assertTrue(explanation.contains("\"b\" существует, так как является глобальной"), explanation);
    }
}
