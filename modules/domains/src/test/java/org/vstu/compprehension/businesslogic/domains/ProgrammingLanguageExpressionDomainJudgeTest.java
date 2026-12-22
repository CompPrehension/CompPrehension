package org.vstu.compprehension.businesslogic.domains;

import org.junit.jupiter.api.Test;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.enums.Language;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.answers;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.verdict;

class ProgrammingLanguageExpressionDomainJudgeTest {

    /** При выборе второго плюса русское объяснение указывает, какой оператор нужно выполнить раньше. */
    @Test
    void choosingSecondPlusExplainsOperatorOrderInRussian() {
        // Arrange.
        var domain = new ProgrammingLanguageExpressionDomain(
                new DomainFixtures.BundleLocalizationService(
                        ProgrammingLanguageExpressionDomain.RESOURCES_LOCATION + "programming-language-expression-domain-messages"),
                new DomainFixtures.SeededRandomProvider(), null);
        var template = domain.getQuestionTemplates().stream()
                .map(question -> question.getContent())
                .filter(content -> "a + b + c".equals(content.getQuestionText()))
                .findFirst().orElseThrow();
        var content = template.toBuilder()
                .statementFacts(domain.getBackendFacts(template.getStatementFacts()))
                .build();
        var tags = domain.getDefaultQuestionTags(content.getQuestionDomainType());
        var question = QuestionData.of(domain.solveQuestion(content, tags));
        var secondPlus = question.getContent().getAnswerObjects().get(1);

        // Act.
        var result = domain.judgeAnswer(question, answers(secondPlus), tags, Language.RUSSIAN);

        // Assert.
        var explanation = verdict(result).explanation().toHyperText(Language.RUSSIAN).getText();
        assertTrue(explanation.contains("оператор + на позиции 2 нужно выполнить раньше, чем оператор + на позиции 4"),
                explanation);
    }
}
