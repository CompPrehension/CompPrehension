package org.vstu.compprehension.businesslogic.domains;

import org.vstu.compprehension.businesslogic.DomainKnowledge;
import com.google.gson.GsonBuilder;
import com.google.gson.typeadapters.RuntimeTypeAdapterFactory;
import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.Law;
import org.vstu.compprehension.businesslogic.NegativeLaw;
import org.vstu.compprehension.businesslogic.PositiveLaw;
import org.vstu.compprehension.services.RandomProvider;
import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.AnswerObjectData;
import org.vstu.compprehension.data.questionoptions.MultiChoiceOptionsData;
import org.vstu.compprehension.enums.QuestionType;
import org.vstu.compprehension.services.ExerciseAttemptDataService;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.businesslogic.Tag;
import org.vstu.compprehension.businesslogic.backend.Fact;
import org.vstu.compprehension.businesslogic.backend.FactBackend;
import org.vstu.compprehension.businesslogic.backend.JenaBackend;
import org.vstu.compprehension.enums.Language;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

public abstract class JenaReasoningDomain extends DomainBase {

    // Ответ оценивается по отрицательным законам: нарушенные — допущенные ошибки, применённые — ошибки, которых студент
    // избежал.
    @Override
    public @NotNull Collection<? extends DomainKnowledge> getKnowledge() {
        return getNegativeLaws();
    }
    private final FactBackend.Interface<JenaBackend> backendInterface;

    protected JenaReasoningDomain(String domainId, RandomProvider randomProvider, DomainStructure structure) {
        super(domainId, randomProvider, structure);

        this.backendInterface = new FactBackend.Interface<>(this, this::interpretViolations);
    }

    protected static @NotNull AnswerData toCorrectAnswer(@NotNull QuestionContentData content,
                                                       @NotNull AnswerObjectData answer) {
        if (content.getQuestionType() != QuestionType.MULTI_CHOICE) {
            return new AnswerData.Pair(answer, answer);
        }
        return new AnswerData.Choice(answer, content.getOptions() instanceof MultiChoiceOptionsData options
                ? options.selectedValue()
                : MultiChoiceOptionsData.SWITCH_ON);
    }

    protected static List<Law> readLawsJson(InputStream inputStream) {
        Objects.requireNonNull(inputStream);
        var gson = new GsonBuilder()
                .setDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'")
                .registerTypeAdapterFactory(RuntimeTypeAdapterFactory
                        .of(Law.class, "positive")
                        .registerSubtype(PositiveLaw.class, "true")
                        .registerSubtype(NegativeLaw.class, "false"))
                .create();
        return Arrays.asList(gson.fromJson(new InputStreamReader(inputStream, StandardCharsets.UTF_8), Law[].class));
    }

    @NotNull
    public String getBackendId() {
        return JenaBackend.BackendId;
    }

    public QuestionContentData solveQuestion(QuestionContentData question, List<Tag> tags) {
        var backend = new JenaBackend();
        return backendInterface.updateQuestionAfterSolve(
                question,
                backend.solve(backendInterface.prepareBackendInfoForSolve(question, tags))
        );
    }

    @Override
    public @NotNull Judgement judgeAnswer(@NotNull QuestionData question, @NotNull List<? extends AnswerData> responses,
                                          @NotNull List<Tag> tags, @NotNull Language language) {
        var output = new JenaBackend().judge(backendInterface.prepareBackendInfoForJudge(question, responses, tags));
        return backendInterface.interpretJudgeOutput(question, output, responses.size(), language);
    }

    /** Вердикт по нарушениям, которые ризонер нашёл в ответе. */
    protected abstract @NotNull Judgement interpretViolations(@NotNull Collection<Fact> violations, @NotNull Language language);
}
