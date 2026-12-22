package org.vstu.compprehension.businesslogic.backend;

import tpg.model.DomainSolvingModel;
import tpg.model.TypedVariable;
import tpg.model.definition.DomainModel;
import tpg.model.nodes.BranchResult;
import tpg.model.nodes.DecisionTree;
import tpg.reasoner.LearningSituation;
import tpg.reasoner.ReasoningException;
import tpg.reasoner.nodes.AggregationDecisionTreeTraceElement;
import tpg.reasoner.nodes.DecisionTreeReasoner;
import tpg.reasoner.nodes.DecisionTreeTrace;
import tpg.reasoner.nodes.DecisionTreeTraceElement;
import lombok.extern.log4j.Log4j2;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.businesslogic.DomainToBackendAdapter;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeReasoningDomain;
import org.vstu.compprehension.businesslogic.domains.Judgement;
import org.vstu.compprehension.data.question.BackendFactData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.QuestionMetadataData;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A reasoning backend that works with decision-tree based reasoning;<br>
 * Uses {@link DomainModel} objects to encode data, and {@link DecisionTree}s to encode reasoning processes.<br>
 * Domains aiming to support this backend should have a corresponding {@link Interface}
 * @see tpg.model.DomainSolvingModel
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
     * @param root tree whose parameters describe the original question
     */
    public record Output(
        LearningSituation situation,
        boolean isReasoningDone,
        DecisionTreeTrace results,
        @NotNull DecisionTree root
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

    public static @NotNull List<List<DecisionTreeTraceElement<?, ?>>> collectHypothesisPaths(@NotNull DecisionTreeTrace trace) {
        return DecisionTreeReasoningCollector.collectHypothesisPaths(trace);
    }

    public static boolean isAssumption(@NotNull DecisionTreeTraceElement<?, ?> step) {
        return DecisionTreeReasoningCollector.isAssumption(step);
    }

    /** Вердикт по всей трассе, ход мысли в которой не установлен. */
    private static @NotNull Judgement.Verdict makeVerdict(@NotNull QuestionData question, @NotNull Output output,
                                                          @NotNull Interface adapter, boolean isAnswerCorrect,
                                                          boolean hasHypotheses, int stepsLeft, @NotNull Language lang) {
        var trace = output.results();
        var domain = adapter.getDomain();
        var type = isAnswerCorrect ? Explanation.Type.HINT : Explanation.Type.ERROR;
        var explanation = DecisionTreeExplanationCollector.collect(type, trace, output.root(), output.situation(),
                domain.getTermDictionary().orElse(null), lang);
        var appliedKnowledge = LeafEngagedSkillsExtractor.extract(trace).getCorrectlyApplied().stream().sorted().toList();
        if (isAnswerCorrect) {
            return new Judgement.Verdict(true, explanation, List.of(), appliedKnowledge, stepsLeft,
                    adapter.collectAcceptedState(question, output));
        }
        var violations = explanation.getKnowledgeNames().stream().map(DecisionTreeReasoningCollector::makeViolation).toList();
        if (violations.isEmpty()) {
            throw new ReasoningException("Rejected answer has no diagnosed violation for question "
                    + question.getContent().getQuestionName());
        }
        if (hasHypotheses) {
            // Запасные выводы объясняют правильное решение. Если ни одно рассуждение не привело к ответу,
            // студент видит только сообщение об ошибке, а нарушенные навыки учитываются.
            var statement = DecisionTreeReasoningCollector.makeErrorStatement(
                    output.root(), output.situation(), domain, lang);
            if (violations.size() == 1) {
                statement.setCurrentKnowledgeName(violations.getFirst().getKnowledgeName());
            }
            explanation = statement;
        }
        return new Judgement.Verdict(false, explanation, violations, appliedKnowledge, stepsLeft);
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
                DecisionTreeReasoner.solve(decisionTree, situation),
                decisionTree
            );
        }

        return new Output(
            situation,
            false,
            null,
            decisionTree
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
                if (element instanceof AggregationDecisionTreeTraceElement<?> aggregation
                        && DecisionTreeReasoningCollector.isHypothesisAggregation(aggregation)) {
                    hasHypotheses = true;
                }
            }

            boolean isAnswerCorrect = isCorrectAnswer(trace);
            int stepsLeft = countStepsLeft(judgedQuestion, backendOutput, isAnswerCorrect, submittedAnswerCount);
            if (hasHypotheses) {
                var collector = new DecisionTreeReasoningCollector(backendOutput, getDomain(), language);
                var reasonings = collector.collect();
                if (!reasonings.isEmpty()) {
                    var inquiry = collector.makeInquiry();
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
