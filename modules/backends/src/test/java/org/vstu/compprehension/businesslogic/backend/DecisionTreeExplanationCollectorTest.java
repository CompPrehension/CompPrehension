package org.vstu.compprehension.businesslogic.backend;

import its.model.definition.DomainModel;
import its.model.nodes.AggregationMethod;
import its.model.nodes.BranchAggregationNode;
import its.model.nodes.BranchResult;
import its.model.nodes.BranchResultNode;
import its.model.nodes.DecisionTree;
import its.model.nodes.Outcomes;
import its.model.nodes.ThoughtBranch;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecisionTreeExplanationCollectorTest {

    private final DecisionTreeReasonerBackend backend = new DecisionTreeReasonerBackend();

    /** Агрегация OR из нескольких ошибок выводит локализованный заголовок ветви. */
    @Test
    void orAggregationShowsLocalizedHeaderForMultipleErrors() {
        // Arrange.
        DecisionTree tree = aggregationTree(AggregationMethod.OR, List.of(
                errorBranch("skill_a", "Первая причина", "First reason"),
                errorBranch("skill_b", "Вторая причина", "Second reason")
        ));
        DomainModel model = new DomainModel();
        var output = backend.judge(new DecisionTreeReasonerBackend.Input(model, tree));

        // Act.
        String russian = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.RUSSIAN)
                .toHyperText(Language.RUSSIAN).getText();
        String english = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.ENGLISH)
                .toHyperText(Language.ENGLISH).getText();

        // Assert.
        assertTrue(russian.contains("<i>влияет любое из нижеперечисленного...</i>"), russian);
        assertTrue(russian.contains("Первая причина") && russian.contains("Вторая причина"), russian);
        assertTrue(english.contains("<i>it is influenced by any of the following...</i>"), english);
        assertTrue(english.contains("First reason") && english.contains("Second reason"), english);
    }

    /** Одиночная ошибка в ветви OR не оборачивается в лишний заголовок агрегации. */
    @Test
    void orAggregationWithSingleErrorOmitsWrapperHeader() {
        // Arrange.
        DecisionTree tree = aggregationTree(AggregationMethod.OR, List.of(
                errorBranch("skill_a", "Единственная причина", "Only reason")
        ));
        DomainModel model = new DomainModel();
        var output = backend.judge(new DecisionTreeReasonerBackend.Input(model, tree));

        // Act.
        String russian = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.RUSSIAN)
                .toHyperText(Language.RUSSIAN).getText();

        // Assert.
        assertEquals("Единственная причина", russian);
    }

    /** Сверхлимитные однотипные ошибки в ветви OR сворачиваются с точным числом скрытых и верным склонением. */
    @ParameterizedTest
    @CsvSource({
            "4, '...и ещё 1 похожая ошибка', '...and also 1 more similar error'",
            "5, '...и ещё 2 похожие ошибки', '...and also 2 more similar errors'",
            "8, '...и ещё 5 похожих ошибок', '...and also 5 more similar errors'"
    })
    void similarErrorsInOrBranchCollapseWithAccurateCountAndPlurals(
            int totalErrors, String expectedRussian, String expectedEnglish) {
        // Arrange.
        List<ThoughtBranch> branches = new ArrayList<>();
        for (int i = 1; i <= totalErrors; i++) {
            branches.add(errorBranch("same_skill", i + "-я ошибка", "Case " + i + " failed"));
        }
        DecisionTree tree = aggregationTree(AggregationMethod.OR, branches);
        DomainModel model = new DomainModel();
        var output = backend.judge(new DecisionTreeReasonerBackend.Input(model, tree));

        // Act.
        String russian = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.RUSSIAN)
                .toHyperText(Language.RUSSIAN).getText();
        String english = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.ENGLISH)
                .toHyperText(Language.ENGLISH).getText();

        // Assert.
        assertTrue(russian.contains("1-я ошибка") && russian.contains("3-я ошибка"), russian);
        assertFalse(russian.contains("4-я ошибка"), russian);
        assertTrue(russian.contains("<i>" + expectedRussian + "</i>"), russian);
        assertTrue(english.contains("<i>" + expectedEnglish + "</i>"), english);
    }

    /** Сверхлимитные однотипные подсказки в ветви AND сворачиваются с формой числительного для подсказок. */
    @ParameterizedTest
    @CsvSource({
            "4, '...и ещё 1 похожая подсказка', '...and also 1 more similar hint'",
            "5, '...и ещё 2 похожие подсказки', '...and also 2 more similar hints'",
            "8, '...и ещё 5 похожих подсказок', '...and also 5 more similar hints'"
    })
    void similarHintsInAndBranchCollapseWithAccurateCountAndPlurals(
            int totalHints, String expectedRussian, String expectedEnglish) {
        // Arrange.
        List<ThoughtBranch> branches = new ArrayList<>();
        for (int i = 1; i <= totalHints; i++) {
            branches.add(hintBranch("same_skill", i + "-я подсказка", "Step " + i + " ready"));
        }
        DecisionTree tree = aggregationTree(AggregationMethod.AND, branches);
        DomainModel model = new DomainModel();
        var output = backend.judge(new DecisionTreeReasonerBackend.Input(model, tree));

        // Act.
        String russian = DecisionTreeExplanationCollector.collect(
                Explanation.Type.HINT, output.results(), model, null, Language.RUSSIAN)
                .toHyperText(Language.RUSSIAN).getText();
        String english = DecisionTreeExplanationCollector.collect(
                Explanation.Type.HINT, output.results(), model, null, Language.ENGLISH)
                .toHyperText(Language.ENGLISH).getText();

        // Assert.
        assertTrue(russian.contains("1-я подсказка") && russian.contains("3-я подсказка"), russian);
        assertFalse(russian.contains("4-я подсказка"), russian);
        assertTrue(russian.contains("<i>" + expectedRussian + "</i>"), russian);
        assertTrue(english.contains("<i>" + expectedEnglish + "</i>"), english);
    }

    /** Для языка без отдельного перевода ресурсов бэкенда используется базовый английский без исключений. */
    @Test
    void unsupportedLanguageFallsBackToEnglishLabels() {
        // Arrange.
        List<ThoughtBranch> branches = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            BranchResultNode node = new BranchResultNode(BranchResult.ERROR, null);
            node.getMetadata().add("skill", "same_skill");
            node.getMetadata().add("PL", "explanation", i + ". przyczyna");
            branches.add(new ThoughtBranch(node));
        }
        DecisionTree tree = aggregationTree(AggregationMethod.OR, branches);
        DomainModel model = new DomainModel();
        var output = backend.judge(new DecisionTreeReasonerBackend.Input(model, tree));

        // Act.
        String polish = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.POLISH)
                .toHyperText(Language.POLISH).getText();

        // Assert.
        assertTrue(polish.contains("<i>it is influenced by any of the following...</i>"), polish);
        assertTrue(polish.contains("<i>...and also 2 more similar errors</i>"), polish);
    }

    /** Если у узла нет перевода объяснения на нужный язык, студент видит локализованную заглушку. */
    @Test
    void missingLocaleExplanationUsesLocalizedFallback() {
        // Arrange.
        BranchResultNode node = new BranchResultNode(BranchResult.ERROR, null);
        node.getMetadata().add("EN", "explanation", "English only");
        DecisionTree tree = new DecisionTree(List.of(), List.of(), new ThoughtBranch(node));
        DomainModel model = new DomainModel();
        var output = backend.judge(new DecisionTreeReasonerBackend.Input(model, tree));

        // Act.
        String russian = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.RUSSIAN)
                .toHyperText(Language.RUSSIAN).getText();
        String polish = DecisionTreeExplanationCollector.collect(
                Explanation.Type.ERROR, output.results(), model, null, Language.POLISH)
                .toHyperText(Language.POLISH).getText();

        // Assert.
        assertEquals("Неверно", russian);
        assertEquals("Wrong", polish);
    }

    private static @NotNull DecisionTree aggregationTree(
            @NotNull AggregationMethod method,
            @NotNull List<ThoughtBranch> branches) {
        BranchAggregationNode node = new BranchAggregationNode(method, branches, new Outcomes<>(List.of()));
        return new DecisionTree(List.of(), List.of(), new ThoughtBranch(node));
    }

    private static @NotNull ThoughtBranch errorBranch(
            @Nullable String skill, @NotNull String ruText, @NotNull String enText) {
        return resultBranch(BranchResult.ERROR, skill, ruText, enText);
    }

    private static @NotNull ThoughtBranch hintBranch(
            @Nullable String skill, @NotNull String ruText, @NotNull String enText) {
        return resultBranch(BranchResult.CORRECT, skill, ruText, enText);
    }

    private static @NotNull ThoughtBranch resultBranch(
            @NotNull BranchResult result, @Nullable String skill, @NotNull String ruText, @NotNull String enText) {
        BranchResultNode node = new BranchResultNode(result, null);
        if (skill != null) {
            node.getMetadata().add("skill", skill);
        }
        node.getMetadata().add("RU", "explanation", ruText);
        node.getMetadata().add("EN", "explanation", enText);
        return new ThoughtBranch(node);
    }
}
