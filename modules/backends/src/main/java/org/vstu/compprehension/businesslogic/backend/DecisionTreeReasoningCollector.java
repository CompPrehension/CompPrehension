package org.vstu.compprehension.businesslogic.backend;

import io.brookite.termannotations.DomainTermAnnotationProcessor;
import tpg.model.nodes.AggregationMethod;
import tpg.model.nodes.BranchResult;
import tpg.model.nodes.BranchResultNode;
import tpg.model.nodes.DecisionTree;
import tpg.questions.formulations.TemplatingUtils;
import tpg.reasoner.LearningSituation;
import tpg.reasoner.nodes.AggregationDecisionTreeTraceElement;
import tpg.reasoner.nodes.DecisionTreeTrace;
import tpg.reasoner.nodes.DecisionTreeTraceElement;
import tpg.reasoner.nodes.RedirectedBranchResultDecisionTreeTraceElement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.businesslogic.HyperText;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeReasoningDomain;
import org.vstu.compprehension.businesslogic.domains.Reasoning;
import org.vstu.compprehension.businesslogic.domains.ReasoningInquiry;
import org.vstu.compprehension.data.question.Assumption;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.vstu.compprehension.businesslogic.backend.DecisionTreeExplanationCollector.renderTemplate;

/** Рассуждения студента и уточняющий вопрос по трассе дерева решений. */
final class DecisionTreeReasoningCollector {
    private final @NotNull DecisionTree root;
    private final @NotNull DecisionTreeTrace trace;
    private final @NotNull LearningSituation rootSituation;
    private final @Nullable DomainTermAnnotationProcessor processor;
    private final @NotNull DecisionTreeReasoningDomain appDomain;
    private final @NotNull Language lang;
    private final boolean isAnswerCorrect;

    DecisionTreeReasoningCollector(@NotNull DecisionTreeReasonerBackend.Output output,
                                   @NotNull DecisionTreeReasoningDomain appDomain, @NotNull Language lang) {
        this.root = output.root();
        this.trace = output.results();
        this.rootSituation = output.situation();
        this.processor = appDomain.getTermDictionary()
                .map(dictionary -> new DomainTermAnnotationProcessor(dictionary, lang.toLocale())).orElse(null);
        this.appDomain = appDomain;
        this.lang = lang;
        this.isAnswerCorrect = DecisionTreeReasonerBackend.isCorrectAnswer(trace);
    }

    /**
     * Рассуждения студента, которыми дерево объяснило ответ: шаги каждого — выводы с гипотезой и верные выводы
     * с навыком, от внешнего к вложенному. Рассуждение ветвится на hyp по ветвям с выводом не null: это разные способы
     * рассуждать. В остальные агрегации заходит только по ветвям с их итогом — прочие ответ не объясняют.
     * Рассуждение без гипотез — не рассуждение студента, а проверка ответа; если гипотез нет нигде, результат пуст.
     */
    static @NotNull List<List<DecisionTreeTraceElement<?, ?>>> collectHypothesisPaths(@NotNull DecisionTreeTrace trace) {
        return collectPaths(trace).stream().filter(path -> path.stream().anyMatch(DecisionTreeReasoningCollector::isAssumption)).toList();
    }

    /** Шаг рассуждения — допущение студента: вывод, названный гипотезой. */
    static boolean isAssumption(@NotNull DecisionTreeTraceElement<?, ?> step) {
        return step.getNode().getMetadata().getString("hypothesis") != null;
    }

    private static @NotNull List<List<DecisionTreeTraceElement<?, ?>>> combine(
            @NotNull List<List<DecisionTreeTraceElement<?, ?>>> prefixes,
            @NotNull List<List<DecisionTreeTraceElement<?, ?>>> continuations) {
        return prefixes.stream()
                .flatMap(prefix -> continuations.stream()
                        .map(continuation -> Stream.concat(prefix.stream(), continuation.stream()).toList()))
                .toList();
    }

    private static @NotNull List<List<DecisionTreeTraceElement<?, ?>>> collectPaths(@NotNull DecisionTreeTrace trace) {
        List<List<DecisionTreeTraceElement<?, ?>>> paths = List.of(List.of());
        for (DecisionTreeTraceElement<?, ?> element : trace) {
            boolean isHypothesis = element instanceof AggregationDecisionTreeTraceElement<?> aggregation
                    && isHypothesisAggregation(aggregation);
            var branches = isHypothesis
                    ? explainingHypothesisBranches((AggregationDecisionTreeTraceElement<?>) element)
                    : DecisionTreeExplanationCollector.getExplainingTraces(element);
            if (branches.isEmpty()) {
                continue;
            }
            // Ветви and — ошибки, совершённые одновременно: части одного рассуждения. Ветви остальных
            // агрегаций — разные способы прийти к ответу.
            if (element instanceof AggregationDecisionTreeTraceElement<?> aggregation
                    && aggregation.getNode().getAggregationMethod() == AggregationMethod.AND) {
                for (DecisionTreeTrace branch : branches) {
                    paths = combine(paths, collectPaths(branch));
                }
                continue;
            }
            var alternatives = new ArrayList<List<DecisionTreeTraceElement<?, ?>>>();
            for (DecisionTreeTrace branch : branches) {
                var branchPaths = collectPaths(branch);
                if (isHypothesis && branchPaths.stream().anyMatch(path -> path.stream().noneMatch(DecisionTreeReasoningCollector::isAssumption))) {
                    throw new IllegalStateException("Hypothesis branch concluded by "
                            + branch.getResultingElement().getNode().getDescription() + " has no 'hypothesis' metadata");
                }
                alternatives.addAll(branchPaths);
            }
            paths = combine(paths, alternatives);
        }
        // Вывод, к которому пришла трасса, — внешнее допущение по отношению к рассуждениям внутри неё; верный вывод
        // с навыком засчитывает этот навык. Вывод через вызов другого дерева — это вывод того дерева, он уже есть
        // во вложенной трассе.
        var last = trace.getLast();
        var meta = last.getNode().getMetadata();
        if (!(last instanceof RedirectedBranchResultDecisionTreeTraceElement) && last.getNode() instanceof BranchResultNode
                && last.getNodeResult() != BranchResult.NULL
                && (meta.getString("hypothesis") != null || last.getNodeResult() == BranchResult.CORRECT && meta.getString("skill") != null)) {
            paths = paths.stream()
                    .map(path -> Stream.concat(Stream.<DecisionTreeTraceElement<?, ?>>of(last), path.stream()).toList())
                    .toList();
        }
        return paths;
    }

    /** Рассуждения, которыми студент мог прийти к ответу: по одному на каждый путь, объяснивший ответ. */
    @NotNull List<Reasoning> collect() {
        var paths = collectHypothesisPaths(trace);
        var reasonings = new ArrayList<Reasoning>();
        for (var path : paths) {
            addReasoning(reasonings, makeReasoning(reasonings.size(), path));
        }
        return reasonings;
    }

    // Одно рассуждение может прийти из разных прочтений выражения. Это одно рассуждение, если причина у него та же или
    // у одного из прочтений своей причины нет; знания прочтений объединяются.
    private static void addReasoning(@NotNull List<Reasoning> reasonings, @NotNull Reasoning added) {
        for (int i = 0; i < reasonings.size(); i++) {
            var known = reasonings.get(i);
            if (!known.assumptions().equals(added.assumptions())
                    || known.reason() != null && added.reason() != null && !known.reason().equals(added.reason())) {
                continue;
            }
            var kept = known.reason() != null ? known : added;
            reasonings.set(i, new Reasoning(known.id(), kept.assumptions(), kept.reason(), kept.explanation(),
                    union(known.violations(), added.violations()), union(known.appliedKnowledge(), added.appliedKnowledge())));
            return;
        }
        reasonings.add(added);
    }

    private static <T> @NotNull List<T> union(@NotNull List<T> left, @NotNull List<T> right) {
        return Stream.concat(left.stream(), right.stream()).distinct().toList();
    }

    // Ошибочное рассуждение студенту называют его ошибочные допущения по порядку, верное — все допущения. Верное
    // допущение без своей причины называется правилом из объяснения; рассуждение без причины на выбор не предлагается.
    // Засчитываются навыки всех верных шагов, в том числе выводов-проверок без гипотезы.
    private @NotNull Reasoning makeReasoning(int id, @NotNull List<DecisionTreeTraceElement<?, ?>> path) {
        var localizationCode = lang.toLocaleString();
        var assumed = path.stream().filter(DecisionTreeReasoningCollector::isAssumption).toList();
        boolean isCorrect = assumed.stream().allMatch(step -> step.getNodeResult() == BranchResult.CORRECT);
        var told = isCorrect ? assumed : assumed.stream().filter(step -> step.getNodeResult() == BranchResult.ERROR).toList();

        var reasons = new ArrayList<String>();
        var type = isCorrect ? Explanation.Type.HINT : Explanation.Type.ERROR;
        var explanations = new ArrayList<Explanation>();
        for (var step : told) {
            var conclusion = step.getNode();
            var situation = new LearningSituation(rootSituation.getDomainModel(), step.getVariablesSnapshot());
            var explanation = renderTemplate(conclusion, situation, "explanation", localizationCode);
            var reason = renderTemplate(conclusion, situation, "reason", localizationCode);
            if (reason == null && isCorrect) {
                reason = explanation;
            }
            if (reason == null && !isCorrect) {
                throw new IllegalStateException("Hypothesis branch concluded by " + conclusion.getDescription()
                        + " has no " + localizationCode + " 'reason' metadata");
            }
            if (reason != null) {
                // Причина — отдельная фраза, но может начинаться с подстановки, а названия в модели строчные.
                reasons.add(TemplatingUtils.capitalize(reason));
            }
            if (explanation != null) {
                var part = new Explanation(type, explanation);
                part.setCurrentKnowledgeName(requireSkill(step));
                explanations.add(part);
            }
        }

        var assumptions = assumed.stream()
                .map(step -> new Assumption(step.getNode().getMetadata().getString("hypothesis"),
                        step.getNodeResult() == BranchResult.CORRECT))
                .toList();
        var violations = isCorrect ? List.<ViolationData>of()
                : told.stream().flatMap(DecisionTreeReasoningCollector::skillsOf).distinct()
                        .map(DecisionTreeReasoningCollector::makeViolation).toList();
        var appliedKnowledge = path.stream()
                .filter(step -> step.getNodeResult() == BranchResult.CORRECT)
                .flatMap(DecisionTreeReasoningCollector::skillsOf)
                .distinct()
                .sorted()
                .toList();
        return new Reasoning(id, assumptions, reasons.isEmpty() ? null : String.join(" ", reasons),
                makeReasoningExplanation(told.getFirst(), explanations, type),
                violations, appliedKnowledge);
    }

    // Рамка ошибки относится ко всему ответу, даже если причины ошибок нашлись во вложенных деревьях.
    private @NotNull Explanation makeReasoningExplanation(@NotNull DecisionTreeTraceElement<?, ?> firstStep,
                                                           @NotNull List<Explanation> parts,
                                                           @NotNull Explanation.Type type) {
        if (parts.isEmpty()) {
            return Explanation.empty(type);
        }
        var locale = lang.toLocaleString();
        var situation = new LearningSituation(rootSituation.getDomainModel(), firstStep.getVariablesSnapshot());
        var tree = firstStep.getNode().getDecisionTree();
        var key = type == Explanation.Type.HINT ? "hint_prefix"
                : isAnswerCorrect ? "misreasoning_prefix" : "error_prefix";
        var prefix = DecisionTreeExplanationCollector.renderPrefix(tree, situation, root, rootSituation, key, locale);
        if (parts.size() == 1) {
            var part = parts.getFirst();
            part.setRawMessage(new HyperText(prefix + part.getRawMessage().getText()));
            return annotateTerms(part);
        }
        parts.forEach(this::annotateTerms);
        return annotateTerms(new CombinedExplanation(type, prefix, parts));
    }

    /** Несколько допущений с общей вводной фразой и отдельно скрываемыми причинами. */
    private static final class CombinedExplanation extends Explanation {
        CombinedExplanation(@NotNull Type type, @NotNull String prefix, @NotNull List<Explanation> parts) {
            super(type, prefix, parts);
        }

        @Override
        public @NotNull List<Explanation> splitMessages() {
            return List.of(this);
        }

        @Override
        public @NotNull HyperText toHyperText(@NotNull Language language, boolean collapse) {
            var separator = " " + DecisionTreeExplanationCollector.getMessage("explanation.besides", language) + " ";
            var details = getChildren().stream().filter(part -> !part.isMuted())
                    .map(part -> part.getRawMessage().getText()).collect(Collectors.joining(separator));
            return new HyperText(getRawMessage().getText() + details);
        }
    }

    private static @NotNull Stream<String> skillsOf(@NotNull DecisionTreeTraceElement<?, ?> step) {
        return Arrays.stream(requireSkill(step).split(";")).map(String::trim).filter(name -> !name.isEmpty());
    }

    private static @NotNull String requireSkill(@NotNull DecisionTreeTraceElement<?, ?> step) {
        var skill = step.getNode().getMetadata().getString("skill");
        if (skill == null || skill.isBlank()) {
            throw new IllegalStateException("Hypothesis branch concluded by " + step.getNode().getDescription()
                    + " has no 'skill' metadata");
        }
        return skill;
    }

    static @NotNull ViolationData makeViolation(@NotNull String knowledgeName) {
        var violation = new ViolationData();
        violation.setKnowledgeName(knowledgeName);
        violation.setViolationFacts(new ArrayList<>());
        return violation;
    }

    private @NotNull Explanation annotateTerms(@NotNull Explanation explanation) {
        if (processor != null) {
            DecisionTreeExplanationCollector.annotateTerms(explanation, processor);
        }
        return explanation;
    }

    static boolean isHypothesisAggregation(@NotNull AggregationDecisionTreeTraceElement<?> aggregation) {
        return aggregation.getNode().getAggregationMethod() == AggregationMethod.HYP;
    }

    private static @NotNull List<DecisionTreeTrace> explainingHypothesisBranches(
            @NotNull AggregationDecisionTreeTraceElement<?> aggregation) {
        return aggregation.nestedTraces().stream()
                .filter(branch -> branch.getBranchResult() != BranchResult.NULL)
                .toList();
    }

    @NotNull ReasoningInquiry makeInquiry() {
        var statement = isAnswerCorrect ? Explanation.empty(Explanation.Type.ERROR)
                : makeErrorStatement(root, rootSituation, appDomain, lang);
        return new ReasoningInquiry(interpretTreeMeta(root, "clarification_prompt", rootSituation, lang.toLocaleString()), statement);
    }

    static @NotNull Explanation makeErrorStatement(@NotNull DecisionTree tree,
                                                           @NotNull LearningSituation situation,
                                                           @NotNull DecisionTreeReasoningDomain appDomain,
                                                           @NotNull Language lang) {
        var statement = new Explanation(Explanation.Type.ERROR,
                interpretTreeMeta(tree, "error_statement", situation, lang.toLocaleString()));
        appDomain.getTermDictionary().ifPresent(dictionary -> DecisionTreeExplanationCollector.annotateTerms(
                statement, new DomainTermAnnotationProcessor(dictionary, lang.toLocale())));
        return statement;
    }

    private static @NotNull String interpretTreeMeta(@NotNull DecisionTree tree,
                                                     @NotNull String key,
                                                     @NotNull LearningSituation situation,
                                                     @NotNull String localizationCode) {
        var text = renderTemplate(tree.getMainBranch(), situation, key, localizationCode);
        if (text == null) {
            throw new IllegalStateException("Decision tree with hypotheses has no " + localizationCode
                    + " '" + key + "' metadata");
        }
        return text;
    }
}
