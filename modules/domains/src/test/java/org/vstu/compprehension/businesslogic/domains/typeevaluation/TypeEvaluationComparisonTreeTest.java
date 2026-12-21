package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import org.jetbrains.annotations.NotNull;
import tpg.model.nodes.BranchResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.INAPPLICABLE_ASSUMED;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.OPERAND_TYPE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.RULE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.buildBinaryOperation;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.judgeSituation;

class TypeEvaluationComparisonTreeTest {

    private static final String ORDERING_SKILL = "ordering_comparison";
    private static final String MEMBERSHIP_SKILL = "membership_test";
    private static final String INAPPLICABLE_GIVES_BOOLEAN = "inapplicable_comparison_gives_boolean";

    /** Допустимое сравнение даёт логическое значение, а несовместимые типы приводят к ошибке. */
    @ParameterizedTest
    @CsvSource({
            "py_eq, t_int,          t_str,          t_bool",
            "py_ne, t_list_int,     t_int,          t_bool",
            "py_lt, t_int,          t_float,        t_bool",
            "py_lt, t_bool,         t_int,          t_bool",
            "py_ge, t_str,          t_str,          t_bool",
            "py_lt, t_list_int,     t_list_int,     t_bool",
            "py_lt, t_str,          t_int,          t_error",
            "py_gt, t_dict_str_int, t_dict_str_int, t_error",
            "py_in, t_int,          t_list_int,     t_bool",
            "py_in, t_str,          t_str,          t_bool",
            "py_in, t_str,          t_dict_str_int, t_bool",
            "py_in, t_int,          t_dict_str_int, t_bool",
            "py_in, t_list_int,     t_dict_str_int, t_error",
            "py_in, t_dict_str_int, t_dict_str_int, t_error",
            "py_in, t_tuple_list,   t_dict_str_int, t_error",
            "py_in, t_tuple_str_int,t_dict_str_int, t_bool",
            "py_in, t_list_int,     t_list_int,     t_bool",
            "py_in, t_int,          t_str,          t_error",
            "py_in, t_int,          t_int,          t_error",
    })
    void answerByComparisonRuleIsCorrect(@NotNull String operation, @NotNull String left,
                                         @NotNull String right, @NotNull String answer) {
        // Arrange.
        var situation = buildBinaryOperation(operation, left, right, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** Тип операнда в ответе на сравнение чисел объясняется тем, что студент сохранил тип операнда. */
    @Test
    void operandTypeForOrderingIsOperandType() {
        // Arrange.
        var situation = buildBinaryOperation("py_lt", "t_int", "t_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE), verdict.hypotheses());
        assertEquals(Set.of(ORDERING_SKILL), verdict.skills());
    }

    /** Ответ bool на сравнение строки с числом объясняется тем, что студент считает такие значения сравнимыми. */
    @Test
    void booleanForIncomparableTypesIsInapplicableComparison() {
        // Arrange.
        var situation = buildBinaryOperation("py_lt", "t_str", "t_int", "t_bool");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_GIVES_BOOLEAN), verdict.hypotheses());
        assertEquals(Set.of(ORDERING_SKILL), verdict.skills());
    }

    /** Ответ bool при недопустимом поиске означает, что студент считает проверку вхождения применимой всегда. */
    @ParameterizedTest
    @CsvSource({"t_int, t_str", "t_list_int, t_dict_str_int"})
    void booleanForInvalidMembershipTestIsAMisconception(@NotNull String element, @NotNull String container) {
        // Arrange.
        var situation = buildBinaryOperation("py_in", element, container, "t_bool");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_GIVES_BOOLEAN), verdict.hypotheses());
        assertEquals(Set.of(MEMBERSHIP_SKILL), verdict.skills());
    }

    /** Тип искомого значения в ответе на проверку вхождения объясняется тем, что студент ждёт найденный элемент. */
    @Test
    void operandTypeForMembershipIsOperandType() {
        // Arrange.
        var situation = buildBinaryOperation("py_in", "t_int", "t_list_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE), verdict.hypotheses());
        assertEquals(Set.of(MEMBERSHIP_SKILL), verdict.skills());
    }

    /** Тип, не связанный ни с операндами, ни с bool, — ошибка без гипотез в навыке проверки на равенство. */
    @Test
    void unrelatedTypeForEqualityHasNoHypotheses() {
        // Arrange.
        var situation = buildBinaryOperation("py_eq", "t_int", "t_str", "t_list_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(), verdict.hypotheses());
        assertEquals(Set.of("equality_comparison"), verdict.skills());
    }
    /** Ответ «ошибка» на допустимое сравнение объясняется тем, что студент счёл сравнение неприменимым к этим значениям. */
    @ParameterizedTest
    @CsvSource({
            "py_eq, t_int, t_str,      equality_comparison",
            "py_lt, t_int, t_float,    ordering_comparison",
            "py_in, t_int, t_list_int, membership_test",
    })
    void errorForApplicableComparisonIsInapplicableAssumed(@NotNull String operation,
                                                           @NotNull String leftType, @NotNull String rightType, @NotNull String skill) {
        // Arrange.
        var situation = buildBinaryOperation(operation, leftType, rightType, "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
        assertEquals(Set.of(skill), verdict.skills());
    }

}
