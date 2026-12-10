package org.vstu.compprehension.businesslogic.backend;

import its.model.DomainSolvingModel;
import its.model.TypedVariable;
import its.model.definition.DomainModel;
import its.model.nodes.BranchResult;
import its.model.nodes.DecisionTree;
import its.reasoner.LearningSituation;
import its.reasoner.ReasoningException;
import its.reasoner.nodes.DecisionTreeReasoner;
import its.reasoner.nodes.DecisionTreeTrace;
import its.reasoner.nodes.DecisionTreeTraceElement;
import lombok.extern.log4j.Log4j2;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.vstu.compprehension.businesslogic.DomainToBackendAdapter;
import org.vstu.compprehension.businesslogic.Explanation;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeReasoningDomain;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.QuestionMetadataData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.vstu.compprehension.businesslogic.domains.Domain.InterpretSentenceResult;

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

    private static @NotNull List<DecisionTreeTraceElement<?, ?>> collectNestedTraceElements(@NotNull DecisionTreeTrace trace) {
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
        default InterpretSentenceResult interpretJudgeOutput(
            QuestionData judgedQuestion,
            Output backendOutput,
            Language language
        ) {
            if (!backendOutput.isReasoningDone) {
                return interpretJudgeNotPerformed(judgedQuestion, backendOutput.situation, language);
            }
            List<DecisionTreeTraceElement<?, ?>> traceElements = collectNestedTraceElements(backendOutput.results);

            DecisionTreeInterpretSentenceResult result = new DecisionTreeInterpretSentenceResult();
            result.isAnswerCorrect = isCorrectAnswer(backendOutput.results);
            result.decisionTreeTrace = backendOutput.results;
            for (DecisionTreeTraceElement<?, ?> res : traceElements) {
                var metadata = res.getNode().getMetadata();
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
                String skills = metadata.getString("skill");
                if (skills != null) {
                    Collections.addAll(result.domainSkills, skills.split(";"));
                }
                String laws = metadata.getString("law");
                if (laws != null) {
                    Collections.addAll(result.domainNegativeLaws, laws.split(";"));
                }
            }

            updateJudgeInterpretationResult(result, backendOutput);

            result.explanation = DecisionTreeExplanationCollector.collect(
                    Explanation.Type.ERROR,
                    backendOutput.results,
                    backendOutput.situation.getDomainModel(),
                    getDomain().getTermDictionary().orElse(null),
                    language
            );
            if (!result.isAnswerCorrect) {
                List<ViolationData> mistakes = result.explanation.getDomainLawNames()
                        .stream().map(errorName -> {
                            ViolationData violation = new ViolationData();
                            violation.setLawName(errorName);
                            violation.setViolationFacts(new ArrayList<>());
                            return violation;
                        })
                        .collect(Collectors.toList());
                result.violations = mistakes;
                if (mistakes.isEmpty()) {
                    throw new ReasoningException("Rejected answer has no diagnosed violation for question "
                            + judgedQuestion.getContent().getQuestionName());
                }
            } else {
                result.violations = List.of();
            }
            result.correctlyAppliedLaws = new ArrayList<>();
            return result;
        }

        /**
         * Create an interpretation result for a situation, in which a reasoning could not be performed
         * (Currently only possible if not all input variables are present)
         * @param judgedQuestion a question which prompted the unfinished judge
         * @param preparedSituation a learning situation that was prepared for this question by {@link #prepareBackendInfoForJudge} 
         */
        InterpretSentenceResult interpretJudgeNotPerformed(
            QuestionData judgedQuestion,
            LearningSituation preparedSituation,
            Language language
        );

        /**
         * Update a {@link #judge} interpretation result with domain-specific logic
         * Mainly used on {@link InterpretSentenceResult#IterationsLeft}
         * @param interpretationResult the updated result
         * @param backendOutput the output from the backend's {@link #judge} method
         */
        void updateJudgeInterpretationResult(
            InterpretSentenceResult interpretationResult,
            Output backendOutput
        );

        @Override
        default QuestionContentData updateQuestionAfterSolve(
            QuestionContentData question,
            Output backendOutput
        ) {
            return question;
        }
    }
}
