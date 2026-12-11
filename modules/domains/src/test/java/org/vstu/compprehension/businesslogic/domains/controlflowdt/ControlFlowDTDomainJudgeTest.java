package org.vstu.compprehension.businesslogic.domains.controlflowdt;

import its.model.nodes.BranchResult;
import its.model.nodes.BranchResultNode;
import its.model.nodes.DecisionTree;
import its.model.nodes.ThoughtBranch;
import its.reasoner.ReasoningException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.vstu.compprehension.businesslogic.HyperText;
import org.vstu.compprehension.businesslogic.domains.ControlFlowDTDomain;
import org.vstu.compprehension.businesslogic.domains.Judgement;
import org.vstu.compprehension.businesslogic.domains.DomainFixtures;
import org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.BankQuestion;
import org.vstu.compprehension.data.question.AnswerObjectData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.interaction;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.verdict;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.answers;
import static org.vstu.compprehension.businesslogic.domains.DomainFixtures.violation;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.BANK;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.BREAK_IN_FOR;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.IF_ELIF;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.IF_THEN;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.NESTED_CALLS;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.RECURSION_FACTORIAL;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.RECURSION_FACTORIAL_PARTIAL;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.RECURSION_RANGE_SUM;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.SEQUENCE;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.WHILE_NOT_ENTERED;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.WHILE_ONE_ITERATION;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.action;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.bankQuestion;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.bankRecord;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.domain;
import static org.vstu.compprehension.businesslogic.domains.controlflowdt.ControlFlowDtDomainFixture.trace;

class ControlFlowDTDomainJudgeTest {

    private static final String ACTIONS_IN_ORDER_SKILL = "actions_in_order";
    private static final String REPEAT_SKILL = "passed_action_repeat";
    private static final String CONDITION_VALUE_SKILL = "condition_value_selects_next";
    private static final String INTERRUPTION_SKILL = "interruption_exits_constructs";
    private static final String CALL_RETURN_SKILL = "call_return_matches_activation";
    private static final String BODY_ON_CALL_SKILL = "function_body_runs_on_call";
    private static final String NOT_RESUMED_SKILL = "function_not_resumed_after_exit";
    private static final String TRACE_ACT = "<span class=\"trace-act\" data-action=\"%s\">";
    private static final String CONDITION_OF_FACT = "if_structure_action_first_cond_ast8";
    private static final String THEN_BODY_OF_IF_ELIF = "block_structure_action_first_ast39";
    private static final String BODY_OF_WHILE_NOT_ENTERED = "block_structure_action_first_ast56";
    private static final String BODY_OF_SQUARE = "block_structure_action_first_ast9";
    private static final String INNER_CALL_RETURNS_FACT_2 = "func_call_structure_action_END_ast25,semantic_value_action_25_25_END_1";
    private static final Pattern CYRILLIC = Pattern.compile("[А-Яа-яЁё]");
    private static final String FACT_3_BEGIN = "func_call_structure_action_BEGIN_ast39";
    private static final String FACT_3_END = "func_call_structure_action_END_ast39";
    private static final String INNER_FACT_BEGIN = "func_call_structure_action_BEGIN_ast25";
    private static final String INNER_FACT_END = "func_call_structure_action_END_ast25";
    private static final String RESULT_OF_INNER_FACT = "block_structure_action_next_ast27";

    static Stream<BankQuestion> bank() {
        return BANK.stream();
    }

    /** Программы, второе действие которых выполняется вне тела функции. */
    static Stream<BankQuestion> bankWithSecondActionOutsideFunctions() {
        return BANK.stream().filter(q -> q != NESTED_CALLS);
    }

    /** Программы с завершением после ответа студента и после автоматического достраивания. */
    static @NotNull Stream<BankQuestion> bankWithDirectAndAutomaticCompletion() {
        return Stream.of(SEQUENCE, RECURSION_FACTORIAL_PARTIAL);
    }

    // ---- judgeQuestion ----

    /** Последний шаг засчитывается, а действие после завершения программы отклоняется с объяснением. */
    @ParameterizedTest
    @MethodSource("bankWithDirectAndAutomaticCompletion")
    void judgeQuestionRejectsActionAfterProgramFinished(@NotNull BankQuestion bankQuestion) {
        // Arrange.
        var question = bankQuestion(bankQuestion);
        var trace = trace(question, bankQuestion);
        var extraAction = withMistake(question, bankQuestion, trace.size(), bankQuestion.action(0));

        // Act.
        var last = judge(question, trace);
        var extra = judge(question, extraAction);

        // Assert.
        assertTrue(last.isAnswerCorrect());
        assertEquals(0, last.stepsLeft());
        assertFalse(extra.isAnswerCorrect());
        assertEquals(0, extra.stepsLeft());
        assertEquals(List.of("everything_evaluated"), knowledgeNames(extra.violations()));
        assertTrue(extra.explanation().toHyperText(Language.RUSSIAN).getText().contains("уже закончилось"));
        assertNull(extra.stateFacts());
    }

    /** Переход по вычисленному условию засчитывает умение выбирать следующее действие по его значению. */
    @Test
    void judgeQuestionCreditsConditionValueAfterCondition() {
        // Arrange.
        var question = bankQuestion(IF_THEN);

        // Act.
        var afterCondition = judge(question, trace(question, IF_THEN, 4));
        var beforeCondition = judge(question, trace(question, IF_THEN, 2));

        // Assert.
        assertTrue(afterCondition.appliedKnowledge().contains(CONDITION_VALUE_SKILL));
        assertFalse(beforeCondition.appliedKnowledge().contains(CONDITION_VALUE_SKILL));
    }

    /** Пропуск первого действия отклоняется как нарушение порядка действий. */
    @ParameterizedTest
    @MethodSource("bankWithSecondActionOutsideFunctions")
    void judgeQuestionRejectsSkippedFirstAction(BankQuestion bankQuestion) {
        // Arrange.
        var question = bankQuestion(bankQuestion);

        // Act.
        var result = judge(question, List.of(action(question, bankQuestion.action(1))));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(bankQuestion.steps(), result.stepsLeft());
        assertEquals(List.of(ACTIONS_IN_ORDER_SKILL), knowledgeNames(result.violations()));
    }

    /** Повтор только что выполненного действия отклоняется. */
    @ParameterizedTest
    @MethodSource("bank")
    void judgeQuestionRejectsRepeatedAction(BankQuestion bankQuestion) {
        // Arrange.
        var question = bankQuestion(bankQuestion);
        var first = action(question, bankQuestion.action(0));

        // Act.
        var result = judge(question, List.of(first, first));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(bankQuestion.steps() - 1, result.stepsLeft());
        assertEquals(List.of(REPEAT_SKILL), knowledgeNames(result.violations()));
    }

    /** Ветка then при ложном условии отклоняется. */
    @Test
    void judgeQuestionRejectsThenBranchWhenConditionIsFalse() {
        // Arrange.
        var question = bankQuestion(IF_ELIF);

        // Act.
        var result = judge(question, withMistake(question, IF_ELIF, 3, THEN_BODY_OF_IF_ELIF));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(IF_ELIF.steps() - 3, result.stepsLeft());
        assertEquals(List.of(CONDITION_VALUE_SKILL), knowledgeNames(result.violations()));
    }

    /** Тело цикла при ложном условии отклоняется. */
    @Test
    void judgeQuestionRejectsLoopBodyWhenConditionIsFalse() {
        // Arrange.
        var question = bankQuestion(WHILE_NOT_ENTERED);

        // Act.
        var result = judge(question, withMistake(question, WHILE_NOT_ENTERED, 4, BODY_OF_WHILE_NOT_ENTERED));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(1, result.stepsLeft());
        assertEquals(List.of(CONDITION_VALUE_SKILL), knowledgeNames(result.violations()));
    }

    /** Новая итерация после ложного условия цикла отклоняется. */
    @Test
    void judgeQuestionRejectsIterationAfterFalseLoopCondition() {
        // Arrange.
        var question = bankQuestion(WHILE_ONE_ITERATION);

        // Act.
        var result = judge(question, withMistake(question, WHILE_ONE_ITERATION, 7, WHILE_ONE_ITERATION.action(3)));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(1, result.stepsLeft());
        assertEquals(List.of(CONDITION_VALUE_SKILL), knowledgeNames(result.violations()));
    }

    /** Составные названия действий и конструкций склоняются по главному слову. */
    @Test
    void judgeQuestionDeclinesCompositeBlockNamesCleanly() {
        // Arrange.
        var question = bankQuestion(WHILE_ONE_ITERATION);

        // Act.
        var skippedFirstInBlock = judge(question, withMistake(question, WHILE_ONE_ITERATION, 4, WHILE_ONE_ITERATION.action(5)));
        var enteredFirstInBlock = judge(question, trace(question, WHILE_ONE_ITERATION, 5));
        var skippedFirstInProgram = judge(question, List.of(action(question, WHILE_ONE_ITERATION.action(1))));

        // Assert.
        var skippedBlockText = skippedFirstInBlock.explanation().toHyperText(Language.RUSSIAN).getText();
        var enteredBlockText = enteredFirstInBlock.explanation().toHyperText(Language.RUSSIAN).getText();
        var skippedProgramText = skippedFirstInProgram.explanation().toHyperText(Language.RUSSIAN).getText();
        assertAll(
                () -> assertTrue(skippedBlockText.contains("внутри блока кода на строке 5"), skippedBlockText),
                () -> assertTrue(skippedBlockText.contains("Между началом блока кода на строке 5"), skippedBlockText),
                () -> assertTrue(enteredBlockText.contains("в блоке кода на строке 5"), enteredBlockText),
                () -> assertTrue(skippedProgramText.contains("внутри программы"), skippedProgramText),
                () -> assertTrue(skippedProgramText.contains("Между началом программы"), skippedProgramText)
        );
    }

    /** Продолжение цикла после break отклоняется: прерывание выводит из цикла. */
    @Test
    void judgeQuestionRejectsLoopContinuationAfterBreak() {
        // Arrange.
        var question = bankQuestion(BREAK_IN_FOR);

        // Act.
        var result = judge(question, withMistake(question, BREAK_IN_FOR, 8, BREAK_IN_FOR.action(4)));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(1, result.stepsLeft());
        assertEquals(List.of(INTERRUPTION_SKILL), knowledgeNames(result.violations()));
    }

    /** Выход из цикла по break засчитывает умение выходить из конструкций по прерыванию. */
    @Test
    void judgeQuestionCreditsInterruptionExitAfterBreak() {
        // Arrange.
        var question = bankQuestion(BREAK_IN_FOR);

        // Act.
        var result = judge(question, trace(question, BREAK_IN_FOR));

        // Assert.
        assertTrue(result.isAnswerCorrect());
        assertEquals(0, result.stepsLeft());
        assertTrue(result.appliedKnowledge().contains(INTERRUPTION_SKILL));
    }

    /** Действие из тела функции до её вызова отклоняется: тело выполняется только при вызове. */
    @Test
    void judgeQuestionRejectsFunctionBodyBeforeCall() {
        // Arrange.
        var question = bankQuestion(NESTED_CALLS);

        // Act.
        var result = judge(question, withMistake(question, NESTED_CALLS, 0, BODY_OF_SQUARE));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(NESTED_CALLS.steps(), result.stepsLeft());
        assertEquals(List.of(BODY_ON_CALL_SKILL), knowledgeNames(result.violations()));
    }

    /** Действие из тела функции после возврата из неё отклоняется: завершённый вызов не продолжается. */
    @Test
    void judgeQuestionRejectsFunctionBodyAfterReturn() {
        // Arrange.
        var question = bankQuestion(NESTED_CALLS);

        // Act.
        var result = judge(question, withMistake(question, NESTED_CALLS, 4, BODY_OF_SQUARE));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(NESTED_CALLS.steps() - 4, result.stepsLeft());
        assertEquals(List.of(NOT_RESUMED_SKILL), knowledgeNames(result.violations()));
    }

    /** Возврат из внешнего рекурсивного вызова, пока не завершился самый внутренний, отклоняется. */
    @Test
    void judgeQuestionRejectsReturnFromOuterRecursiveCall() {
        // Arrange.
        var question = bankQuestion(RECURSION_FACTORIAL);

        // Act.
        var result = judge(question, withMistake(question, RECURSION_FACTORIAL, 8, INNER_CALL_RETURNS_FACT_2));

        // Assert.
        assertFalse(result.isAnswerCorrect());
        assertEquals(RECURSION_FACTORIAL.steps() - 8, result.stepsLeft());
        assertEquals(List.of(CALL_RETURN_SKILL), knowledgeNames(result.violations()));
    }

    /** Возврат из рекурсивного вызова со значением требует выбрать конкретный вызов. */
    @ParameterizedTest
    @ValueSource(ints = {9, 11})
    void judgeQuestionRequiresSpecificRecursiveCallOnReturn(int step) {
        // Arrange.
        var question = bankQuestion(RECURSION_FACTORIAL);
        var beforeReturn = withCorrectSteps(question, trace(question, RECURSION_FACTORIAL, step - 1), RECURSION_FACTORIAL);
        var genericReturn = withMistake(question, RECURSION_FACTORIAL, step - 1, INNER_FACT_END);
        var specificReturn = trace(question, RECURSION_FACTORIAL, step);

        // Act.
        var rejected = judge(beforeReturn, genericReturn);
        var accepted = judge(beforeReturn, specificReturn);
        var hint = domain().getAnyNextCorrectAnswer(beforeReturn, Language.RUSSIAN);

        // Assert.
        assertFalse(rejected.isAnswerCorrect());
        assertEquals(List.of(CALL_RETURN_SKILL), knowledgeNames(rejected.violations()));
        assertTrue(rejected.explanation().toHyperText(Language.RUSSIAN).getText().contains("из какого именно вызова"));
        assertNull(rejected.stateFacts());
        assertTrue(accepted.isAnswerCorrect());
        assertEquals(specificReturn.getLast(), hint.answers.getFirst().left());
    }

    /** Если действие возврата не содержит значения, общий вариант засчитывается и предлагается в подсказке. */
    @Test
    void judgeQuestionAcceptsCallReturnWithoutValue() {
        // Arrange.
        var questionWithValues = bankQuestion(RECURSION_FACTORIAL);
        var content = questionWithValues.getContent();
        var factsWithoutReturnValue = content.getStatementFacts().stream()
                .filter(fact -> !INNER_FACT_END.equals(fact.getSubject()) || !"hasValue".equals(fact.getVerb()))
                .toList();
        var question = questionWithValues.withContent(content.toBuilder().statementFacts(factsWithoutReturnValue).build());
        var beforeReturn = withCorrectSteps(question, trace(question, RECURSION_FACTORIAL, 8), RECURSION_FACTORIAL);
        var genericReturn = withMistake(question, RECURSION_FACTORIAL, 8, INNER_FACT_END);

        // Act.
        var accepted = judge(beforeReturn, genericReturn);
        var hint = domain().getAnyNextCorrectAnswer(beforeReturn, Language.RUSSIAN);

        // Assert.
        assertTrue(accepted.isAnswerCorrect());
        assertEquals(genericReturn.getLast(), hint.answers.getFirst().left());
    }

    /** Вход в тело функции и возврат из вызова с верным значением засчитывают умения вызова функций. */
    @Test
    void judgeQuestionCreditsFunctionCallSkills() {
        // Arrange.
        var question = bankQuestion(RECURSION_FACTORIAL);

        // Act.
        var afterBodyEntry = judge(question, trace(question, RECURSION_FACTORIAL, 3));
        var afterReturn = judge(question, trace(question, RECURSION_FACTORIAL, 9));

        // Assert.
        assertTrue(afterBodyEntry.appliedKnowledge().contains(BODY_ON_CALL_SKILL));
        assertTrue(afterReturn.appliedKnowledge().contains(CALL_RETURN_SKILL));
        assertTrue(afterReturn.appliedKnowledge().contains(NOT_RESUMED_SKILL));
    }

    /** Объяснение ошибки локализовано. */
    @Test
    void judgeQuestionExplainsMistakeInRequestedLanguage() {
        // Arrange.
        var question = bankQuestion(SEQUENCE);
        var wrong = answers(action(question, SEQUENCE.action(1)));

        // Act.
        var english = verdict(domain().judgeAnswer(question, wrong, List.of(), Language.ENGLISH)).explanation().toHyperText(Language.ENGLISH).getText();
        var russian = verdict(domain().judgeAnswer(question, wrong, List.of(), Language.RUSSIAN)).explanation().toHyperText(Language.RUSSIAN).getText();

        // Assert.
        assertFalse(english.isBlank());
        assertFalse(CYRILLIC.matcher(english).find(), english);
        assertFalse(english.contains("null"), english);
        assertNotEquals(english, russian);
    }

    /** Значение условия в объяснении ошибки названо на языке студента. */
    @Test
    void judgeQuestionNamesConditionValueInRequestedLanguage() {
        // Arrange.
        var question = bankQuestion(WHILE_NOT_ENTERED);
        var enteredBody = answers(withMistake(question, WHILE_NOT_ENTERED, 4, "block_structure_action_first_ast56"));

        // Act.
        var english = verdict(domain().judgeAnswer(question, enteredBody, List.of(), Language.ENGLISH)).explanation().toHyperText(Language.ENGLISH).getText();
        var russian = verdict(domain().judgeAnswer(question, enteredBody, List.of(), Language.RUSSIAN)).explanation().toHyperText(Language.RUSSIAN).getText();

        // Assert.
        assertTrue(russian.contains("ложь"), russian);
        assertFalse(russian.contains("false"), russian);
        assertTrue(english.contains("false"), english);
    }

    /** Вопрос, выданный по старой версии модели, не оценивается. */
    @Test
    void judgeQuestionRejectsUnsupportedQuestionVersion() {
        // Arrange.
        var record = bankRecord(SEQUENCE);
        var question = QuestionData.of(domain().makeQuestion(record, List.of(), Language.RUSSIAN).getContent());
        record.setVersion(2);

        // Act & Assert.
        assertThrows(UnsupportedOperationException.class, () -> judge(question, List.of(action(question, SEQUENCE.action(0)))));
    }

    // ---- сохранённое состояние решения ----

    /** Преждевременный return отклоняется, а следующий верный шаг продолжает ту же трассу. */
    @ParameterizedTest
    @CsvSource({"3,false", "3,true", "5,false", "5,true"})
    void prematureReturnDoesNotCorruptFunctionTrace(int acceptedSteps, boolean savedState) {
        // Arrange.
        var question = bankQuestion(RECURSION_RANGE_SUM);
        var accepted = trace(question, RECURSION_RANGE_SUM, acceptedSteps);
        question = savedState ? withJudgedSteps(question, accepted) : withCorrectSteps(question, accepted, RECURSION_RANGE_SUM);
        var given = withMistake(question, RECURSION_RANGE_SUM, acceptedSteps, "block_structure_action_next_ast47");

        // Act.
        var rejected = judge(question, given);
        var afterMistake = question.withInteraction(interaction(acceptedSteps + 1L, given, rejected.violations(), rejected.stepsLeft()));
        var displayedTrace = texts(domain().getFullSolutionTrace(afterMistake, Language.RUSSIAN));
        var continued = judge(afterMistake, trace(question, RECURSION_RANGE_SUM, acceptedSteps + 1));

        // Assert.
        assertFalse(rejected.isAnswerCorrect());
        assertTrue(knowledgeNames(rejected.violations()).contains("inner_construct_finished_before_next"));
        assertFalse(rejected.explanation().toHyperText(Language.RUSSIAN).getText().isBlank());
        assertNull(rejected.stateFacts());
        assertEquals(acceptedSteps, afterMistake.findLatestCorrectAnswers().size());
        assertEquals(acceptedSteps + 1, displayedTrace.size());
        assertTrue(displayedTrace.getLast().startsWith("<span class=\"warning\">"));
        assertTrue(continued.isAnswerCorrect());
        assertNotNull(continued.stateFacts());
    }

    /** Сбой графа не превращается в засчитанный ответ без нарушений. */
    @Test
    void reasoningFailureDoesNotProduceAcceptedAnswer() {
        // Arrange.
        var isolatedDomain = new ControlFlowDTDomain(new DomainFixtures.SeededRandomProvider(),
                new DomainFixtures.BundleLocalizationService("domains/control-flow"), null);

        // Act & Assert.
        assertAll(
                () -> assertReasoningFailure(isolatedDomain, true, true),
                () -> assertReasoningFailure(isolatedDomain, true, false),
                () -> assertReasoningFailure(isolatedDomain, false, false));
    }

    private static void assertReasoningFailure(@NotNull ControlFlowDTDomain isolatedDomain, boolean markedException,
                                               boolean withLine) {
        var outcome = new BranchResultNode(BranchResult.ERROR, null);
        if (markedException) {
            outcome.getMetadata().add("exception", true);
            outcome.getMetadata().add("exceptionName", "MissingConditionValue");
        }
        if (withLine) {
            outcome.getMetadata().add("line", 42);
        }
        isolatedDomain.getDomainSolvingModels().getFirst().getDecisionTrees()
                .put("", new DecisionTree(List.of(), List.of(), new ThoughtBranch(outcome)));
        var question = bankQuestion(SEQUENCE);
        var given = answers(action(question, SEQUENCE.action(0)));

        var failure = assertThrows(ReasoningException.class,
                () -> isolatedDomain.judgeAnswer(question, given, List.of(), Language.RUSSIAN));
        assertTrue(failure.getMessage().contains(markedException
                ? "metadata id: " + question.getContent().getMetadata().getId()
                : question.getContent().getQuestionName()));
        assertTrue(failure.getMessage().contains(markedException ? "MissingConditionValue" : "no diagnosed violation"));
        assertEquals(withLine, failure.getMessage().contains(" [line="));
        if (withLine) {
            assertTrue(failure.getMessage().contains("[line=42]"));
        }
        assertTrue(question.getInteractions().isEmpty());
    }

    /** Засчитанный ответ сохраняет состояние решения, незасчитанный — нет. */
    @Test
    void acceptedAnswerSavesStateAndRejectedDoesNot() {
        // Arrange.
        var question = bankQuestion(IF_THEN);
        var accepted = trace(question, IF_THEN, 2);

        // Act.
        var correct = judge(question, accepted);
        var wrong = judge(question, withMistake(question, IF_THEN, 1, IF_THEN.action(3)));

        // Assert.
        assertNotNull(correct.stateFacts());
        assertNull(wrong.stateFacts());
    }

    /** Каждый шаг эталонной трассы засчитывается одинаково при продолжении из сохранённого состояния и при восстановлении по ответам. */
    @ParameterizedTest
    @MethodSource("bank")
    void savedStateContinuesTraceLikeReplay(BankQuestion bankQuestion) {
        // Arrange.
        var fresh = bankQuestion(bankQuestion);
        var question = fresh;
        var given = new ArrayList<AnswerObjectData>();

        for (int step = 0; step < bankQuestion.steps(); step++) {
            given.add(action(fresh, bankQuestion.action(step)));

            // Act.
            var saved = judge(question, given);
            var replayed = judge(fresh, given);

            // Assert.
            var stepDescription = bankQuestion.file() + " на шаге " + (step + 1);
            assertTrue(replayed.isAnswerCorrect(), stepDescription);
            assertEquals(List.of(), replayed.violations(), stepDescription);
            assertEquals(bankQuestion.steps() - given.size(), replayed.stepsLeft(), stepDescription);
            assertFalse(replayed.appliedKnowledge().isEmpty(), stepDescription);

            assertTrue(saved.isAnswerCorrect(), stepDescription);
            assertEquals(replayed.appliedKnowledge(), saved.appliedKnowledge(), stepDescription);
            assertEquals(replayed.stateFacts().size(), saved.stateFacts().size(), stepDescription);
            question = withAccepted(question, given, saved);
        }
    }

    /** Состояние, построенное по другим ответам, не используется: трасса восстанавливается по присланным ответам. */
    @Test
    void stateOfOtherAnswersIsNotUsed() {
        // Arrange.
        var question = bankQuestion(WHILE_ONE_ITERATION);
        var withLaterState = withJudgedSteps(question, trace(question, WHILE_ONE_ITERATION, 5));

        // Act.
        var result = judge(withLaterState, trace(question, WHILE_ONE_ITERATION, 3));

        // Assert.
        assertTrue(result.isAnswerCorrect());
        assertEquals(WHILE_ONE_ITERATION.steps() - 3, result.stepsLeft());
    }

    // ---- getAnyNextCorrectAnswer ----

    /** Подсказки повторяют эталонную трассу. */
    @ParameterizedTest
    @MethodSource("bank")
    void hintsFollowTrace(BankQuestion bankQuestion) {
        // Arrange.
        var question = bankQuestion(bankQuestion);
        var given = new ArrayList<AnswerObjectData>();

        for (int step = 0; step < bankQuestion.steps(); step++) {
            var expected = action(question, bankQuestion.action(step));
            var stepDescription = bankQuestion.file() + " на шаге " + (step + 1);

            // Act.
            var hint = domain().getAnyNextCorrectAnswer(question, Language.RUSSIAN);

            // Assert.
            assertEquals(1, hint.answers.size(), stepDescription);
            var answer = hint.answers.getFirst();
            assertEquals(expected, answer.left(), stepDescription);
            assertEquals(expected, answer.right(), stepDescription);
            assertNull(hint.lawName);

            given.add(answer.left());
            var judged = judge(question, given);
            assertTrue(judged.isAnswerCorrect(), stepDescription);
            assertNotNull(judged.stateFacts(), stepDescription);
            question = withAccepted(question, given, judged);
        }
    }

    /** Ошибочная попытка на подсказку не влияет. */
    @Test
    void hintIgnoresMistakenInteraction() {
        // Arrange.
        var question = bankQuestion(SEQUENCE);
        var mistaken = question.withInteraction(interaction(1L, List.of(action(question, SEQUENCE.action(1))),
                List.of(violation(ACTIONS_IN_ORDER_SKILL)), SEQUENCE.steps()));

        // Act.
        var hint = domain().getAnyNextCorrectAnswer(mistaken, Language.RUSSIAN);

        // Assert.
        assertEquals(SEQUENCE.action(0), hint.answers.getFirst().left().getDomainInfo());
    }

    // ---- getFullSolutionTrace ----

    /** Трасса показывает по порядку только действия засчитанных ответов, пропуская действия без кнопки. */
    @ParameterizedTest
    @MethodSource("bank")
    void solutionTraceShowsExactlyAnsweredActions(BankQuestion bankQuestion) {
        // Arrange.
        var question = bankQuestion(bankQuestion);
        var solved = withCorrectSteps(question, trace(question, bankQuestion), bankQuestion);

        // Act.
        var trace = texts(domain().getFullSolutionTrace(solved, Language.RUSSIAN));

        // Assert.
        assertEquals(bankQuestion.steps(), trace.size(), bankQuestion.file());
        for (int step = 0; step < trace.size(); step++) {
            String act = TRACE_ACT.formatted(bankQuestion.action(step).split(",")[0]);
            assertTrue(trace.get(step).startsWith(act), bankQuestion.file() + " на шаге " + (step + 1)
                    + ": ожидалось " + act + ", получено " + trace.get(step));
        }
    }

    /** Начало программы, вход в ветвление и в его ветвь, BEGIN и END ветвления и блока не показываются. */
    @Test
    void solutionTraceSkipsActionsWithoutButtons() {
        // Arrange.
        var question = bankQuestion(IF_THEN);
        var solved = withCorrectSteps(question, trace(question, IF_THEN), IF_THEN);

        // Act.
        var trace = texts(domain().getFullSolutionTrace(solved, Language.RUSSIAN));

        // Assert.
        assertEquals(List.of("global_statements_structure_action_first_ast6", "global_statements_structure_action_next_ast19",
                        "if_structure_action_first_cond_ast29", "block_structure_action_first_ast43",
                        "global_statements_structure_action_next_ast98", "global_statements_structure_action_next_ast124",
                        "global_statements_structure_action_next_ast131"),
                trace.stream().map(ControlFlowDTDomainJudgeTest::actionOf).toList());
    }

    /** Повторы действия нумеруются, а после тире стоит значение условия. */
    @Test
    void solutionTraceCountsRepeatsAndShowsConditionValues() {
        // Arrange.
        var question = bankQuestion(RECURSION_FACTORIAL);
        var solved = withCorrectSteps(question, trace(question, RECURSION_FACTORIAL), RECURSION_FACTORIAL);

        // Act.
        var conditions = linesOf(texts(domain().getFullSolutionTrace(solved, Language.RUSSIAN)), CONDITION_OF_FACT);

        // Assert.
        assertEquals(3, conditions.size());
        assertTrue(conditions.get(0).contains("1-й") && conditions.get(0).contains(valueHint("ложь")), conditions.get(0));
        assertTrue(conditions.get(1).contains("2-й") && conditions.get(1).contains(valueHint("ложь")), conditions.get(1));
        assertTrue(conditions.get(2).contains("3-й") && conditions.get(2).contains(valueHint("истина")), conditions.get(2));
    }

    /** BEGIN и END вызова называют вызов в его роде и несут подсказку значения, по которой dropdown ищет значения. */
    @Test
    void solutionTraceNamesCallBoundariesWithValueHints() {
        // Arrange.
        var question = bankQuestion(NESTED_CALLS);
        var solved = withCorrectSteps(question, trace(question, NESTED_CALLS), NESTED_CALLS);

        // Act.
        var trace = texts(domain().getFullSolutionTrace(solved, Language.RUSSIAN));

        // Assert.
        var begin = linesOf(trace, "func_call_structure_action_BEGIN_ast25");
        var end = linesOf(trace, "func_call_structure_action_END_ast25");
        assertEquals(1, begin.size());
        assertTrue(begin.getFirst().contains("вызов функции"), begin.getFirst());
        assertTrue(begin.getFirst().contains("начал выполняться"), begin.getFirst());
        assertTrue(begin.getFirst().contains(" — " + valueHint("square(2)")), begin.getFirst());
        assertTrue(end.getFirst().contains("завершил выполнение"), end.getFirst());
        assertTrue(end.getFirst().contains(valueHint("square(2)")), end.getFirst());
    }

    /** Действие без значения выводится без тире. */
    @Test
    void solutionTraceOmitsDashWithoutValue() {
        // Arrange.
        var question = bankQuestion(SEQUENCE);
        var solved = withCorrectSteps(question, trace(question, SEQUENCE), SEQUENCE);

        // Act.
        var trace = texts(domain().getFullSolutionTrace(solved, Language.RUSSIAN));

        // Assert.
        assertTrue(trace.stream().noneMatch(line -> line.contains("—") || line.contains("value-hint")), trace.toString());
    }

    /** До первого ответа трасса пуста. */
    @Test
    void solutionTraceBeforeFirstAnswerIsEmpty() {
        // Act.
        var trace = domain().getFullSolutionTrace(bankQuestion(SEQUENCE), Language.RUSSIAN);

        // Assert.
        assertEquals(List.of(), trace);
    }

    /** Последняя ошибка попадает в трассу подсвеченной, но не как акт трассы. */
    @Test
    void solutionTraceHighlightsLastMistake() {
        // Arrange.
        var question = bankQuestion(SEQUENCE);
        var afterMistake = question.withInteraction(interaction(1L, List.of(action(question, SEQUENCE.action(1))),
                List.of(violation(ACTIONS_IN_ORDER_SKILL)), SEQUENCE.steps()));
        var afterCorrect = question.withInteraction(interaction(2L, List.of(action(question, SEQUENCE.action(0))), List.of(), 1));

        // Act.
        var mistaken = texts(domain().getFullSolutionTrace(afterMistake, Language.RUSSIAN));
        var correct = texts(domain().getFullSolutionTrace(afterCorrect, Language.RUSSIAN));

        // Assert.
        assertEquals(1, mistaken.size());
        assertTrue(mistaken.getLast().startsWith("<span class=\"warning\">"), mistaken.getLast());
        assertFalse(mistaken.getLast().contains("trace-act"), mistaken.getLast());
        assertFalse(correct.getLast().contains("warning"), correct.getLast());
        assertTrue(correct.getLast().startsWith(TRACE_ACT.formatted(SEQUENCE.action(0))), correct.getLast());
    }

    /** Ошибки вперемешку с верными шагами: в трассе верные шаги и только последняя ошибка. */
    @Test
    void solutionTraceKeepsCorrectStepsThroughMistakes() {
        // Arrange.
        var question = bankQuestion(IF_THEN);
        var clicks = List.of(IF_THEN.action(0), IF_THEN.action(1), IF_THEN.action(3), IF_THEN.action(2), IF_THEN.action(4), IF_THEN.action(3));
        var correctSteps = List.of(1, 2, 2, 3, 3, 4);

        for (int step = 0; step < clicks.size(); step++) {
            var given = new ArrayList<>(question.findLatestCorrectAnswers().stream().map(AnswerData::left).toList());
            given.add(action(question, clicks.get(step)));
            var result = judge(question, given);
            question = question.withInteraction(interaction(step + 1, given, result.violations(), result.stepsLeft()));
            var reference = texts(domain().getFullSolutionTrace(
                    withCorrectSteps(bankQuestion(IF_THEN), trace(question, IF_THEN, correctSteps.get(step)), IF_THEN), Language.RUSSIAN));

            // Act.
            var trace = texts(domain().getFullSolutionTrace(question, Language.RUSSIAN));

            // Assert.
            assertEquals(correctSteps.get(step) == given.size(), result.isAnswerCorrect(), "шаг " + step);
            assertEquals(reference.size() + (result.isAnswerCorrect() ? 0 : 1), trace.size(), "шаг " + step);
            assertEquals(reference, trace.subList(0, reference.size()), "шаг " + step);
            if (!result.isAnswerCorrect()) {
                assertTrue(trace.getLast().startsWith("<span class=\"warning\">"), trace.getLast());
            }
        }
    }

    /** Трасса локализована, включая значения условий. */
    @Test
    void solutionTraceIsLocalized() {
        // Arrange.
        var question = bankQuestion(IF_THEN);
        var solved = withCorrectSteps(question, trace(question, IF_THEN), IF_THEN);

        // Act.
        var english = texts(domain().getFullSolutionTrace(solved, Language.ENGLISH));
        var russian = texts(domain().getFullSolutionTrace(solved, Language.RUSSIAN));

        // Assert.
        assertEquals(russian.size(), english.size());
        assertTrue(english.getFirst().contains("executed</span> for the"), english.getFirst());
        assertTrue(english.stream().noneMatch(line -> CYRILLIC.matcher(line).find()), english.toString());
        assertTrue(linesOf(english, IF_THEN.action(2)).getFirst().contains(valueHint("true")));
    }

    // ---- частичная трасса ----

    /** Шаги, выполненные в условии вопроса, видны в трассе до первого ответа. */
    @Test
    void skippedFirstStepsAreShownBeforeFirstAnswer() {
        // Act.
        var trace = texts(domain().getFullSolutionTrace(bankQuestion(RECURSION_FACTORIAL_PARTIAL), Language.RUSSIAN));

        // Assert.
        assertEquals(List.of(FACT_3_BEGIN, CONDITION_OF_FACT, INNER_FACT_BEGIN, CONDITION_OF_FACT),
                trace.stream().map(ControlFlowDTDomainJudgeTest::actionOf).toList());
    }

    /** Ответы после пропущенных шагов засчитываются, а после последнего шага студента трасса сама доходит до конца программы. */
    @Test
    void traceIsCompletedAfterLastStudentStep() {
        // Arrange.
        var question = bankQuestion(RECURSION_FACTORIAL_PARTIAL);
        var given = new ArrayList<AnswerObjectData>();

        for (int step = 0; step < RECURSION_FACTORIAL_PARTIAL.steps(); step++) {
            given.add(action(question, RECURSION_FACTORIAL_PARTIAL.action(step)));

            // Act.
            var result = judge(question, given);

            // Assert.
            assertTrue(result.isAnswerCorrect(), "на шаге " + step);
            assertEquals(RECURSION_FACTORIAL_PARTIAL.steps() - given.size(), result.stepsLeft());
            question = withAccepted(question, given, result);
        }
        var trace = texts(domain().getFullSolutionTrace(question, Language.RUSSIAN));

        // Assert.
        // 4 шага из условия, 5 ответов студента и 3 шага, выполненных тренажёром.
        assertEquals(12, trace.size());
        assertEquals(List.of(INNER_FACT_END, RESULT_OF_INNER_FACT, FACT_3_END),
                trace.subList(9, 12).stream().map(ControlFlowDTDomainJudgeTest::actionOf).toList());
    }

    // ---- вспомогательное ----

    private static Judgement.Verdict judge(QuestionData question, List<AnswerObjectData> answers) {
        return verdict(domain().judgeAnswer(question, answers(answers), List.of(), Language.RUSSIAN));
    }

    private static List<AnswerObjectData> withMistake(QuestionData question, BankQuestion bankQuestion, int correctSteps, String wrongAction) {
        var given = new ArrayList<>(trace(question, bankQuestion, correctSteps));
        given.add(action(question, wrongAction));
        return given;
    }

    private static List<String> texts(List<HyperText> trace) {
        return trace.stream().map(HyperText::getText).toList();
    }

    private static List<String> linesOf(List<String> trace, String action) {
        String act = TRACE_ACT.formatted(action);
        return trace.stream().filter(line -> line.startsWith(act)).toList();
    }

    private static String actionOf(String line) {
        return line.substring(line.indexOf("data-action=\"") + "data-action=\"".length(), line.indexOf("\">"));
    }

    private static String valueHint(String value) {
        return "<span class=\"value-hint\">" + value + "</span>";
    }

    private static List<String> knowledgeNames(List<ViolationData> violations) {
        return violations.stream().map(ViolationData::getKnowledgeName).toList();
    }

    private static QuestionData withCorrectSteps(QuestionData question, List<AnswerObjectData> given, BankQuestion bankQuestion) {
        return DomainFixtures.withCorrectSteps(question, given, bankQuestion.steps());
    }

    /** Вопрос после засчитанного ответа: верное взаимодействие с этими ответами и сохранённым состоянием решения. */
    private static QuestionData withAccepted(QuestionData question, List<AnswerObjectData> given, Judgement.Verdict judged) {
        var accepted = interaction(question.getInteractions().size() + 1L, List.copyOf(given), List.of(), judged.stepsLeft());
        return question.withInteraction(accepted, judged.stateFacts());
    }

    /** Вопрос, в котором ответы засчитаны по одному, как в тренажёре. */
    private static QuestionData withJudgedSteps(QuestionData question, List<AnswerObjectData> given) {
        var result = question;
        for (int step = 1; step <= given.size(); step++) {
            var judged = judge(result, given.subList(0, step));
            assertTrue(judged.isAnswerCorrect(), "на шаге " + step);
            result = withAccepted(result, given.subList(0, step), judged);
        }
        return result;
    }
}
