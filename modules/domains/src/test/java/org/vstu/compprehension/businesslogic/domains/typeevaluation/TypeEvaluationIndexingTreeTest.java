package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import tpg.model.nodes.BranchResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.INAPPLICABLE_ASSUMED;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.RULE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.TYPES;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.judgeSituation;

class TypeEvaluationIndexingTreeTest {

    private static final String ELEMENT_SKILL = "indexed_element_type";
    private static final String CONTAINER_TYPE = "container_type";
    private static final String INDEX_TYPE = "index_type";
    private static final @NotNull String TUPLES = """
            obj p0 : TuplePosition { index = 0; }
            obj p1 : TuplePosition { index = 1; }
            obj p2 : TuplePosition { index = 2; }
            obj p3 : TuplePosition { index = 3; }
            obj t_int : py_int {}
            obj t_str : py_str { elementType(t_str); }
            obj t_error : py_TypeError {}
            obj source : py_tuple { endPosition(p3); itemType<0>(t_str); itemType<1>(t_int); itemType<2>(t_str); }
            obj prefix : py_tuple { endPosition(p2); itemType<0>(t_str); itemType<1>(t_int); }
            obj suffix : py_tuple { endPosition(p2); itemType<0>(t_int); itemType<1>(t_str); }
            obj emptyTuple : py_tuple { endPosition(p0); }
            """;

    /** При обращении по индексу учитываются тип контейнера и допустимость индекса или ключа. */
    @ParameterizedTest
    @CsvSource({
            "t_list_int,      t_int, t_int",
            "t_str,           t_int, t_str",
            "t_str,           t_bool, t_str",
            "t_list_int,      t_bool, t_int",
            "t_list_int,      t_float, t_error",
            "t_list_tuple,    t_bool, t_tuple_str_int",
            "t_tuple_str_int, t_float, t_error",
            "t_dict_str_int,  t_tuple_list, t_error",
            "t_list_list_int, t_int, t_list_int",
            "t_dict_str_int,  t_str, t_int",
            "t_list_int,      t_str, t_error",
            "t_int,           t_int, t_error",
            "t_dict_str_int,  t_list_int, t_error",
    })
    void answerByIndexingRuleIsCorrect(@NotNull String container, @NotNull String index, @NotNull String answer) {
        // Arrange.
        var situation = buildIndexing(container, index, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** В Python False выбирает первый элемент кортежа, True — второй. */
    @ParameterizedTest
    @CsvSource({"false, t_str", "true, t_int"})
    void booleanIndexSelectsTupleItem(boolean index, @NotNull String answer) {
        // Arrange.
        var situation = TUPLES + """
                obj flag : py_bool {}
                obj x : Variable { hasType(source); }
                obj i : Literal { hasType(flag); isTruthy = %s; }
                var E = obj op : py_index { hasOperand<OperandPlacement:left>(x); hasOperand<OperandPlacement:right>(i); }
                var T = %s
                """.formatted(index, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
    }

    /** Элемент кортежа имеет тип своей позиции, позиции считаются с нуля. */
    @ParameterizedTest
    @CsvSource({
            "0, t_str",
            "1, t_int",
    })
    void tupleItemHasTypeOfItsPosition(int position, @NotNull String answer) {
        // Arrange.
        var situation = buildTupleIndexing(position, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** Тип списка в ответе на обращение по индексу объясняется тем, что студент путает индекс со срезом. */
    @Test
    void containerTypeForListIndexingIsContainerType() {
        // Arrange.
        var situation = buildIndexing("t_list_int", "t_int", "t_list_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(CONTAINER_TYPE), verdict.hypotheses());
        assertEquals(Set.of(ELEMENT_SKILL), verdict.skills());
    }

    /** Ответ int на обращение к строке матрицы объясняется и пропущенным уровнем вложенности, и типом индекса. */
    @Test
    void innerElementTypeForNestedListHasTwoHypotheses() {
        // Arrange.
        var situation = buildIndexing("t_list_list_int", "t_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("nesting_level_skipped", INDEX_TYPE), verdict.hypotheses());
        assertEquals(Set.of(ELEMENT_SKILL), verdict.skills());
    }

    /** Тип ключа в ответе на обращение к словарю объясняется тем, что студент ждёт ключ вместо значения. */
    @Test
    void keyTypeForDictionaryAccessIsKeyInsteadOfValue() {
        // Arrange.
        var situation = buildIndexing("t_dict_str_int", "t_str", "t_str");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("key_instead_of_value"), verdict.hypotheses());
        assertEquals(Set.of("mapping_value_access"), verdict.skills());
    }

    /** Выбор типа элемента при недопустимом индексе или ключе указывает на пропуск проверки их типа. */
    @ParameterizedTest
    @CsvSource({"t_list_int, t_str", "t_dict_str_int, t_list_int"})
    void valueTypeForInvalidIndexMeansItsTypeWasIgnored(@NotNull String container, @NotNull String index) {
        // Arrange.
        var situation = buildIndexing(container, index, "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("index_type_ignored"), verdict.hypotheses());
        assertEquals(Set.of("indexing_applicability"), verdict.skills());
    }

    /** Срез сохраняет тип последовательности и неприменим к числу и словарю. */
    @ParameterizedTest
    @CsvSource({
            "t_list_int,     t_list_int",
            "t_str,          t_str",
            "t_dict_str_int, t_error",
            "t_int,          t_error",
    })
    void answerBySlicingRuleIsCorrect(@NotNull String container, @NotNull String answer) {
        // Arrange.
        var situation = buildSlicing(container, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** Тип элемента в ответе на срез списка объясняется тем, что студент путает срез с индексом. */
    @Test
    void elementTypeForListSliceIsSliceAsIndex() {
        // Arrange.
        var situation = buildSlicing("t_list_int", "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("slice_as_index"), verdict.hypotheses());
        assertEquals(Set.of("slice_result"), verdict.skills());
    }

    /** Без сведений о границах дерево оставляет срез кортежа без оценки. */
    @Test
    void tupleSliceWithUnknownBoundsIsNotJudged() {
        // Arrange.
        var situation = buildSlicing("t_tuple_str_int", "t_tuple_str_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.NULL, verdict.result());
    }

    /** Срез сохраняет типы выбранных позиций по порядку, включая повторы и пустой диапазон. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''                                  | source",
            "start<1>(lo);                       | suffix",
            "stop<-1>(hi);                       | prefix",
            "start<-2>(lo); stop<20>(hi);        | suffix",
            "start<-20>(lo); stop<2>(hi);        | prefix",
            "start<2>(lo); stop<1>(hi);          | emptyTuple",
            "stop<-20>(hi);                      | emptyTuple",
            "start<20>(lo);                      | emptyTuple",
    })
    void tupleSliceHasTypesOfSelectedPositions(@NotNull String bounds, @NotNull String answer) {
        // Arrange.
        var situation = tupleSlice(TUPLES, bounds, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(RULE), verdict.hypotheses());
    }

    /** Перестановка, лишний элемент и замена выбранной части одним элементом дают неверные ответы. */
    @ParameterizedTest
    @CsvSource({
            "prefix,",
            "source,",
            "t_int, slice_as_index",
            "t_error, inapplicable_assumed",
    })
    void tupleSliceRejectsIncorrectAnswer(@NotNull String answer, @Nullable String hypothesis) {
        // Arrange.
        var situation = tupleSlice(TUPLES, "start<1>(lo);", answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(hypothesis == null ? Set.of() : Set.of(hypothesis), verdict.hypotheses());
        assertEquals(Set.of("slice_result"), verdict.skills());
    }

    /** Пропущенная позиция в условии не превращает неверный порядок элементов в верный ответ. */
    @Test
    void tupleSliceWithMissingPositionIsNotJudged() {
        // Arrange.
        var incomplete = TUPLES.replace("obj p1 : TuplePosition { index = 1; }", "");
        var situation = tupleSlice(incomplete, "start<1>(lo);", "prefix");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.NULL, verdict.result());
    }

    /** Отрицательная позиция отсчитывается от конца, а индекс за любой границей не даёт типа элемента. */
    @ParameterizedTest
    @CsvSource({
            "-1, t_str, CORRECT",
            "-2, t_int, CORRECT",
            "-3, t_str, CORRECT",
            "-4, t_int, NULL",
            "3, t_int, NULL",
    })
    void tupleIndexIsRelativeToKnownLength(int index, @NotNull String answer, @NotNull BranchResult result) {
        // Arrange.
        var situation = tupleIndex(TUPLES, "source", index, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(result, verdict.result());
    }

    /** Без длины кортежа отрицательный индекс не определяет позицию. */
    @Test
    void negativeTupleIndexWithoutLengthIsNotJudged() {
        // Arrange.
        var situation = tupleIndex(TYPES, "t_tuple_str_int", -1, "t_int");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.NULL, verdict.result());
    }

    /** Ответ «ошибка» на допустимое обращение по индексу объясняется тем, что студент счёл его неприменимым. */
    @ParameterizedTest
    @CsvSource({
            "t_dict_str_int, t_str, mapping_value_access",
            "t_list_int,     t_int, indexed_element_type",
    })
    void errorForApplicableIndexingIsInapplicableAssumed(@NotNull String containerType,
                                                         @NotNull String indexType, @NotNull String skill) {
        // Arrange.
        var situation = buildIndexing(containerType, indexType, "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
        assertEquals(Set.of(skill), verdict.skills());
    }

    /** Ответ «ошибка» на обращение к кортежу по индексу объясняется тем, что студент счёл его неприменимым. */
    @Test
    void errorForTupleIndexingIsInapplicableAssumed() {
        // Arrange.
        var situation = buildTupleIndexing(0, "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
        assertEquals(Set.of(ELEMENT_SKILL), verdict.skills());
    }

    /** Ответ «ошибка» на срез последовательности объясняется тем, что студент счёл срез неприменимым. */
    @Test
    void errorForSequenceSlicingIsInapplicableAssumed() {
        // Arrange.
        var situation = buildSlicing("t_list_int", "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
        assertEquals(Set.of("slice_result"), verdict.skills());
    }

    private static @NotNull String buildIndexing(@NotNull String containerType, @NotNull String indexType,
                                                 @NotNull String answerType) {
        return TYPES + """
                obj x : Variable { hasType(%s); }
                obj i : Variable { hasType(%s); }
                var E = obj op : py_index { hasOperand<OperandPlacement:left>(x); hasOperand<OperandPlacement:right>(i); }
                var T = %s
                """.formatted(containerType, indexType, answerType);
    }

    private static @NotNull String buildTupleIndexing(int position, @NotNull String answerType) {
        return tupleIndex(TYPES, "t_tuple_str_int", position, answerType);
    }

    private static @NotNull String tupleIndex(@NotNull String types, @NotNull String container, int position,
                                              @NotNull String answerType) {
        return types + """
                obj x : Variable { hasType(%s); }
                obj i : Literal { hasType(t_int); intValue = %d; }
                var E = obj op : py_index { hasOperand<OperandPlacement:left>(x); hasOperand<OperandPlacement:right>(i); }
                var T = %s
                """.formatted(container, position, answerType);
    }

    private static @NotNull String tupleSlice(@NotNull String types, @NotNull String bounds, @NotNull String answer) {
        return types + """
                obj x : Variable { hasType(source); }
                obj lo : Literal {}
                obj hi : Literal {}
                obj window : UnitStepSlice { %s }
                var E = obj op : py_slice { hasOperand<OperandPlacement:left>(x); bounds(window); }
                var T = %s
                """.formatted(bounds, answer);
    }

    private static @NotNull String buildSlicing(@NotNull String containerType, @NotNull String answerType) {
        return TYPES + """
                obj x : Variable { hasType(%s); }
                var E = obj op : py_slice { hasOperand<OperandPlacement:left>(x); }
                var T = %s
                """.formatted(containerType, answerType);
    }
}
