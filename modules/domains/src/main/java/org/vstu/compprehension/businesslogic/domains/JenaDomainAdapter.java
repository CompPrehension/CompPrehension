package org.vstu.compprehension.businesslogic.domains;

import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.DomainToBackendAdapter;
import org.vstu.compprehension.businesslogic.Tag;
import org.vstu.compprehension.businesslogic.backend.Fact;
import org.vstu.compprehension.businesslogic.backend.FactBackend;
import org.vstu.compprehension.businesslogic.backend.JenaBackend;
import org.vstu.compprehension.businesslogic.backend.ReasoningOptions;
import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.enums.Language;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Адаптер домена для решения вопросов и проверки ответов через Jena. */
final class JenaDomainAdapter implements DomainToBackendAdapter<FactBackend.Input, Collection<Fact>, JenaBackend> {
    private final @NotNull JenaReasoningDomain domain;

    JenaDomainAdapter(@NotNull JenaReasoningDomain domain) {
        this.domain = domain;
    }

    @Override
    public @NotNull FactBackend.Input prepareBackendInfoForJudge(@NotNull QuestionData question,
                                                                @NotNull List<? extends AnswerData> responses,
                                                                @NotNull List<Tag> tags) {
        var content = question.getContent();
        return new FactBackend.Input(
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
    public @NotNull Judgement interpretJudgeOutput(@NotNull QuestionData judgedQuestion,
                                                  @NotNull Collection<Fact> backendOutput,
                                                  int submittedAnswerCount,
                                                  @NotNull Language language) {
        return domain.interpretViolations(backendOutput, language);
    }

    @Override
    public @NotNull FactBackend.Input prepareBackendInfoForSolve(@NotNull QuestionContentData question,
                                                                @NotNull List<Tag> tags) {
        return new FactBackend.Input(
                domain.getQuestionLaws(question.getQuestionDomainType(), tags),
                domain.getQuestionStatementFactsWithSchema(question),
                new ReasoningOptions(
                        false,
                        domain.getSolutionVerbs(question.getQuestionDomainType(), question.getStatementFacts()),
                        domain.getQuestionUniqueTemplateName(question)
                )
        );
    }

    @Override
    public @NotNull QuestionContentData updateQuestionAfterSolve(@NotNull QuestionContentData question,
                                                               @NotNull Collection<Fact> solution) {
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
