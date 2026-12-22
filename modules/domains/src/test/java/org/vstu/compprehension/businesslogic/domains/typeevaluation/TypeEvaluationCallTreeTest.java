package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import tpg.model.nodes.BranchResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.INAPPLICABLE_ASSUMED;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.RULE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.TYPES;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.judgeSituation;

class TypeEvaluationCallTreeTest {

    private static final String ARGUMENT_TYPE = "argument_type";
    private static final String INAPPLICABLE_GIVES_RESULT = "inapplicable_call_gives_result";
    private static final String LENGTH_SKILL = "length_applicability";
    private static final String CONVERSION_SKILL = "conversion_applicability";

    /** Функция возвращает свой тип, если аргумент ей подходит: длина — у коллекций и строк, в число — числа и строки, в строку — что угодно. */
    @ParameterizedTest
    @CsvSource({
            "py_len,        t_str,          t_int",
            "py_len,        t_list_int,     t_int",
            "py_len,        t_dict_str_int, t_int",
            "py_len,        t_int,          t_error",
            "py_int_call,   t_str,          t_int",
            "py_int_call,   t_float,        t_int",
            "py_float_call, t_int,          t_float",
            "py_int_call,   t_list_int,     t_error",
            "py_str_call,   t_int,          t_str",
            "py_str_call,   t_list_int,     t_str",
    })
    void answerByCallRuleIsCorrect(@NotNull String function, @NotNull String argument, @NotNull String answer) {
        // Arrange.
        var situation = buildFunctionCall(function, argument, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** Функция ввода возвращает строку. */
    @Test
    void inputGivesText() {
        // Arrange.
        var situation = buildInputCall("t_str");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(RULE), verdict.hypotheses());
    }

    /** Числовой ответ на вызов функции ввода объясняется тем, что студент ждёт от неё число. */
    @ParameterizedTest
    @ValueSource(strings = {"t_int", "t_float"})
    void numericAnswerForInputIsInputReturnsNumber(@NotNull String answer) {
        // Arrange.
        var situation = buildInputCall(answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("input_returns_number"), verdict.hypotheses());
        assertEquals(Set.of("call_fixed_result"), verdict.skills());
    }

    /** Студент переносит тип аргумента на результат функции. */
    @ParameterizedTest
    @CsvSource({
            "py_len,      t_list_int, length_applicability",
            "py_int_call, t_float,    conversion_applicability",
            "py_str_call, t_int,      call_fixed_result",
    })
    void argumentTypeMistakenForResult(@NotNull String function, @NotNull String argument, @NotNull String skill) {
        // Arrange.
        var situation = buildFunctionCall(function, argument, argument);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(ARGUMENT_TYPE), verdict.hypotheses());
        assertEquals(Set.of(skill), verdict.skills());
    }

    /** Ответ int на длину числа объясняется и верой в то, что длина есть у всего, и типом аргумента. */
    @Test
    void integerForLengthOfNumberHasTwoHypotheses() {
        // Arrange.
        var situation = buildFunctionCall("py_len", "t_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_GIVES_RESULT, ARGUMENT_TYPE), verdict.hypotheses());
        assertEquals(Set.of(LENGTH_SKILL), verdict.skills());
    }

    /** Ответ int на преобразование списка в число объясняется тем, что студент считает преобразование возможным. */
    @Test
    void integerForConversionOfListIsInapplicableCall() {
        // Arrange.
        var situation = buildFunctionCall("py_int_call", "t_list_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_GIVES_RESULT), verdict.hypotheses());
        assertEquals(Set.of(CONVERSION_SKILL), verdict.skills());
    }

    /** Ответ «ошибка» на допустимый вызов объясняется тем, что студент счёл функцию неприменимой к аргументу. */
    @ParameterizedTest
    @CsvSource({
            "py_str_call, t_list_int, call_fixed_result",
            "py_len,      t_list_int, length_applicability",
            "py_int_call, t_str,      conversion_applicability",
    })
    void errorForApplicableCallIsInapplicableAssumed(@NotNull String function, @NotNull String argumentType, @NotNull String skill) {
        // Arrange.
        var situation = buildFunctionCall(function, argumentType, "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
        assertEquals(Set.of(skill), verdict.skills());
    }

    private static @NotNull String buildFunctionCall(@NotNull String function, @NotNull String argumentType,
                                                     @NotNull String answerType) {
        return TYPES + """
                obj x : Variable { hasType(%s); }
                var E = obj op : %s { hasOperand<OperandPlacement:left>(x); }
                var T = %s
                """.formatted(argumentType, function, answerType);
    }

    private static @NotNull String buildInputCall(@NotNull String answerType) {
        return TYPES + """
                var E = obj op : py_input {}
                var T = %s
                """.formatted(answerType);
    }
}
