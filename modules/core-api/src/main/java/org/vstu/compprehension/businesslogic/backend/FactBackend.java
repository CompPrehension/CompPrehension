package org.vstu.compprehension.businesslogic.backend;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.Law;
import org.vstu.compprehension.data.question.BackendFactData;

import java.util.Collection;
import java.util.List;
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
    ) {
        public Input(@NotNull List<Law> laws, @NotNull Collection<Fact> statement,
                     @NotNull ReasoningOptions reasoningOptions) {
            this(laws, statement, List.of(), List.of(), reasoningOptions);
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
}
