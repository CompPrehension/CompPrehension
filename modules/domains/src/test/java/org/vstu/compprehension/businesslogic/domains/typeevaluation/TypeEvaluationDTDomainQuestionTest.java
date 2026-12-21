package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationDomainFixture.AVERAGE_OF_GRADES;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationDomainFixture.question;

class TypeEvaluationDTDomainQuestionTest {

    /** Студент получает выражение с разметкой для выбора типов без встроенной таблицы стилей. */
    @Test
    void questionContainsTypedExpressionWithoutStylesheet() {
        // Arrange.
        var bankQuestion = AVERAGE_OF_GRADES;

        // Act.
        var text = question(bankQuestion).getContent().getQuestionText();

        // Assert.
        assertTrue(text.contains("class=\"comp-ph-typed-expr\""));
        assertFalse(text.contains("<style"));
    }
}
