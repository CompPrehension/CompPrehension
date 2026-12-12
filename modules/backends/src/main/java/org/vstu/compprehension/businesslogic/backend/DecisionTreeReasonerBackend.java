package org.vstu.compprehension.businesslogic.backend;

import io.brookite.termannotations.DomainTermAnnotationProcessor;
import its.model.DomainSolvingModel;
import its.model.TypedVariable;
import its.model.definition.DomainModel;
import its.model.nodes.AggregationMethod;
import its.model.nodes.BranchResult;
import its.model.nodes.BranchResultNode;
import its.model.nodes.DecisionTree;
import its.questions.gen.formulations.TemplatingUtils;
import its.reasoner.LearningSituation;
import its.reasoner.ReasoningException;
import its.reasoner.nodes.AggregationDecisionTreeTraceElement;
import its.reasoner.nodes.DecisionTreeReasoner;
import its.reasoner.nodes.DecisionTreeTrace;
import its.reasoner.nodes.DecisionTreeTraceElement;
import its.reasoner.nodes.RedirectedBranchResultDecisionTreeTraceElement;
import lombok.extern.log4j.Log4j2;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.businesslogic.DomainToBackendAdapter;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeReasoningDomain;
import org.vstu.compprehension.businesslogic.domains.Judgement;
import org.vstu.compprehension.businesslogic.domains.Reasoning;
import org.vstu.compprehension.businesslogic.domains.ReasoningInquiry;
import org.vstu.compprehension.data.question.Assumption;
import org.vstu.compprehension.data.question.BackendFactData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.QuestionMetadataData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A reasoning backend that works with decision-tree based reasoning;<br>
 * Uses {@link DomainModel} objects to encode data, and {@link DecisionTree}s to encode reasoning processes.<br>
 * Domains aiming to support this backend should have a corresponding {@link Interface}
 * @see its.model.DomainSolvingModel
 */
@Primary
@Component
@Log4j2
public class DecisionTreeReasonerBackend
    implements Backend<DecisionTreeReasonerBackend.Input, DecisionTreeReasonerBackend.Output>
{
    public static final String BACKEND_ID = "DTReasoner";

    public static boolean isCorrectAnswer(@NotNull DecisionTreeTrace trace) {
        return trace.getBranchResult() == BranchResult.CORRECT;
    }

    @NotNull
    @Override
    public String getBackendId() {
        return BACKEND_ID;
    }

    /**
     * Information, needed to perform a decision-tree based reasoning
     * @param situationDomainModel combined question and domain data, described in the {@link DomainModel} form
     * @param decisionTree a decision tree structure that describes the reasoning process
     * @param solvingModel the domain solving model whose graphs the decision tree may call; null if it calls none
     */
    public record Input(
        DomainModel situationDomainModel,
        DecisionTree decisionTree,
        @Nullable DomainSolvingModel solvingModel
    ){
        public Input(DomainModel situationDomainModel, DecisionTree decisionTree) {
            this(situationDomainModel, decisionTree, null);
        }
    }

    /**
     * Output of a decision-tree based reasoning
     * @param situation the situation object, describing the (possibly) changed state of the source question
     * @param isReasoningDone false, if no reasoning actually happened (see {@link Interface#interpretJudgeNotPerformed}),
     *                       otherwise true
     * @param results if reasoning was actually performed, describes its results
     */
    public record Output(
        LearningSituation situation,
        boolean isReasoningDone,
        DecisionTreeTrace results
    ){}

    public static @NotNull List<DecisionTreeTraceElement<?, ?>> nestedTraceElements(@NotNull DecisionTreeTrace trace) {
        List<DecisionTreeTraceElement<?, ?>> elements = new ArrayList<>();
        appendNestedTraceElements(trace, elements);
        return elements;
    }

    private static void appendNestedTraceElements(
            @NotNull DecisionTreeTrace trace,
            @NotNull List<DecisionTreeTraceElement<?, ?>> elements) {
        for (DecisionTreeTraceElement<?, ?> element : trace) {
            elements.add(element);
            Collection<DecisionTreeTrace> nested = element.nestedTraces();
            if (nested != null) {
                for (DecisionTreeTrace subTrace : nested) {
                    appendNestedTraceElements(subTrace, elements);
                }
            }
        }
    }

    /**
     * Рассуждения студента, которыми дерево объяснило ответ: шаги каждого — выводы с гипотезой и верные выводы
     * с навыком, от внешнего к вложенному. Рассуждение ветвится на hyp по ветвям с выводом не null: это разные способы
     * рассуждать. В остальные агрегации заходит только по ветвям с их итогом — прочие ответ не объясняют.
     * Рассуждение без гипотез — не рассуждение студента, а проверка ответа; если гипотез нет нигде, результат пуст.
     */
    public static @NotNull List<List<DecisionTreeTraceElement<?, ?>>> collectHypothesisPaths(@NotNull DecisionTreeTrace trace) {
        return collectPaths(trace).stream().filter(path -> path.stream().anyMatch(DecisionTreeReasonerBackend::isAssumption)).toList();
    }

    /** Шаг рассуждения — допущение студента: вывод, названный гипотезой. */
    public static boolean isAssumption(@NotNull DecisionTreeTraceElement<?, ?> step) {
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
                if (isHypothesis && branchPaths.stream().anyMatch(path -> path.stream().noneMatch(DecisionTreeReasonerBackend::isAssumption))) {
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

    /** Вердикт по всей трассе, ход мысли в которой не установлен. */
    private static @NotNull Judgement.Verdict makeVerdict(@NotNull QuestionData question, @NotNull Output output,
                                                          @NotNull Interface adapter, boolean isAnswerCorrect,
                                                          boolean hasHypotheses, int stepsLeft, @NotNull Language lang) {
        var trace = output.results();
        var domain = adapter.getDomain();
        var type = isAnswerCorrect ? Explanation.Type.HINT : Explanation.Type.ERROR;
        var explanation = DecisionTreeExplanationCollector.collect(type, trace, output.situation().getDomainModel(),
                domain.getTermDictionary().orElse(null), lang);
        var appliedKnowledge = LeafEngagedSkillsExtractor.extract(trace).getCorrectlyApplied().stream().sorted().toList();
        if (isAnswerCorrect) {
            return new Judgement.Verdict(true, explanation, List.of(), appliedKnowledge, stepsLeft,
                    adapter.collectAcceptedState(question, output));
        }
        var violations = explanation.getKnowledgeNames().stream().map(DecisionTreeReasonerBackend::makeViolation).toList();
        if (violations.isEmpty()) {
            throw new ReasoningException("Rejected answer has no diagnosed violation for question "
                    + question.getContent().getQuestionName());
        }
        if (hasHypotheses) {
            // Запасные выводы объясняют правильное решение. Если ни одно рассуждение не привело к ответу,
            // студент видит только сообщение об ошибке, а нарушенные навыки учитываются.
            var statement = makeErrorStatement(trace.getResultingNode().getDecisionTree(), output.situation(), domain, lang);
            if (violations.size() == 1) {
                statement.setCurrentKnowledgeName(violations.getFirst().getKnowledgeName());
            }
            explanation = statement;
        }
        return new Judgement.Verdict(false, explanation, violations, appliedKnowledge, stepsLeft);
    }

    /** Рассуждения, которыми студент мог прийти к ответу: по одному на каждый путь, объяснивший ответ. */
    private static @NotNull List<Reasoning> makeReasonings(@NotNull List<List<DecisionTreeTraceElement<?, ?>>> paths,
                                                           boolean isAnswerCorrect,
                                                           @NotNull DomainModel domainModel,
                                                           @NotNull DecisionTreeReasoningDomain appDomain,
                                                           @NotNull Language lang) {
        var reasonings = new ArrayList<Reasoning>();
        for (var path : paths) {
            addReasoning(reasonings, makeReasoning(reasonings.size(), path, isAnswerCorrect, domainModel, appDomain, lang));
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
    private static @NotNull Reasoning makeReasoning(int id,
                                                    @NotNull List<DecisionTreeTraceElement<?, ?>> path,
                                                    boolean isAnswerCorrect,
                                                    @NotNull DomainModel domainModel,
                                                    @NotNull DecisionTreeReasoningDomain appDomain,
                                                    @NotNull Language lang) {
        var localizationCode = lang.toLocaleString();
        var assumed = path.stream().filter(DecisionTreeReasonerBackend::isAssumption).toList();
        boolean isCorrect = assumed.stream().allMatch(step -> step.getNodeResult() == BranchResult.CORRECT);
        var told = isCorrect ? assumed : assumed.stream().filter(step -> step.getNodeResult() == BranchResult.ERROR).toList();

        var reasons = new ArrayList<String>();
        var explanations = new ArrayList<String>();
        for (var step : told) {
            var conclusion = step.getNode();
            var situation = new LearningSituation(domainModel, step.getVariablesSnapshot());
            var reason = conclusion.getMetadata().get(localizationCode, "reason");
            if (reason == null && isCorrect) {
                reason = conclusion.getMetadata().get(localizationCode, "explanation");
            }
            if (reason == null && !isCorrect) {
                throw new IllegalStateException("Hypothesis branch concluded by " + conclusion.getDescription()
                        + " has no " + localizationCode + " 'reason' metadata");
            }
            if (reason != null) {
                // Причина — отдельная фраза, но может начинаться с подстановки, а названия в модели строчные.
                reasons.add(TemplatingUtils.capitalize(TemplatingUtils.interpret(reason.toString(), situation, localizationCode, Map.of())));
            }
            var explanation = conclusion.getMetadata().get(localizationCode, "explanation");
            if (explanation != null) {
                explanations.add(TemplatingUtils.interpret(explanation.toString(), situation, localizationCode, Map.of()));
            }
        }

        var assumptions = assumed.stream()
                .map(step -> new Assumption(step.getNode().getMetadata().getString("hypothesis"),
                        step.getNodeResult() == BranchResult.CORRECT))
                .toList();
        var violations = isCorrect ? List.<ViolationData>of()
                : told.stream().map(step -> makeViolation(requireSkill(step))).toList();
        var appliedKnowledge = path.stream()
                .filter(step -> step.getNodeResult() == BranchResult.CORRECT)
                .flatMap(step -> Arrays.stream(requireSkill(step).split(";")))
                .distinct()
                .sorted()
                .toList();
        return new Reasoning(id, assumptions, reasons.isEmpty() ? null : String.join(" ", reasons),
                makeReasoningExplanation(told.getFirst(), explanations, isCorrect, isAnswerCorrect, domainModel, appDomain, lang),
                violations, appliedKnowledge);
    }

    // Объяснения шагов продолжают рамку дерева первого шага: рамку ошибки, подсказки или, если к верному ответу
    // привело заблуждение, рамку ошибочного рассуждения («не может иметь тип» тогда неверно).
    private static @NotNull Explanation makeReasoningExplanation(@NotNull DecisionTreeTraceElement<?, ?> firstStep,
                                                                 @NotNull List<String> explanations,
                                                                 boolean isCorrect,
                                                                 boolean isAnswerCorrect,
                                                                 @NotNull DomainModel domainModel,
                                                                 @NotNull DecisionTreeReasoningDomain appDomain,
                                                                 @NotNull Language lang) {
        var type = isCorrect ? Explanation.Type.HINT : Explanation.Type.ERROR;
        if (explanations.isEmpty()) {
            return Explanation.empty(type);
        }
        var localizationCode = lang.toLocaleString();
        var situation = new LearningSituation(domainModel, firstStep.getVariablesSnapshot());
        var tree = firstStep.getNode().getDecisionTree();
        String prefix;
        if (isAnswerCorrect && !isCorrect) {
            var misreasoningPrefix = tree.getMainBranch().getMetadata().get(localizationCode, "misreasoning_prefix");
            if (misreasoningPrefix == null) {
                throw new IllegalStateException("Decision tree with hypotheses has no " + localizationCode
                        + " 'misreasoning_prefix' metadata");
            }
            prefix = TemplatingUtils.interpret(misreasoningPrefix.toString(), situation, localizationCode, Map.of());
        } else {
            prefix = TemplatingUtils.interpret(DecisionTreeExplanationCollector.resolveCommonExplanationPrefixTemplate(tree, type, localizationCode),
                    situation, localizationCode, Map.of());
        }
        var explanation = new Explanation(type,
                prefix + String.join(" " + DecisionTreeExplanationCollector.getMessage("explanation.besides", lang) + " ", explanations));
        explanation.setCurrentKnowledgeName(firstStep.getNode().getMetadata().getString("skill"));
        return annotateTerms(explanation, appDomain, lang);
    }

    private static @NotNull String requireSkill(@NotNull DecisionTreeTraceElement<?, ?> step) {
        var skill = step.getNode().getMetadata().getString("skill");
        if (skill == null || skill.isBlank()) {
            throw new IllegalStateException("Hypothesis branch concluded by " + step.getNode().getDescription()
                    + " has no 'skill' metadata");
        }
        return skill;
    }

    private static @NotNull ViolationData makeViolation(@NotNull String knowledgeName) {
        var violation = new ViolationData();
        violation.setKnowledgeName(knowledgeName);
        violation.setViolationFacts(new ArrayList<>());
        return violation;
    }

    private static @NotNull Explanation annotateTerms(@NotNull Explanation explanation,
                                                      @NotNull DecisionTreeReasoningDomain domain,
                                                      @NotNull Language lang) {
        domain.getTermDictionary().ifPresent(dictionary -> DecisionTreeExplanationCollector.annotateTerms(
                explanation, new DomainTermAnnotationProcessor(dictionary, lang.toLocale())));
        return explanation;
    }

    private static boolean isHypothesisAggregation(@NotNull AggregationDecisionTreeTraceElement<?> aggregation) {
        return aggregation.getNode().getAggregationMethod() == AggregationMethod.HYP;
    }

    private static @NotNull List<DecisionTreeTrace> explainingHypothesisBranches(
            @NotNull AggregationDecisionTreeTraceElement<?> aggregation) {
        return aggregation.nestedTraces().stream()
                .filter(branch -> branch.getBranchResult() != BranchResult.NULL)
                .toList();
    }

    private static @NotNull ReasoningInquiry makeInquiry(@NotNull DecisionTree tree,
                                                         @NotNull LearningSituation situation,
                                                         boolean isAnswerCorrect,
                                                         @NotNull DecisionTreeReasoningDomain appDomain,
                                                         @NotNull Language lang) {
        var statement = isAnswerCorrect ? Explanation.empty(Explanation.Type.ERROR)
                : makeErrorStatement(tree, situation, appDomain, lang);
        return new ReasoningInquiry(interpretTreeMeta(tree, "clarification_prompt", situation, lang.toLocaleString()), statement);
    }

    private static @NotNull Explanation makeErrorStatement(@NotNull DecisionTree tree,
                                                           @NotNull LearningSituation situation,
                                                           @NotNull DecisionTreeReasoningDomain appDomain,
                                                           @NotNull Language lang) {
        return annotateTerms(new Explanation(Explanation.Type.ERROR,
                interpretTreeMeta(tree, "error_statement", situation, lang.toLocaleString())), appDomain, lang);
    }

    private static @NotNull String interpretTreeMeta(@NotNull DecisionTree tree,
                                                     @NotNull String key,
                                                     @NotNull LearningSituation situation,
                                                     @NotNull String localizationCode) {
        var template = tree.getMainBranch().getMetadata().get(localizationCode, key);
        if (template == null) {
            throw new IllegalStateException("Decision tree with hypotheses has no " + localizationCode
                    + " '" + key + "' metadata");
        }
        return TemplatingUtils.interpret(template.toString(), situation, localizationCode, Map.of());
    }

    @Override
    public DecisionTreeReasonerBackend.Output judge(Input questionData) {
        DomainModel situationModel = questionData.situationDomainModel;
        DecisionTree decisionTree = questionData.decisionTree;

        LearningSituation situation = new LearningSituation(
            situationModel,
            LearningSituation.collectDecisionTreeVariables(situationModel),
            questionData.solvingModel
        );

        if(situation.getDecisionTreeVariables().keySet().containsAll(
            decisionTree.getVariables().stream().map(TypedVariable::getVarName).collect(Collectors.toSet())
        )){
            return new Output(
                situation,
                true,
                DecisionTreeReasoner.solve(decisionTree, situation)
            );
        }

        return new Output(
            situation,
            false,
            null
        );
    }

    @Override
    public DecisionTreeReasonerBackend.Output solve(Input questionData) {
        return null;
    }

    public interface Interface extends DomainToBackendAdapter<Input, Output, DecisionTreeReasonerBackend> {

        DecisionTreeReasoningDomain getDomain();

        @Override
        default @NotNull Judgement interpretJudgeOutput(@NotNull QuestionData judgedQuestion, @NotNull Output backendOutput,
                                                       int submittedAnswerCount, @NotNull Language language) {
            if (!backendOutput.isReasoningDone) {
                return interpretJudgeNotPerformed(judgedQuestion, backendOutput.situation, language);
            }
            var trace = backendOutput.results;
            boolean hasHypotheses = false;
            for (var element : nestedTraceElements(trace)) {
                var metadata = element.getNode().getMetadata();
                if (Boolean.TRUE.equals(metadata.get("exception"))) {
                    QuestionMetadataData questionMetadata = judgedQuestion.getContent().getMetadata();
                    Integer metadataId = questionMetadata != null ? questionMetadata.getId() : null;
                    String message = "Reasoning failed for question (metadata id: %s): exception %s"
                            .formatted(metadataId, metadata.get("exceptionName"));
                    Object line = metadata.get("line");
                    if (line != null) {
                        message += " [line=" + line + "]";
                    }
                    throw new ReasoningException(message);
                }
                if (element instanceof AggregationDecisionTreeTraceElement<?> aggregation && isHypothesisAggregation(aggregation)) {
                    hasHypotheses = true;
                }
            }

            boolean isAnswerCorrect = isCorrectAnswer(trace);
            int stepsLeft = countStepsLeft(judgedQuestion, backendOutput, isAnswerCorrect, submittedAnswerCount);
            if (hasHypotheses) {
                var paths = collectHypothesisPaths(trace);
                if (!paths.isEmpty()) {
                    var situation = backendOutput.situation;
                    var reasonings = makeReasonings(paths, isAnswerCorrect, situation.getDomainModel(), getDomain(), language);
                    var inquiry = makeInquiry(trace.getResultingNode().getDecisionTree(), situation, isAnswerCorrect, getDomain(), language);
                    return new Judgement.Reasoned(reasonings, inquiry, stepsLeft,
                            isAnswerCorrect ? collectAcceptedState(judgedQuestion, backendOutput) : null);
                }
            }
            return makeVerdict(judgedQuestion, backendOutput, this, isAnswerCorrect, hasHypotheses, stepsLeft, language);
        }

        /**
         * Create an interpretation result for a situation, in which a reasoning could not be performed
         * (Currently only possible if not all input variables are present)
         * @param judgedQuestion a question which prompted the unfinished judge
         * @param preparedSituation a learning situation that was prepared for this question by {@link #prepareBackendInfoForJudge} 
         */
        Judgement interpretJudgeNotPerformed(
            QuestionData judgedQuestion,
            LearningSituation preparedSituation,
            Language language
        );

        /** Сколько шагов решения осталось после ответа. */
        int countStepsLeft(@NotNull QuestionData judgedQuestion, @NotNull Output backendOutput,
                           boolean isAnswerCorrect, int submittedAnswerCount);

        /** Снимок решения после верного шага. Домен может достроить трассу после сбора объяснений. */
        default @Nullable List<BackendFactData> collectAcceptedState(@NotNull QuestionData judgedQuestion,
                                                                    @NotNull Output backendOutput) {
            return null;
        }

        @Override
        default QuestionContentData updateQuestionAfterSolve(
            QuestionContentData question,
            Output backendOutput
        ) {
            return question;
        }
    }
}
