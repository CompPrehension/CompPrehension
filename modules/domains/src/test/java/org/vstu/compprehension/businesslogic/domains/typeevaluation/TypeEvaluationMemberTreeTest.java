package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import tpg.model.nodes.BranchResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.RULE;
import static org.vstu.compprehension.businesslogic.domains.typeevaluation.TypeEvaluationTreeFixture.judgeSituation;

class TypeEvaluationMemberTreeTest {

    private static final String CONSTRUCTION_SKILL = "object_construction";
    private static final String VISIBILITY_SKILL = "member_visibility";
    private static final String STATIC_ACCESS_SKILL = "static_member_access";

    // Person: поля name, статическое count, закрытое secret, защищённое nickname, метод average и статический from_csv;
    // Student наследует Person и добавляет grades. У float_field и append нет объявившего типа среди классов:
    // их берут, когда обращаются к члену, которого у типа нет.
    private static final String SITUATION = """
            obj t_int : py_int {}
            obj t_float : py_float {}
            obj t_none : py_NoneType {}
            obj t_error : py_TypeError {}
            obj t_attribute_error : py_AttributeError {}
            obj upper : Method { returns(t_str); isStatic = false; visibility = Visibility:public; mutatesReceiver = false; }
            obj split : Method { returns(t_list_str); isStatic = false; visibility = Visibility:public; mutatesReceiver = false; }
            obj join : Method { returns(t_str); isStatic = false; visibility = Visibility:public; mutatesReceiver = false; }
            obj append : Method { returns(t_none); isStatic = false; visibility = Visibility:public; mutatesReceiver = true; }
            obj pop : Method { returns(t_int); isStatic = false; visibility = Visibility:public; mutatesReceiver = true; }
            obj t_str : py_str { elementType(t_str); declares(upper); declares(split); declares(join); }
            obj t_list_int : py_list { elementType(t_int); declares(append); declares(pop); }
            obj t_list_str : py_list { elementType(t_str); }
            obj name : Field { hasType(t_str); isStatic = false; visibility = Visibility:public; }
            obj count : Field { hasType(t_int); isStatic = true; visibility = Visibility:public; }
            obj secret : Field { hasType(t_str); isStatic = false; visibility = Visibility:private; }
            obj nickname : Field { hasType(t_str); isStatic = false; visibility = Visibility:protected; }
            obj grades : Field { hasType(t_list_int); isStatic = false; visibility = Visibility:public; }
            obj float_field : Field { hasType(t_float); isStatic = false; visibility = Visibility:public; }
            obj average : Method { returns(t_float); isStatic = false; visibility = Visibility:public; mutatesReceiver = false; }
            obj from_csv : Method { returns(t_person); isStatic = true; visibility = Visibility:public; mutatesReceiver = false; }
            obj t_person : py_class { declares(name); declares(count); declares(secret); declares(nickname); declares(average); declares(from_csv); }
            obj t_student : py_class { directlyInheritsFrom(t_person); declares(grades); }
            obj person : Variable { hasType(t_person); }
            obj student : Variable { hasType(t_student); }
            obj text : Variable { hasType(t_str); }
            obj marks : Variable { hasType(t_list_int); }
            obj mark : Variable { hasType(t_int); }
            obj words : Variable { hasType(t_list_str); }
            obj Person : ClassReference { refersTo(t_person); }
            """;

    /** Ответ по правилам поиска поля засчитывается: поля родителя, статические поля, закрытые поля и отсутствующие поля. */
    @ParameterizedTest
    @CsvSource({
            "student, name,        '',        t_str",
            "student, grades,      '',        t_list_int",
            "person,  count,       '',        t_int",
            "Person,  count,       '',        t_int",
            "person,  float_field, '',        t_attribute_error",
            "Person,  name,        '',        t_attribute_error",
            "person,  secret,      '',        t_attribute_error",
            "person,  secret,      t_person,  t_str",
            "person,  nickname,    '',        t_str",
            "student, secret,      t_student, t_attribute_error",
    })
    void fieldAnswerByLookupRuleIsCorrect(@NotNull String owner, @NotNull String field,
                                          @NotNull String enclosingClass, @NotNull String answer) {
        // Arrange.
        var situation = buildFieldAccess(owner, field, enclosingClass, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** Ошибка при обращении к полю объясняется с учётом владельца, наследования и видимости поля. */
    @ParameterizedTest
    @CsvSource({
            "student, name,        '',        t_student,         owner_type,                          field_access",
            "person,  name,        '',        t_attribute_error, missing_member_assumed,              member_lookup",
            "student, name,        '',        t_attribute_error, inheritance_ignored,                 member_lookup",
            "person,  nickname,    '',        t_attribute_error, protected_assumed_restricted,        member_visibility",
            "person,  secret,      '',        t_str,             private_assumed_accessible,          member_visibility",
            "student, secret,      t_student, t_str,             private_inherited_assumed_accessible, member_visibility",
            "person,  count,       '',        t_attribute_error, static_via_instance_inaccessible,    static_member_access",
            "person,  float_field, '',        t_float,           foreign_member,                      member_lookup",
            "person,  float_field, '',        t_error,           error_kind_confused,                 error_kind",
            "Person,  name,        '',        t_str,             instance_member_via_class,           static_member_access",
    })
    void wrongFieldTypeIdentifiesMisconception(@NotNull String owner, @NotNull String field, @NotNull String enclosingClass,
                                               @NotNull String answer, @NotNull String hypothesis, @NotNull String skill) {
        // Arrange.
        var situation = buildFieldAccess(owner, field, enclosingClass, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(hypothesis), verdict.hypotheses());
        assertEquals(Set.of(skill), verdict.skills());
    }

    /** Тип результата вызова определяется методом и тем, у какого объекта или класса он вызван. */
    @ParameterizedTest
    @CsvSource({
            "text,    upper,    '',   t_str",
            "text,    split,    '',   t_list_str",
            "marks,   append,   mark, t_none",
            "marks,   pop,      '',   t_int",
            "student, average,  '',   t_float",
            "Person,  from_csv, '',   t_person",
            "person,  from_csv, '',   t_person",
            "text,    append,   mark, t_attribute_error",
    })
    void methodAnswerByCallRuleIsCorrect(@NotNull String owner, @NotNull String method,
                                         @NotNull String argument, @NotNull String answer) {
        // Arrange.
        var situation = buildMethodCall(owner, method, argument, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertTrue(verdict.hypotheses().contains(RULE), verdict.hypotheses().toString());
    }

    /** Ошибочный тип результата метода объясняется его назначением и способом вызова. */
    @ParameterizedTest
    @CsvSource({
            "marks,  append,  mark,  t_list_int, mutator_returns_receiver,  method_call",
            "text,   split,   '',    t_str,      receiver_type,             method_call",
            "marks,  pop,     '',    t_none,     no_result_assumed,         method_call",
            "text,   join,    words, t_list_str, argument_type,             method_call",
            "text,   append,  mark,  t_none,     foreign_member,            member_lookup",
            "Person, average, '',    t_float,    instance_member_via_class, static_member_access",
    })
    void wrongMethodResultIdentifiesMisconception(@NotNull String owner, @NotNull String method, @NotNull String argument,
                                                  @NotNull String answer, @NotNull String hypothesis, @NotNull String skill) {
        // Arrange.
        var situation = buildMethodCall(owner, method, argument, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(hypothesis), verdict.hypotheses());
        assertEquals(Set.of(skill), verdict.skills());
    }

    /** AttributeError вместо TypeError при вызове Person.average() означает путаницу видов ошибок. */
    @Test
    void missingMemberErrorForInstanceMethodViaClassIsOnlyErrorKindConfused() {
        // Arrange.
        var situation = buildMethodCall("Person", "average", "", "t_attribute_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of("error_kind_confused")), verdict.reasonings());
    }

    /** Ошибка при вызове статического метода через класс объясняется верой, что метод вызывают только у объекта. */
    @Test
    void errorForStaticMethodViaClassIsStaticViaClassInaccessible() {
        // Arrange.
        var situation = buildMethodCall("Person", "from_csv", "", "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("static_via_class_inaccessible"), verdict.hypotheses());
        assertEquals(Set.of(STATIC_ACCESS_SKILL), verdict.skills());
    }

    /** Ошибка отсутствующего члена при вызове статического метода через объект — вера, что так его не вызвать. */
    @Test
    void missingMemberErrorForStaticMethodViaObjectIsStaticViaInstanceInaccessible() {
        // Arrange.
        var situation = buildMethodCall("person", "from_csv", "", "t_attribute_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of("static_via_instance_inaccessible")), verdict.reasonings());
    }

    /** TypeError при вызове статического метода через объект объясняют сочетанием двух ошибок. */
    @Test
    void inapplicableOperationErrorForStaticMethodViaObjectCombinesTwoMisconceptions() {
        // Arrange.
        var situation = buildMethodCall("person", "from_csv", "", "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of("static_via_instance_inaccessible", "error_kind_confused")), verdict.reasonings());
    }

    /** При недоступности закрытого поля студент может принять тип владельца за тип результата. */
    @ParameterizedTest
    @CsvSource({
            "person,  '',        t_person",
            "student, t_student, t_student",
    })
    void ownerTypeForPrivateFieldIsOwnerType(@NotNull String owner, @NotNull String enclosingClass, @NotNull String answer) {
        // Arrange.
        var situation = buildFieldAccess(owner, "secret", enclosingClass, answer);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of("owner_type")), verdict.reasonings());
        assertEquals(Set.of(VISIBILITY_SKILL), verdict.skills());
    }

    /** При обращении к члену объекта через класс студент может выбрать тип класса. */
    @ParameterizedTest
    @CsvSource({
            "py_field_access, name",
            "py_method_call,  average",
    })
    void classTypeForInstanceMemberViaClassIsOwnerType(@NotNull String access, @NotNull String member) {
        // Arrange.
        var situation = SITUATION + """
                var E = obj op : %s { hasOperand<OperandPlacement:left>(Person); accesses(%s); }
                var T = t_person
                """.formatted(access, member);

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of(Set.of("owner_type")), verdict.reasonings());
        assertEquals(Set.of(STATIC_ACCESS_SKILL), verdict.skills());
    }

    /** Вызов метода через класс без обязательного экземпляра приводит к TypeError. */
    @Test
    void correctAnswerForInstanceMethodViaClassHasOnlyRule() {
        // Arrange.
        var situation = buildMethodCall("Person", "average", "", "t_error");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(Set.of(RULE)), verdict.reasonings());
    }

    /** Вызов класса создаёт объект этого класса. */
    @Test
    void constructionGivesObjectOfClass() {
        // Arrange.
        var situation = buildConstruction("t_person");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.CORRECT, verdict.result());
        assertEquals(Set.of(RULE), verdict.hypotheses());
    }

    /** Ответ None на вызов класса объясняется тем, что конструктор ничего не возвращает. */
    @Test
    void noneForConstructionIsConstructorReturnsNone() {
        // Arrange.
        var situation = buildConstruction("t_none");

        // Act.
        var verdict = judgeSituation(situation);

        // Assert.
        assertEquals(BranchResult.ERROR, verdict.result());
        assertEquals(Set.of("constructor_returns_none"), verdict.hypotheses());
        assertEquals(Set.of(CONSTRUCTION_SKILL), verdict.skills());
    }

    private static @NotNull String buildFieldAccess(@NotNull String owner, @NotNull String field,
                                                    @NotNull String enclosingClass, @NotNull String answer) {
        var enclosing = enclosingClass.isEmpty() ? "" : "enclosedIn(%s);".formatted(enclosingClass);
        return SITUATION + """
                var E = obj op : py_field_access { hasOperand<OperandPlacement:left>(%s); accesses(%s); %s }
                var T = %s
                """.formatted(owner, field, enclosing, answer);
    }

    private static @NotNull String buildMethodCall(@NotNull String owner, @NotNull String method,
                                                   @NotNull String argument, @NotNull String answer) {
        var operand = argument.isEmpty() ? "" : "hasOperand<OperandPlacement:right>(%s);".formatted(argument);
        return SITUATION + """
                var E = obj op : py_method_call { hasOperand<OperandPlacement:left>(%s); accesses(%s); %s }
                var T = %s
                """.formatted(owner, method, operand, answer);
    }

    private static @NotNull String buildConstruction(@NotNull String answer) {
        return SITUATION + """
                var E = obj op : py_constructor_call { hasOperand<OperandPlacement:left>(Person); }
                var T = %s
                """.formatted(answer);
    }
}
