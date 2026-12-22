package org.vstu.compprehension.businesslogic.backend;

import io.brookite.termannotations.DomainTermAnnotationProcessor;
import io.brookite.termannotations.DomainTermDictionary;
import tpg.model.definition.DomainModel;
import tpg.model.nodes.AggregationMethod;
import tpg.model.nodes.AggregationNode;
import tpg.model.nodes.BranchResult;
import tpg.model.nodes.BranchResultNode;
import tpg.model.nodes.DecisionTree;
import tpg.model.nodes.DecisionTreeElement;
import tpg.questions.formulations.TemplatingUtils;
import tpg.reasoner.LearningSituation;
import tpg.reasoner.nodes.AggregationDecisionTreeTraceElement;
import tpg.reasoner.nodes.DecisionTreeTrace;
import tpg.reasoner.nodes.DecisionTreeTraceElement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.businesslogic.HyperText;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;

/** Сборщик дерева объяснений из трассы рассуждений по дереву решений. */
public final class DecisionTreeExplanationCollector {

    public static final int MAX_SIMILAR_EXPLANATION_COUNT = 3;

    private static final String MESSAGES_BUNDLE = "backends.dt-reasoner-messages";
    // Без fallback на системную локаль JVM: неизвестные языки всегда берут базовый английский бандл.
    private static final ResourceBundle.Control NO_FALLBACK_CONTROL =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);
    private static final Map<Language, ResourceBundle> BUNDLES = loadBundles();
    private static final DomainTermTooltipVisualizer TOOLTIP_VISUALIZER = new DomainTermTooltipVisualizer();

    private enum AggregationPolicy {
        DEFAULT,
        SIM_AND,
        SIM_OR
    }

    private DecisionTreeExplanationCollector() {
    }

    public static @NotNull Explanation collect(
            @NotNull Explanation.Type type,
            @NotNull DecisionTreeTrace trace,
            @NotNull DomainModel domainModel,
            @Nullable DomainTermDictionary termDictionary,
            @NotNull Language lang) {
        return collect(type, trace, trace.getFirst().getNode().getDecisionTree(),
                new LearningSituation(domainModel, trace.getFirst().getVariablesSnapshot()), termDictionary, lang);
    }

    public static @NotNull Explanation collect(
            @NotNull Explanation.Type type,
            @NotNull DecisionTreeTrace trace,
            @NotNull DecisionTree root,
            @NotNull LearningSituation situation,
            @Nullable DomainTermDictionary termDictionary,
            @NotNull Language lang) {
        DomainTermAnnotationProcessor annotationProcessor = termDictionary != null
                ? new DomainTermAnnotationProcessor(termDictionary, lang.toLocale())
                : null;
        Explanation result = Explanation.aggregate(type, collectExplanations(
                type, trace, root, null, AggregationPolicy.DEFAULT, situation, annotationProcessor, lang));
        String prefix = Explanation.getCommonPrefix(result.getChildren(), "");
        if (result.getChildren().size() > 1 && !prefix.isEmpty()) {
            String header = prefix.trim();
            if (header.endsWith(",")) {
                header = header.substring(0, header.length() - 1);
            }
            result.setRawMessage(new HyperText(header.concat(":")));
        }
        propagateCommonKnowledgeName(result);
        reduceSimilarExplanations(result.getChildren(), type, lang);
        return result;
    }

    private static @NotNull List<Explanation> collectExplanations(
            @NotNull Explanation.Type type,
            @NotNull DecisionTreeTrace trace,
            @NotNull DecisionTree root,
            @Nullable Explanation parent,
            @NotNull AggregationPolicy policy,
            @NotNull LearningSituation rootSituation,
            @Nullable DomainTermAnnotationProcessor annotationProcessor,
            @NotNull Language lang) {
        List<Explanation> traceExplanations = new ArrayList<>();
        for (DecisionTreeTraceElement<?, ?> element : trace) {
            Collection<DecisionTreeTrace> nestedTraces = element.nestedTraces();
            boolean hasNested = nestedTraces != null && !nestedTraces.isEmpty();
            if (!hasNested
                    && element.getNode() instanceof BranchResultNode res
                    && (type == Explanation.Type.ERROR) != BranchResult.CORRECT.equals(element.getNodeResult())
                    && element.getNode().getMetadata().containsAny("explanation")) {
                LearningSituation learningSituation = new LearningSituation(rootSituation.getDomainModel(), element.getVariablesSnapshot());
                Explanation explanation = extractExplanation(res, root, rootSituation, lang, learningSituation);
                if (annotationProcessor != null) {
                    annotateTerms(explanation, annotationProcessor);
                }
                traceExplanations.add(explanation);
            } else {
                Explanation branchParent = parent;
                boolean createdBranch = false;
                AggregationPolicy newPolicy = policy;
                if (element.getNode() instanceof AggregationNode agg) {
                    if (AggregationMethod.AND.equals(agg.getAggregationMethod())) {
                        newPolicy = AggregationPolicy.SIM_AND;
                        if (type == Explanation.Type.HINT && policy != newPolicy) {
                            // ":" склеивается с общим префиксом ветви в Explanation.recursiveBuildHyperText.
                            branchParent = new Explanation(type, ":");
                            traceExplanations.add(branchParent);
                            createdBranch = true;
                        }
                    } else if (AggregationMethod.OR.equals(agg.getAggregationMethod())) {
                        newPolicy = AggregationPolicy.SIM_OR;
                        if (type == Explanation.Type.ERROR && policy != newPolicy) {
                            // Тег <i>…</i> отфильтровывает заголовок в Explanation.getCommonPrefix.
                            String msg = "<i>" + getMessage("explanation.or_also_hint", lang) + "</i>";
                            branchParent = new Explanation(type, msg);
                            traceExplanations.add(branchParent);
                            createdBranch = true;
                        }
                    }
                }
                if (hasNested) {
                    for (DecisionTreeTrace subTrace : getExplainingTraces(element)) {
                        traceExplanations.addAll(collectExplanations(
                                type, subTrace, root, branchParent, newPolicy, rootSituation, annotationProcessor, lang));
                    }
                }
                if (createdBranch) {
                    if (branchParent.getChildren().size() <= 1) {
                        traceExplanations.remove(branchParent);
                        if (branchParent.getChildren().size() == 1) {
                            traceExplanations.add(branchParent.getChildren().getFirst());
                        }
                    } else {
                        propagateCommonKnowledgeName(branchParent);
                        reduceSimilarExplanations(branchParent.getChildren(), type, lang);
                    }
                }
            }
        }

        if (parent == null) {
            List<Explanation> nonEmpty = new ArrayList<>(traceExplanations.size());
            for (Explanation explanation : traceExplanations) {
                if (!explanation.isEmpty()) {
                    nonEmpty.add(explanation);
                }
            }
            return nonEmpty;
        }
        for (Explanation explanation : traceExplanations) {
            if (!explanation.isEmpty()) {
                parent.getChildren().add(explanation);
            }
        }
        return List.of();
    }

    static void annotateTerms(@NotNull Explanation explanation, @NotNull DomainTermAnnotationProcessor annotationProcessor) {
        String annotated = annotationProcessor.apply(explanation.getRawMessage().toString(), TOOLTIP_VISUALIZER);
        explanation.setRawMessage(new HyperText(annotated));
    }

    // Агрегацию объясняют только ветви с её же итогом: при верном итоге or/hyp ошибки неподошедших ветвей
    // не показываются, при ошибочном итоге and — подсказки удачных ветвей. And без вывода с ошибочной частью —
    // чужое допущение, к ответу не ведущее: объяснять в нём нечего, иначе необъяснённый ответ получил бы объяснения
    // чужих допущений. Без ошибочной части это рассуждение правильного решения, и его запасной вывод объясняет ответ.
    static @NotNull Collection<DecisionTreeTrace> getExplainingTraces(@NotNull DecisionTreeTraceElement<?, ?> element) {
        if (element instanceof AggregationDecisionTreeTraceElement<?> aggregation) {
            if (aggregation.getNode().getAggregationMethod() == AggregationMethod.AND
                    && aggregation.getNodeResult() == BranchResult.NULL
                    && aggregation.nestedTraces().stream().anyMatch(branch -> branch.getBranchResult() == BranchResult.ERROR)) {
                return List.of();
            }
            return aggregation.nestedTraces().stream()
                    .filter(branch -> branch.getBranchResult() == aggregation.getNodeResult())
                    .toList();
        }
        return Objects.requireNonNullElse(element.nestedTraces(), List.of());
    }

    private static @NotNull Explanation extractExplanation(
            @NotNull BranchResultNode resultNode,
            @NotNull DecisionTree root,
            @NotNull LearningSituation rootSituation,
            @NotNull Language lang,
            @NotNull LearningSituation learningSituation) {
        String localizationCode = lang.toLocaleString();
        Explanation.Type type = resultNode.getValue() == BranchResult.CORRECT
                ? Explanation.Type.HINT
                : Explanation.Type.ERROR;
        Object explanation = resultNode.getMetadata().get(localizationCode, "explanation");
        String expanded;
        if (explanation == null) {
            expanded = getMessage("explanation.missing", lang);
        } else {
            String prefix = renderPrefix(resultNode.getDecisionTree(), learningSituation, root, rootSituation,
                    type == Explanation.Type.HINT ? "hint_prefix" : "error_prefix", localizationCode);
            expanded = prefix + TemplatingUtils.interpret(explanation.toString(), learningSituation, localizationCode, Map.of());
        }
        Explanation result = new Explanation(type, expanded);
        String skillName = resultNode.getMetadata().getString("skill");
        if (skillName != null) {
            result.setCurrentKnowledgeName(skillName);
        }
        Object muted = resultNode.getMetadata().get("muted");
        if (Boolean.TRUE.equals(muted)
                || (muted != null && "true".equalsIgnoreCase(muted.toString().trim()))) {
            result.setMuted(true);
        }
        return result;
    }

    static @Nullable String renderTemplate(@NotNull DecisionTreeElement element, @NotNull LearningSituation situation,
                                           @NotNull String key, @NotNull String locale) {
        var template = element.getMetadata().get(locale, key);
        return template == null ? null : TemplatingUtils.interpret(template.toString(), situation, locale, Map.of());
    }

    static @NotNull String renderPrefix(
            @Nullable DecisionTree tree, @NotNull LearningSituation situation,
            @NotNull DecisionTree root, @NotNull LearningSituation rootSituation,
            @NotNull String key, @NotNull String locale) {
        var prefix = tree == null ? null : renderTemplate(tree.getMainBranch(), situation, key, locale);
        // Вложенное дерево может переименовать аргумент или связать его с другим объектом.
        if (prefix == null && tree != root) {
            prefix = renderTemplate(root.getMainBranch(), rootSituation, key, locale);
        }
        if (prefix == null && key.equals("misreasoning_prefix")) {
            throw new IllegalStateException("Decision tree with hypotheses has no " + locale + " '" + key + "' metadata");
        }
        return prefix == null ? "" : prefix;
    }

    private static void propagateCommonKnowledgeName(@NotNull Explanation branch) {
        if (branch.getChildren().isEmpty()) {
            return;
        }
        Explanation first = branch.getChildren().getFirst();
        Set<String> expectedKnowledge = first.getKnowledgeNames();
        for (Explanation child : branch.getChildren()) {
            if (!child.getKnowledgeNames().equals(expectedKnowledge)) {
                return;
            }
        }
        branch.setCurrentKnowledgeName(first.getCurrentKnowledgeName());
    }

    private static void reduceSimilarExplanations(
            @NotNull Collection<Explanation> explanations,
            @NotNull Explanation.Type type,
            @NotNull Language lang) {
        Map<String, Integer> skillCounter = new HashMap<>();
        List<Explanation> deleteCandidates = new ArrayList<>();
        for (Explanation item : explanations) {
            String knowledgeName = item.getCurrentKnowledgeName();
            if (knowledgeName == null) {
                continue;
            }
            int total = skillCounter.merge(knowledgeName, 1, Integer::sum);
            if (total > MAX_SIMILAR_EXPLANATION_COUNT) {
                deleteCandidates.add(item);
            }
        }
        if (deleteCandidates.isEmpty()) {
            return;
        }
        explanations.removeAll(deleteCandidates);
        String keyPrefix = type == Explanation.Type.ERROR ? "explanation.more_error" : "explanation.more_hint";
        String summary = formatPluralMessage(keyPrefix, deleteCandidates.size(), lang);
        // Тег <i>…</i> отфильтровывает служебную подпись в Explanation.getCommonPrefix.
        explanations.add(new Explanation(type, "<i>" + summary + "</i>"));
    }

    private static @NotNull Map<Language, ResourceBundle> loadBundles() {
        EnumMap<Language, ResourceBundle> bundles = new EnumMap<>(Language.class);
        for (Language language : Language.values()) {
            bundles.put(language, ResourceBundle.getBundle(MESSAGES_BUNDLE, language.toLocale(), NO_FALLBACK_CONTROL));
        }
        return Map.copyOf(bundles);
    }

    private static @NotNull ResourceBundle resolveBundle(@NotNull Language lang) {
        ResourceBundle bundle = BUNDLES.get(lang);
        return bundle != null ? bundle : BUNDLES.get(Language.ENGLISH);
    }

    static @NotNull String getMessage(@NotNull String key, @NotNull Language lang) {
        return resolveBundle(lang).getString(key);
    }

    private static @NotNull String formatPluralMessage(@NotNull String keyPrefix, int count, @NotNull Language lang) {
        ResourceBundle bundle = resolveBundle(lang);
        String category = resolvePluralCategory(bundle.getLocale(), count);
        String key = keyPrefix + "." + category;
        String template = bundle.containsKey(key) ? bundle.getString(key) : bundle.getString(keyPrefix + ".other");
        return template.formatted(count);
    }

    private static @NotNull String resolvePluralCategory(@NotNull Locale locale, int count) {
        int abs = Math.abs(count);
        if ("ru".equals(locale.getLanguage())) {
            int mod100 = abs % 100;
            int mod10 = abs % 10;
            if (mod10 == 1 && mod100 != 11) {
                return "one";
            }
            if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) {
                return "few";
            }
            return "many";
        }
        return abs == 1 ? "one" : "other";
    }
}
