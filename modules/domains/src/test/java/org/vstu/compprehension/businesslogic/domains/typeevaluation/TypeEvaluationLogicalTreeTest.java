package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import tpg.model.nodes.BranchResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.INAPPLICABLE_ASSUMED;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.OPERAND_TYPE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.RULE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.TYPES;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.similarOperator;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.judgeSituation;

class TypeEvaluationLogicalTreeTest {

    private static final String RETURNED_OPERAND_SKILL = "logical_returned_operand";
    private static final String TRUTHINESS_MISJUDGED = "truthiness_misjudged";
    private static final String OPERATOR_CONFUSED = "operator_confused";

    /** and и or возвращают операнд, выбранный по истинности левого: or — первый истинный, and — первый ложный. */
    @ParameterizedTest
    @CsvSource({
            "py_or,  t_str,  false, t_list_int, t_list_int",
            "py_or,  t_str,  true,  t_list_int, t_str",
            "py_and, t_int,  false, t_str,      t_int",
            "py_and, t_int,  true,  t_str,      t_str",
            "py_or,  t_bool, true,  t_int,      t_bool",
    })
    void answerWithReturnedOperandTypeIsCorrect(@NotNull String operation, @NotNull String leftType, boolean leftTruthy,
                                                @NotNull String rightType, @NotNull String answer) {
        // Arrange.
        var situation = buildLogicalOperation(operation, leftType, leftTruthy, rightType, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** Ошибки в истинности и выборе оператора могут вместе привести к верному типу результата or. */
    @Test
    void correctAnswerOfOrIsReachedByTwoCancellingErrors() {
        // Arrange.
        var situation = buildLogicalOperation("py_or", "t_str", true, "t_list_int", "t_str", similarOperator("py_and"));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(Set.of(RULE), Set.of(TRUTHINESS_MISJUDGED, OPERATOR_CONFUSED)), verdict.reasonings());
    }

    /** Если операнды одного типа, ответ объясняет и одна ошибка, поэтому две ошибки сразу в рассуждения не входят. */
    @Test
    void cancellingErrorsAreNotAddedWhenOneErrorExplainsAnswer() {
        // Arrange.
        var situation = buildLogicalOperation("py_and", "t_int", true, "t_int", "t_int", similarOperator("py_or"));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(Set.of(RULE), Set.of(TRUTHINESS_MISJUDGED), Set.of(OPERATOR_CONFUSED)), verdict.reasonings());
    }

    /** Выбор другого операнда объясняют неверной истинностью левого операнда или путаницей and и or. */
    @ParameterizedTest
    @CsvSource({"py_or, t_str, t_list_int, t_list_int, py_and", "py_and, t_int, t_str, t_int, py_or"})
    void otherOperandTypeHasTwoExplanations(@NotNull String operation, @NotNull String left,
                                            @NotNull String right, @NotNull String answer, @NotNull String similar) {
        // Arrange.
        var situation = buildLogicalOperation(operation, left, true, right, answer, similarOperator(similar));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(TRUTHINESS_MISJUDGED, OPERATOR_CONFUSED), verdict.hypotheses());
        assertEquals(Set.of(RETURNED_OPERAND_SKILL, "operator_identification"), verdict.skills());
    }

    /** Ответ bool на or над небулевыми операндами объясняется верой в то, что and/or дают логическое значение. */
    @Test
    void booleanAnswerForOrIsLogicalGivesBoolean() {
        // Arrange.
        var situation = buildLogicalOperation("py_or", "t_str", false, "t_list_int", "t_bool");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("logical_gives_boolean"), verdict.hypotheses());
    }

    /** Тип, не совпадающий ни с одним операндом и не bool, — ошибка без гипотез в навыке возвращаемого операнда. */
    @Test
    void unrelatedTypeForOrHasNoHypotheses() {
        // Arrange.
        var situation = buildLogicalOperation("py_or", "t_str", false, "t_list_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(), verdict.hypotheses());
        assertEquals(Set.of(RETURNED_OPERAND_SKILL), verdict.skills());
    }

    /** Отрицание даёт bool независимо от типа операнда. */
    @Test
    void negationGivesBoolean() {
        // Arrange.
        var situation = buildNegation("t_list_int", "t_bool");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(RULE), verdict.hypotheses());
    }

    /** Тип операнда в ответе на отрицание объясняется тем, что студент сохранил тип операнда. */
    @Test
    void operandTypeForNegationIsOperandType() {
        // Arrange.
        var situation = buildNegation("t_list_int", "t_list_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE), verdict.hypotheses());
        assertEquals(Set.of("negation_result"), verdict.skills());
    }

    /** Ответ «ошибка» на and или or объясняется тем, что студент счёл операцию неприменимой к этим операндам. */
    @ParameterizedTest
    @CsvSource({
            "py_or,  true",
            "py_or,  false",
            "py_and, true",
            "py_and, false",
    })
    void errorForReturningLogicalOperationIsInapplicableAssumed(@NotNull String operation, boolean leftTruthy) {
        // Arrange.
        var situation = buildLogicalOperation(operation, "t_str", leftTruthy, "t_list_int", "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
        assertEquals(Set.of(RETURNED_OPERAND_SKILL), verdict.skills());
    }

    /** Ответ «ошибка» на отрицание объясняется тем, что студент счёл его неприменимым к операнду. */
    @Test
    void errorForNegationIsInapplicableAssumed() {
        // Arrange.
        var situation = buildNegation("t_list_int", "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
        assertEquals(Set.of("negation_result"), verdict.skills());
    }

    private static @NotNull String buildLogicalOperation(@NotNull String operation, @NotNull String leftType, boolean leftTruthy,
                                                         @NotNull String rightType, @NotNull String answerType,
                                                         @NotNull String... readings) {
        return TYPES + """
                obj a : Variable { hasType(%s); isTruthy = %s; }
                obj b : Variable { hasType(%s); }
                var E = obj op : %s { hasOperand<OperandPlacement:left>(a); hasOperand<OperandPlacement:right>(b); }
                var T = %s
                """.formatted(leftType, leftTruthy, rightType, operation, answerType) + String.join("", readings);
    }

    private static @NotNull String buildNegation(@NotNull String operandType, @NotNull String answerType) {
        return TYPES + """
                obj a : Variable { hasType(%s); }
                var E = obj op : py_not { hasOperand<OperandPlacement:left>(a); }
                var T = %s
                """.formatted(operandType, answerType);
    }
}
