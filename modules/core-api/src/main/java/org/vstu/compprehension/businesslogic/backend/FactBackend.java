package org.vstu.compprehension.businesslogic.backend;

import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.BackendFactData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.businesslogic.DomainToBackendAdapter;
import org.vstu.compprehension.businesslogic.Law;
import org.vstu.compprehension.businesslogic.Tag;
import org.vstu.compprehension.businesslogic.domains.Domain;
import org.vstu.compprehension.businesslogic.domains.Judgement;
import org.vstu.compprehension.enums.FeedbackType;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

/**
 * Fact-based backend, a superclass for all basic reasoning backends that
 * use {@link Fact} triplets (subject-verb-object) to encode data
 * and {@link Law}s to encode reasoning rules
 *
 * This was previously the main Backend interface
 */
public abstract class FactBackend implements Backend<FactBackend.Input, Collection<Fact>> {

    public record Input(
        List<Law> laws,
        Collection<Fact> statement,
        Collection<Fact> correctAnswer,
        Collection<Fact> response,
        ReasoningOptions reasoningOptions
    ){
        Input(List<Law> laws, Collection<Fact> statement, ReasoningOptions reasoningOptions){
            this(laws, statement, new ArrayList<>(), new ArrayList<>(), reasoningOptions);
        }
    }

    @Override
    public Collection<Fact> judge(Input questionData) {
        return judge(
            questionData.laws,
            questionData.statement,
            questionData.correctAnswer,
            questionData.response,
            questionData.reasoningOptions
        );
    }

    @Override
    public Collection<Fact> solve(Input questionData) {
        return solve(
            questionData.laws,
            questionData.statement,
            questionData.reasoningOptions
        );
    }

    public abstract Collection<Fact> solve(List<Law> laws, List<BackendFactData> statement, ReasoningOptions reasoningOptions);

    public abstract Collection<Fact> solve(List<Law> laws, Collection<Fact> statement, ReasoningOptions reasoningOptions);


    /**
     * FIXME? Удалить? не используется
     * @see #judge(List, Collection, Collection, Collection, ReasoningOptions)
     */
    public abstract Collection<Fact> judge(
        List<Law> laws,
        List<BackendFactData> statement,
        List<BackendFactData> correctAnswer,
        List<BackendFactData> response,
        ReasoningOptions reasoningOptions
    );

    public abstract Collection<Fact> judge(
        List<Law> laws,
        Collection<Fact> statement,
        Collection<Fact> correctAnswer,
        Collection<Fact> response,
        ReasoningOptions reasoningOptions
    );

    /* helpers: fact conversion */

    public Fact convertFactEntity(BackendFactData factEntity) {
        return convertFact(new Fact(factEntity));
    }
    public Fact convertFact(Fact fact) {
        return fact;
    }
    public Collection<Fact> convertFactEntities(Collection<BackendFactData> factEntities) {
        return factEntities.stream().map(this::convertFactEntity).collect(Collectors.toList());
    }
    public Collection<Fact> convertFacts(Collection<Fact> facts) {
        return facts.stream().map(this::convertFact).collect(Collectors.toList());
    }


    public static class Interface<Back extends FactBackend> implements DomainToBackendAdapter<Input, Collection<Fact>, Back>
    {
        private final Domain domain;
        // Разбор нарушений — своё у каждого домена онтологии, общего для доменов контракта у него нет.
        private final BiFunction<Collection<Fact>, Language, Judgement> violationsInterpreter;

        public Interface(Domain domain, BiFunction<Collection<Fact>, Language, Judgement> violationsInterpreter) {
            this.domain = domain;
            this.violationsInterpreter = violationsInterpreter;
        }

        @Override
        public Input prepareBackendInfoForJudge(QuestionData question, List<? extends AnswerData> responses, List<Tag> tags) {
            var content = question.getContent();
            return new Input(
                new ArrayList<>(domain.getQuestionNegativeLaws(content.getQuestionDomainType(), tags)),
                domain.getQuestionStatementFactsWithSchema(content),
                Fact.entitiesToFacts(content.getSolutionFacts()),
                domain.responseToFacts(question, responses),
                new ReasoningOptions(
                    false,
                    domain.getViolationVerbs(content.getQuestionDomainType(), content.getStatementFacts()),
                    domain.getQuestionUniqueTemplateName(content)
                )
            );
        }

        @Override
        public Judgement interpretJudgeOutput(
            QuestionData judgedQuestion,
            Collection<Fact> backendOutput,
            int submittedAnswerCount,
            Language language
        ) {
            return violationsInterpreter.apply(backendOutput, language);
        }

        @Override
        public Input prepareBackendInfoForSolve(QuestionContentData question, List<Tag> tags) {
            return new Input(
                domain.getQuestionLaws(question.getQuestionDomainType(), tags),
                domain.getQuestionStatementFactsWithSchema(question),
                new ReasoningOptions(
                    false,
                    domain.getSolutionVerbs(question.getQuestionDomainType(), question.getStatementFacts()),
                    domain.getQuestionUniqueTemplateName(question)
                ));
        }

        @Override
        public QuestionContentData updateQuestionAfterSolve(QuestionContentData question, Collection<Fact> solution) {
            var storedSolution = question.getSolutionFacts();
            if (!storedSolution.isEmpty()) {
                // всё, что было помечено как решение ранее, остаётся
                solution.addAll(Fact.entitiesToFacts(storedSolution));
            }
            return question.toBuilder()
                .solutionFacts(Fact.factsToEntities(solution))
                .build();
        }
    }
}
