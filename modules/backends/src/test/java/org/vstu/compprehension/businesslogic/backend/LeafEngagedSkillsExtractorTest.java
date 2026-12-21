package org.vstu.compprehension.businesslogic.backend;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tpg.model.DomainSolvingModel;
import tpg.model.definition.loqi.DomainLoqiBuilder;
import tpg.model.definition.loqi.TreeLoqiBuilder;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.enums.Language;

import java.io.StringReader;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LeafEngagedSkillsExtractorTest {

    /** Верный ответ засчитывает навыки успешной альтернативы во вложенном дереве. */
    @Test
    void correctAlternativeInCalledTreeCreditsItsSkills() {
        // Arrange.
        var trace = judgeWithSubcall("""
                tpg Check(A: Answer) {
                    agg or {
                        _ -> { conclude: correct [ skill = " operand_identification ; ; numeric_result_type;"; ] };
                        _ -> { conclude: error [ skill = "true_division_result"; ] };
                        correct -> { conclude: correct };
                        error -> { conclude: error };
                        null -> { conclude: null };
                    }
                }
                """);

        // Act.
        var skills = LeafEngagedSkillsExtractor.extract(trace.results());

        // Assert.
        assertEquals(Set.of("operand_identification", "numeric_result_type"), skills.getCorrectlyApplied());
        assertEquals(Set.of(), skills.getViolated());
    }

    /** Ошибка во вложенном дереве учитывает только навыки нарушенных условий. */
    @Test
    void failedConditionInCalledTreeReportsViolatedSkills() {
        // Arrange.
        var trace = judgeWithSubcall("""
                tpg Check(A: Answer) {
                    agg and {
                        _ -> { conclude: correct [ skill = "length_applicability"; ] };
                        _ -> { conclude: error [ skill = "operator_identification;; true_division_result "; ] };
                        correct -> { conclude: correct };
                        error -> { conclude: error };
                        null -> { conclude: null };
                    }
                }
                """);

        // Act.
        var skills = LeafEngagedSkillsExtractor.extract(trace.results());

        // Assert.
        assertEquals(Set.of("operator_identification", "true_division_result"), skills.getViolated());
        assertEquals(Set.of(), skills.getCorrectlyApplied());
    }

    /** Подсказка вложенного дерева использует параметры исходного вопроса в общей вводной фразе. */
    @Test
    void calledTreeUsesTheOriginalQuestionInTheHintPrefix() {
        // Arrange.
        var output = judgeWithSubcall("""
                tpg Check(B: Answer) {
                    conclude: correct [ skill = "numeric_result_type"; RU.explanation = "тип определён верно."; ]
                }
                """);

        // Act.
        var explanation = DecisionTreeExplanationCollector.collect(Explanation.Type.HINT, output.results(),
                output.root(), output.situation(), null, Language.RUSSIAN);

        // Assert.
        assertEquals("Ответ принят, тип определён верно.", explanation.toHyperText(Language.RUSSIAN).getText());
    }

    private static @NotNull DecisionTreeReasonerBackend.Output judgeWithSubcall(@NotNull String checkLoqi) {
        var model = DomainLoqiBuilder.buildDomain(new StringReader("""
                class Answer {}
                var A = obj submitted : Answer {}
                """));
        var main = TreeLoqiBuilder.buildTree(new StringReader("""
                tpg Main(A: Answer) {
                    conclude: subcall("check", A)
                }
                [ RU.hint_prefix = "${A is class:Answer ? 'Ответ принят' : 'Другой ответ'}, "; ]
                """));
        var check = TreeLoqiBuilder.buildTree(new StringReader(checkLoqi));
        var solvingModel = new DomainSolvingModel(model, Map.of(), Map.of("", main, "check", check));
        var input = new DecisionTreeReasonerBackend.Input(model, main, solvingModel);
        return new DecisionTreeReasonerBackend().judge(input);
    }
}
