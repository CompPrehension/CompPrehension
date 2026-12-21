package org.vstu.compprehension.businesslogic.domains;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.storage.SerializableQuestion;
import org.vstu.compprehension.data.question.CountedKnowledgeData;
import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.AnswerObjectData;
import org.vstu.compprehension.data.question.FeedbackData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.data.question.InteractionReasoningData;
import org.vstu.compprehension.data.question.QuestionInteractionData;
import org.vstu.compprehension.data.question.QuestionMetadataWithData;
import org.vstu.compprehension.data.question.ResponseData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.enums.InteractionType;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.services.LocalizationService;
import org.vstu.compprehension.services.RandomProvider;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

public final class DomainFixtures {

    private DomainFixtures() {
    }

    public static QuestionMetadataWithData bankRecord(String resource) {
        try (var stream = DomainFixtures.class.getClassLoader().getResourceAsStream(resource)) {
            var json = JsonParser.parseReader(new InputStreamReader(
                    Objects.requireNonNull(stream, resource), StandardCharsets.UTF_8)).getAsJsonObject();
            var data = json.remove("data");
            var metadata = new Gson().fromJson(json, QuestionMetadataWithData.class);
            metadata.setData(SerializableQuestion.deserializeFromString(data.toString()));
            return metadata;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static List<AnswerData> answers(List<AnswerObjectData> answers) {
        return answers.stream()
                .<AnswerData>map(a -> new AnswerData.Pair(a, a))
                .toList();
    }

    public static List<AnswerData> answers(AnswerObjectData... answers) {
        return answers(Arrays.asList(answers));
    }

    public static List<ResponseData> responses(AnswerObjectData... answers) {
        return Arrays.stream(answers)
                .map(a -> ResponseData.builder().answer(new AnswerData.Pair(a, a)).build())
                .toList();
    }

    public static ViolationData violation(String lawName) {
        var violation = new ViolationData();
        violation.setKnowledgeName(lawName);
        return violation;
    }

    public static QuestionInteractionData interaction(long id, List<AnswerObjectData> answers,
                                                      List<ViolationData> violations, int interactionsLeft) {
        var responses = answers.stream()
                .map(a -> ResponseData.builder()
                        .answer(new AnswerData.Pair(a, a))
                        .interactionHasViolations(!violations.isEmpty())
                        .build())
                .toList();
        return QuestionInteractionData.builder()
                .id(id)
                .interactionType(InteractionType.SEND_RESPONSE)
                .responses(new ArrayList<>(responses))
                .isCorrect(violations.isEmpty())
                .reasonings(List.of(new InteractionReasoningData(0, List.of(), true, violations.isEmpty(), null, violations, List.of())))
                .feedback(FeedbackData.builder().interactionsLeft(interactionsLeft).build())
                .build();
    }

    /** Вердикт, в котором ход мысли студента не установлен. */
    public static Judgement.Verdict verdict(Judgement judgement) {
        return assertInstanceOf(Judgement.Verdict.class, judgement);
    }

    /** Вердикт, в котором ответ объясняют рассуждения студента. */
    public static Judgement.Reasoned reasoned(Judgement judgement) {
        return assertInstanceOf(Judgement.Reasoned.class, judgement);
    }

    /** Единственное рассуждение, которым объясняется ответ. */
    public static Reasoning onlyReasoning(Judgement.Reasoned judgement) {
        if (judgement.reasonings().size() != 1) {
            throw new IllegalStateException("Ответ объясняют несколько рассуждений: " + judgement.reasonings());
        }
        return judgement.reasonings().getFirst();
    }

    /** Нарушения, которые засчитываются за ответ сразу, до уточнения рассуждения. */
    public static List<ViolationData> violations(Judgement judgement) {
        return countedKnowledge(judgement).getViolations();
    }

    /** Знания, которые засчитываются за ответ как применённые верно, до уточнения рассуждения. */
    public static List<String> appliedKnowledge(Judgement judgement) {
        return countedKnowledge(judgement).getAppliedKnowledge();
    }

    // Отбор вероятных рассуждений делает тренажёр, а не домен: здесь в счёт идут все рассуждения.
    private static CountedKnowledgeData countedKnowledge(Judgement judgement) {
        var reasonings = switch (judgement) {
            case Judgement.Verdict verdict -> List.of(new InteractionReasoningData(0, List.of(), true,
                    verdict.isAnswerCorrect(), null, verdict.violations(), verdict.appliedKnowledge()));
            case Judgement.Reasoned reasoned -> reasoned.reasonings().stream()
                    .map(reasoning -> new InteractionReasoningData(reasoning.id(), reasoning.assumptions(), true,
                            reasoning.isCorrect(), reasoning.reason(), reasoning.violations(), reasoning.appliedKnowledge()))
                    .toList();
        };
        return new CountedKnowledgeData(judgement.isAnswerCorrect(), reasonings, null, false);
    }

    public static QuestionData withCorrectSteps(QuestionData question, List<AnswerObjectData> given, int totalSteps) {
        var result = question;
        for (int step = 1; step <= given.size(); step++) {
            result = result.withInteraction(interaction(step, given.subList(0, step), List.of(), totalSteps - step));
        }
        return result;
    }

    public static final class BundleLocalizationService implements LocalizationService {
        private final List<String> bundles;

        public BundleLocalizationService(String... bundles) {
            this.bundles = List.of(bundles);
        }

        @Override
        public @NotNull String getMessage(@NotNull String messageId, @NotNull Locale locale) {
            for (String bundle : bundles) {
                try {
                    return ResourceBundle.getBundle(bundle, locale, ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES))
                            .getString(messageId);
                } catch (MissingResourceException ignored) {
                }
            }
            return messageId;
        }

        @Override
        public @NotNull String getMessage(@NotNull String messageId, @NotNull Language language) {
            return getMessage(messageId, Language.getLocale(language));
        }
    }

    public static final class SeededRandomProvider implements RandomProvider {
        private RandomGenerator random = new SplittableRandom(0);

        @Override
        public RandomGenerator getRandom() {
            return random;
        }

        @Override
        public void reset(int seed) {
            random = new SplittableRandom(seed);
        }
    }
}
