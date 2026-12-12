package org.vstu.compprehension.businesslogic.domains;

import java.util.Collection;
import org.vstu.compprehension.businesslogic.DomainKnowledge;
import io.brookite.termannotations.DomainTermDictionary;
import its.model.DomainSolvingModel;
import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.businesslogic.Tag;
import org.vstu.compprehension.businesslogic.backend.DecisionTreeReasonerBackend;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.services.RandomProvider;

import java.util.List;
import java.util.Optional;

public abstract class DecisionTreeReasoningDomain extends DomainBase {

    private static final DecisionTreeReasonerBackend BACKEND = new DecisionTreeReasonerBackend();

    @Override
    public @NotNull Collection<? extends DomainKnowledge> getKnowledge() {
        return getAllSkills();
    }

    protected DecisionTreeReasoningDomain(String domainId, RandomProvider randomProvider, DomainStructure structure) {
        super(domainId, randomProvider, structure);
    }

    public abstract List<DomainSolvingModel> getDomainSolvingModels();

    public abstract DecisionTreeReasonerBackend.Interface getBackendInterface();

    @NotNull
    public String getBackendId() {
        return DecisionTreeReasonerBackend.BACKEND_ID;
    }

    @Override
    public boolean requiresSolving() {
        return false;
    }

    public QuestionContentData solveQuestion(QuestionContentData question, List<Tag> tags) {
        // Дерево решений считает всё при оценке ответа, отдельного решения вопроса нет
        return question;
    }

    @Override
    public @NotNull Judgement judgeAnswer(@NotNull QuestionData question, @NotNull List<? extends AnswerData> responses,
                                          @NotNull List<Tag> tags, @NotNull Language language) {
        var backendInterface = getBackendInterface();
        var output = BACKEND.judge(backendInterface.prepareBackendInfoForJudge(question, responses, tags));
        return backendInterface.interpretJudgeOutput(question, output, responses.size(), language);
    }

    public Optional<DomainTermDictionary> getTermDictionary() {
        return Optional.empty();
    }
}
