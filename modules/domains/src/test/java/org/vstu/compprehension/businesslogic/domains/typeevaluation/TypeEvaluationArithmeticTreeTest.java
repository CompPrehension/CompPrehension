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
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.foreignVariant;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.buildBinaryOperation;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.judgeSituation;

class TypeEvaluationArithmeticTreeTest {

    private static final String TRUE_DIVISION_SKILL = "true_division_result";
    private static final String NUMERIC_RESULT_SKILL = "numeric_result_type";
    private static final String SEQUENCE_OPERATION_SKILL = "sequence_operation_applicability";
    private static final String LANGUAGE_TRANSFER_SKILL = "language_semantics_transfer";

    /** Ответ по правилу типизации Python засчитывается. */
    @ParameterizedTest
    @CsvSource({
            "py_truediv, t_int,      t_int, t_float",
            "py_add,     t_int,      t_float, t_float",
            "py_floordiv, t_float,   t_int, t_float",
            "py_add,     t_bool,     t_bool, t_int",
            "py_add,     t_str,      t_str, t_str",
            "py_mul,     t_int,      t_list_int, t_list_int",
            "py_mul,     t_list_int, t_bool, t_list_int",
            "py_mul,     t_bool,     t_str, t_str",
            "py_mul,     t_list_int, t_float, t_error",
            "py_add,     t_str,      t_int, t_error",
    })
    void answerByTypingRuleIsCorrect(@NotNull String operation, @NotNull String left, @NotNull String right,
                                     @NotNull String answer) {
        // Arrange.
        var situation = buildBinaryOperation(operation, left, right, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** При склеивании кортежей сохраняются позиции обоих операндов, в том числе повторяющиеся типы. */
    @ParameterizedTest
    @CsvSource({
            "singleInt,  singleText, intText,    CORRECT",
            "singleInt,  singleText, textInt,    ERROR",
            "singleInt,  singleInt,  twoInts,    CORRECT",
            "singleInt,  singleInt,  singleInt,  ERROR",
            "emptyTuple, singleInt,  singleInt,  CORRECT",
            "singleInt,  legacy,     intText,    NULL",
    })
    void tupleConcatenationKeepsElementOrder(@NotNull String left, @NotNull String right,
                                             @NotNull String answer, @NotNull BranchResult expected) {
        // Arrange.
        var situation = """
                obj num : py_int {}
                obj textType : py_str { elementType(textType); }
                obj p0 : TuplePosition { index = 0; }
                obj p1 : TuplePosition { index = 1; }
                obj p2 : TuplePosition { index = 2; }
                obj emptyTuple : py_tuple { endPosition(p0); }
                obj singleInt : py_tuple { endPosition(p1); itemType<0>(num); }
                obj singleText : py_tuple { endPosition(p1); itemType<0>(textType); }
                obj intText : py_tuple { endPosition(p2); itemType<0>(num); itemType<1>(textType); }
                obj textInt : py_tuple { endPosition(p2); itemType<0>(textType); itemType<1>(num); }
                obj twoInts : py_tuple { endPosition(p2); itemType<0>(num); itemType<1>(num); }
                obj legacy : py_tuple { itemType<0>(textType); }
                obj x : Variable { hasType(%s); }
                obj y : Variable { hasType(%s); }
                var E = obj op : py_add { hasOperand<OperandPlacement:left>(x); hasOperand<OperandPlacement:right>(y); }
                var T = %s
                """.formatted(left, right, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(expected, verdict.result());
    }

    /** Повторение кортежа сохраняет порядок типов каждой копии, а при неизвестном множителе точная форма не выводится. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "one        | t_int  | intValue = 2;       | seq | n   | two             | CORRECT",
            "one        | t_int  | intValue = 2;       | seq | n   | one             | ERROR",
            "one        | t_int  | intValue = 3;       | n   | seq | three           | CORRECT",
            "pair       | t_int  | intValue = 2;       | seq | n   | twice           | CORRECT",
            "pair       | t_int  | intValue = 2;       | seq | n   | reordered       | ERROR",
            "pair       | t_int  | intValue = 0;       | seq | n   | emptyTuple      | CORRECT",
            "pair       | t_int  | intValue = -1;      | seq | n   | emptyTuple      | CORRECT",
            "pair       | t_int  | ''                  | seq | n   | twice           | NULL",
            "pair       | t_bool | isTruthy = true;    | seq | n   | pair            | CORRECT",
            "pair       | t_bool | isTruthy = false;   | n   | seq | emptyTuple      | CORRECT",
            "emptyTuple | t_int  | intValue = 4;       | seq | n   | emptyTuple      | CORRECT",
            "pair       | t_int  | intValue = 1000000; | seq | n   | twice           | ERROR",
            "one        | t_int  | intValue = 2;       | seq | n   | t_tuple_str_int | NULL"
    })
    void tupleRepetitionKeepsEveryCopyInOrder(@NotNull String sequence, @NotNull String factorType,
                                              @NotNull String value, @NotNull String left, @NotNull String right,
                                              @NotNull String answer, @NotNull BranchResult expected) {
        // Arrange.
        var situation = TYPES + """
                obj p0 : TuplePosition { index = 0; }
                obj p1 : TuplePosition { index = 1; }
                obj p2 : TuplePosition { index = 2; }
                obj p3 : TuplePosition { index = 3; }
                obj p4 : TuplePosition { index = 4; }
                obj emptyTuple : py_tuple { endPosition(p0); }
                obj one : py_tuple { endPosition(p1); itemType<0>(t_int); }
                obj two : py_tuple { endPosition(p2); itemType<0>(t_int); itemType<1>(t_int); }
                obj three : py_tuple { endPosition(p3); itemType<0>(t_int); itemType<1>(t_int); itemType<2>(t_int); }
                obj pair : py_tuple { endPosition(p2); itemType<0>(t_int); itemType<1>(t_str); }
                obj twice : py_tuple { endPosition(p4); itemType<0>(t_int); itemType<1>(t_str); itemType<2>(t_int); itemType<3>(t_str); }
                obj reordered : py_tuple { endPosition(p4); itemType<0>(t_int); itemType<1>(t_int); itemType<2>(t_str); itemType<3>(t_str); }
                obj seq : Variable { hasType(%s); }
                obj n : Literal { hasType(%s); %s }
                var E = obj op : py_mul { hasOperand<OperandPlacement:left>(%s); hasOperand<OperandPlacement:right>(%s); }
                var T = %s
                """.formatted(sequence, factorType, value, left, right, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(expected, verdict.result());
    }

    /** Целый результат деления объясняют типом операнда или правилами другого языка. */
    @Test
    void integerAnswerForTrueDivisionHasTwoHypotheses() {
        // Arrange.
        var situation = buildBinaryOperation("py_truediv", "t_int", "t_int", "t_int", foreignVariant("py_integer_division"));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE, "foreign_semantics"), verdict.hypotheses());
        assertEquals(Set.of(TRUE_DIVISION_SKILL, LANGUAGE_TRANSFER_SKILL), verdict.skills());
    }

    /** Тип, к которому не ведёт ни одно рассуждение, — ошибка без гипотез, объясняемая правилом деления. */
    @Test
    void unexplainedAnswerHasNoHypotheses() {
        // Arrange.
        var situation = buildBinaryOperation("py_truediv", "t_int", "t_int", "t_str");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(), verdict.hypotheses());
        assertEquals(Set.of(TRUE_DIVISION_SKILL), verdict.skills());
    }

    /** Ответ int при вещественном операнде объясняется только взятым типом операнда. */
    @Test
    void integerAnswerWithFloatOperandTakesOperandType() {
        // Arrange.
        var situation = buildBinaryOperation("py_add", "t_int", "t_float", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE), verdict.hypotheses());
        assertEquals(Set.of(NUMERIC_RESULT_SKILL), verdict.skills());
    }

    /** Ответ int на // с вещественным операндом объясняется и типом операнда, и верой в то, что // даёт целое. */
    @Test
    void integerAnswerForFloorDivisionOfFloatHasTwoHypotheses() {
        // Arrange.
        var situation = buildBinaryOperation("py_floordiv", "t_float", "t_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE, "floor_division_gives_integer"), verdict.hypotheses());
    }

    /** Ответ bool на сложение логических значений объясняется и типом операнда, и тем, что bool будто остаётся bool. */
    @Test
    void booleanAnswerForBooleanArithmeticHasTwoHypotheses() {
        // Arrange.
        var situation = buildBinaryOperation("py_add", "t_bool", "t_bool", "t_bool");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE, "boolean_arithmetic_stays_boolean"), verdict.hypotheses());
        assertEquals(Set.of(NUMERIC_RESULT_SKILL), verdict.skills());
    }

    /** Верный ответ засчитывается, даже если к нему приводит и ошибочное рассуждение. */
    @Test
    void correctAnswerAlsoReachedByMisconceptionIsAccepted() {
        // Arrange.
        var situation = buildBinaryOperation("py_add", "t_int", "t_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(RULE, OPERAND_TYPE), verdict.hypotheses());
    }

    /** Ответ int на сложение строк из цифр объясняется сложением как в других языках, где «+» складывает их как числа. */
    @Test
    void integerAnswerForNumericStringsIsAdditionOfOtherLanguages() {
        // Arrange.
        var situation = TYPES + """
                obj a : Literal { hasType(t_str); isNumericText = true; }
                obj b : Literal { hasType(t_str); isNumericText = true; }
                var E = obj op : py_add { hasOperand<OperandPlacement:left>(a); hasOperand<OperandPlacement:right>(b); }
                var T = t_int
                """ + foreignVariant("py_add_numeric_text");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("foreign_semantics"), verdict.hypotheses());
        assertEquals(Set.of(LANGUAGE_TRANSFER_SKILL), verdict.skills());
    }

    /** Ответ str на сложение строки с числом объясняется и типом операнда, и сложением, которое само превращает число в строку. */
    @Test
    void textAnswerForTextPlusNumberHasTwoHypotheses() {
        // Arrange.
        var situation = buildBinaryOperation("py_add", "t_str", "t_int", "t_str", foreignVariant("py_add_text_conversion"));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE, "foreign_semantics"), verdict.hypotheses());
    }

    /** Ответ list[int] при сложении списка и целого числа допускает три объяснения. */
    @Test
    void listAnswerForListPlusElementHasThreeHypotheses() {
        // Arrange.
        var situation = buildBinaryOperation("py_add", "t_list_int", "t_int", "t_list_int", foreignVariant("py_add_elementwise"));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(OPERAND_TYPE, "element_appended", "foreign_semantics"), verdict.hypotheses());
        assertEquals(Set.of(SEQUENCE_OPERATION_SKILL, LANGUAGE_TRANSFER_SKILL), verdict.skills());
    }

    /** Вещественное слагаемое нельзя принять за новый элемент списка целых чисел. */
    @Test
    void listPlusForeignNumberIsNotElementAppended() {
        // Arrange.
        var situation = buildBinaryOperation("py_add", "t_list_int", "t_float", "t_list_int", foreignVariant("py_add_elementwise"));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(Set.of(OPERAND_TYPE, "foreign_semantics"), verdict.hypotheses());
    }

    /** Правило другого языка объясняет ответ только тогда, когда меняет результат операции. */
    @Test
    void foreignReadingThatKeepsVerdictIsNotOffered() {
        // Arrange.
        var situation = buildBinaryOperation("py_truediv", "t_float", "t_int", "t_int", foreignVariant("py_integer_division"));

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of(OPERAND_TYPE)), verdict.reasonings());
    }

    /** Ответ «ошибка» на допустимую арифметику объясняется тем, что студент счёл операцию неприменимой к этим операндам. */
    @ParameterizedTest
    @CsvSource({
            "py_truediv, t_int, t_int,   numeric_result_type",
            "py_add,     t_int, t_float, numeric_result_type",
            "py_add,     t_int, t_int,   numeric_result_type",
            "py_add,     t_str, t_str,   sequence_operation_applicability",
            "py_mul,     t_list_int, t_int, sequence_operation_applicability",
    })
    void errorForApplicableArithmeticIsInapplicableAssumed(@NotNull String operation,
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

    /** Ответ AttributeError на str + int объясняется путаницей видов ошибок: операция неприменима, но ошибка другая. */
    @Test
    void errorOfOtherKindForInapplicableArithmeticIsErrorKindConfused() {
        // Arrange.
        var situation = buildBinaryOperation("py_add", "t_str", "t_int", "t_attribute_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("error_kind_confused"), verdict.hypotheses());
        assertEquals(Set.of("error_kind"), verdict.skills());
    }

}
