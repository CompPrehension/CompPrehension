package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import tpg.model.nodes.BranchResult;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.INAPPLICABLE_ASSUMED;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.OPERAND_TYPE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.RULE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.TYPES;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.judgeSituation;

class TypeEvaluationReadingTreeTest {

    private static final String NAME_CONFUSED = "name_confused";

    // grade = 5; grades = [5, 4, 5]
    private static final String GRADES = TYPES + """
            obj grade : Variable { hasType(t_int); looksLike(grades); }
            obj grades : Variable { hasType(t_list_int); }
            obj one : Literal { hasType(t_int); intValue = 1; }
            """;

    // count = 3; total = 14; counts = [1, 2]; totals = [5, 9]
    private static final String COUNTS = TYPES + """
            obj count : Variable { hasType(t_int); }
            obj counts : Variable { hasType(t_list_int); looksLike(count); }
            obj total : Variable { hasType(t_int); }
            obj totals : Variable { hasType(t_list_int); looksLike(total); }
            """;

    // class Student: name: str; grade: int; grades: list[int]; def average(self) -> float; def averages(self) -> list[int];
    // def names(self) -> list[int]; student = Student(...)
    private static final String STUDENT = TYPES + """
            obj name : Field { hasType(t_str); isStatic = false; visibility = Visibility:public; looksLike(names); }
            obj grade : Field { hasType(t_int); isStatic = false; visibility = Visibility:public; looksLike(grades); }
            obj grades : Field { hasType(t_list_int); isStatic = false; visibility = Visibility:public; }
            obj average : Method { returns(t_float); isStatic = false; visibility = Visibility:public; mutatesReceiver = false; looksLike(averages); }
            obj averages : Method { returns(t_list_int); isStatic = false; visibility = Visibility:public; mutatesReceiver = false; }
            obj names : Method { returns(t_list_int); isStatic = false; visibility = Visibility:public; mutatesReceiver = false; }
            obj t_student : py_class { declares(name); declares(grade); declares(grades); declares(average); declares(averages); declares(names); }
            obj Student : ClassReference { refersTo(t_student); looksLike(student); }
            obj student : Variable { hasType(t_student); }
            obj one : Literal { hasType(t_int); intValue = 1; }
            """;

    /** Похожую переменную дерево находит в обе стороны: связь сходства записана один раз. */
    @Test
    void lookalikeIsFoundFromEitherName() {
        // Arrange.
        var situation = GRADES + """
                var E = obj op : py_add { hasOperand<OperandPlacement:left>(grade); hasOperand<OperandPlacement:right>(one); }
                var T = t_error
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertTrue(verdict.hypotheses().contains(NAME_CONFUSED), verdict.hypotheses().toString());
    }

    /** Ответ «ошибка» на total / 2, верный для totals / 2, объясняет в том числе прочитанная вместо total переменная totals. */
    @Test
    void errorForDivisionOfLookalikeVariableIsVariableConfused() {
        // Arrange.
        var situation = TYPES + """
                obj total : Variable { hasType(t_int); looksLike(totals); }
                obj totals : Variable { hasType(t_list_int); }
                obj two : Literal { hasType(t_int); intValue = 2; }
                var E = obj op : py_truediv { hasOperand<OperandPlacement:left>(total); hasOperand<OperandPlacement:right>(two); }
                var T = t_error
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of(NAME_CONFUSED), Set.of(INAPPLICABLE_ASSUMED)), verdict.reasonings());
    }

    /** Если одной путаницы имён недостаточно, рассуждение включает и ошибку в правиле. */
    @Test
    void answerExplainedOnlyByConfusionWithMisconceptionCombinesThem() {
        // Arrange.
        var situation = COUNTS + """
                var E = obj op : py_add { hasOperand<OperandPlacement:left>(count); hasOperand<OperandPlacement:right>(total); }
                var T = t_list_int
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of(NAME_CONFUSED, OPERAND_TYPE), Set.of(NAME_CONFUSED, "element_appended")),
                verdict.reasonings());
    }

    /** Верный ответ int на count + total, к которому ведёт и путаница с заблуждением, остаётся верным. */
    @Test
    void correctAnswerReachedByCombinedErrorsKeepsMisreasoning() {
        // Arrange.
        var situation = COUNTS + """
                var E = obj op : py_add { hasOperand<OperandPlacement:left>(count); hasOperand<OperandPlacement:right>(total); }
                var T = t_int
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.reasonings().contains(Set.of(NAME_CONFUSED, OPERAND_TYPE)), verdict.reasonings().toString());
    }

    /** Верный тип засчитывается даже при возможной путанице имён и ошибке в правиле. */
    @Test
    void correctAnswerWithLookalikeVariableIsAccepted() {
        // Arrange.
        var situation = GRADES + """
                var E = obj op : py_len { hasOperand<OperandPlacement:left>(grades); }
                var T = t_int
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(Set.of(RULE), Set.of(NAME_CONFUSED, "argument_type"),
                Set.of(NAME_CONFUSED, "inapplicable_call_gives_result")), verdict.reasonings());
    }

    /** Без похожих имён ответ «ошибка» не списывается на путаницу переменных. */
    @Test
    void errorWithoutLookalikeVariableIsNotVariableConfused() {
        // Arrange.
        var situation = TYPES + """
                obj grade : Variable { hasType(t_int); }
                obj grades : Variable { hasType(t_list_int); }
                var E = obj op : py_len { hasOperand<OperandPlacement:left>(grades); }
                var T = t_error
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(INAPPLICABLE_ASSUMED), verdict.hypotheses());
    }

    /** Выбор типа поля при доступе через класс может объясняться путаницей класса и переменной. */
    @Test
    void fieldTypeForInstanceFieldViaClassIsClassReadAsVariable() {
        // Arrange.
        var situation = STUDENT + """
                var E = obj op : py_field_access { hasOperand<OperandPlacement:left>(Student); accesses(name); }
                var T = t_str
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of("instance_member_via_class"), Set.of(NAME_CONFUSED)), verdict.reasonings());
    }

    /** Студент может ожидать ошибку вызова метода, приняв объект за класс. */
    @Test
    void errorForMethodOfObjectIsVariableReadAsClass() {
        // Arrange.
        var situation = STUDENT + """
                var E = obj op : py_method_call { hasOperand<OperandPlacement:left>(student); accesses(average); }
                var T = t_error
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of(NAME_CONFUSED), Set.of("missing_member_assumed", "error_kind_confused"),
                Set.of(NAME_CONFUSED, "missing_member_assumed", "error_kind_confused")), verdict.reasonings());
    }

    /** Вне обращения к члену переменная не читается как похожий на неё класс: у имени класса нет типа. */
    @Test
    void variableIsNotReadAsClassOutsideMemberAccess() {
        // Arrange.
        var situation = STUDENT + """
                var E = obj op : py_add { hasOperand<OperandPlacement:left>(student); hasOperand<OperandPlacement:right>(one); }
                var T = t_error
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(Set.of(RULE)), verdict.reasonings());
    }

    /** Ответ list[int] на student.grade объясняет прочтение поля grade как похожего поля grades. */
    @Test
    void fieldTypeOfLookalikeFieldIsNameConfused() {
        // Arrange.
        var situation = STUDENT + """
                var E = obj op : py_field_access { hasOperand<OperandPlacement:left>(student); accesses(grade); }
                var T = t_list_int
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of(NAME_CONFUSED)), verdict.reasonings());
    }

    /** Ответ list[int] на student.average() объясняет прочтение метода average как похожего метода averages. */
    @Test
    void resultOfLookalikeMethodIsNameConfused() {
        // Arrange.
        var situation = STUDENT + """
                var E = obj op : py_method_call { hasOperand<OperandPlacement:left>(student); accesses(average); }
                var T = t_list_int
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of(NAME_CONFUSED)), verdict.reasonings());
    }

    /** Похожее имя поля другого класса не объясняет произвольный ответ. */
    @Test
    void foreignLookalikeFieldDoesNotExplainAnyAnswer() {
        // Arrange.
        var situation = TYPES + """
                obj grade : Field { hasType(t_int); isStatic = false; visibility = Visibility:public; looksLike(grades); }
                obj grades : Field { hasType(t_list_int); isStatic = false; visibility = Visibility:public; }
                obj t_student : py_class { declares(grade); }
                obj t_group : py_class { declares(grades); }
                obj student : Variable { hasType(t_student); }
                var E = obj op : py_field_access { hasOperand<OperandPlacement:left>(student); accesses(grade); }
                var T = t_float
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(), verdict.reasonings());
    }

    /** Поле не читается как похожий на него метод: путаются только имена одного вида. */
    @Test
    void fieldIsNotReadAsLookalikeMethod() {
        // Arrange.
        var situation = STUDENT + """
                var E = obj op : py_field_access { hasOperand<OperandPlacement:left>(student); accesses(name); }
                var T = t_list_int
                """;

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(), verdict.reasonings());
    }
}
