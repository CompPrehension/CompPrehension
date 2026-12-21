package org.vstu.compprehension.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import lombok.val;
import org.jetbrains.annotations.NotNull;
import org.vstu.compprehension.businesslogic.strategies.StrategyDecision;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.BackendFactData;
import org.vstu.compprehension.data.question.GeneratedQuestionData;
import org.vstu.compprehension.data.question.NewSupplementaryStepData;
import org.vstu.compprehension.data.question.QuestionContentData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.businesslogic.SupplementaryResponse;
import org.vstu.compprehension.businesslogic.SupplementaryStepContext;
import org.vstu.compprehension.data.question.SupplementaryStepData;
import org.vstu.compprehension.data.question.ViolationData;
import org.vstu.compprehension.frontend.dto.SupplementaryFeedbackDto;
import org.vstu.compprehension.frontend.dto.SupplementaryQuestionDto;
import org.vstu.compprehension.businesslogic.QuestionRequest;
import org.vstu.compprehension.businesslogic.domains.Domain;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.storage.QuestionBank;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategy;
import org.vstu.compprehension.businesslogic.strategies.AbstractStrategyFactory;
import org.vstu.compprehension.data.question.NewInteractionData;
import org.vstu.compprehension.data.question.QuestionRequestLogData;
import org.vstu.compprehension.data.question.QuestionInteractionData;
import org.vstu.compprehension.data.question.SubmittedAnswerData;
import org.vstu.compprehension.enums.AttemptStatus;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.enums.QuestionType;
import org.vstu.compprehension.repositories.data.InteractionDataRepository;
import org.vstu.compprehension.repositories.data.QuestionDataRepository;
import org.vstu.compprehension.repositories.data.SupplementaryStepDataRepository;
import org.vstu.compprehension.frontend.mappers.SupplementaryQuestionDtoMapper;
import org.vstu.compprehension.mappers.Mapper;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;

@Log4j2
@Service
@RequiredArgsConstructor
class QuestionDataServiceImpl implements QuestionDataService {
    private final AbstractStrategyFactory strategyFactory;
    private final SupplementaryStepDataRepository supplementaryStepDataRepository;
    private final QuestionDataRepository questionDataRepository;
    private final InteractionDataRepository interactionDataRepository;
    private final ExerciseAttemptDataService exerciseAttemptService;
    private final AttemptStageService attemptStageService;
    private final DomainFactory domainFactory;
    private final QuestionBank questionStorage;
    private final Mapper<QuestionRequest, QuestionRequestLogData> questionRequestLogMapper;
    private final @NotNull QuestionPresentationService presentation;
    private final SupplementaryQuestionDtoMapper supplementaryQuestionDtoMapper;


    @Transactional
    public QuestionData generateQuestion(long exerciseAttemptId) {
        return generateQuestion(attemptStageService.findCurrentStage(exerciseAttemptId));
    }

    @Override
    public int @NotNull [] getPlannedQuestionStageIndexes(long exerciseAttemptId) {
        var stages = exerciseAttemptService.getAttemptWithQuestions(exerciseAttemptId).exercise().stages();
        return IntStream.range(0, stages.size())
                .flatMap(index -> IntStream.range(0, stages.get(index).getNumberOfQuestions()).map(_ -> index))
                .toArray();
    }

    @Override
    @Transactional
    public @NotNull QuestionData generateQuestionForStage(long exerciseAttemptId, int stageIndex) {
        var attempt = exerciseAttemptService.getAttemptWithQuestions(exerciseAttemptId);
        return generateQuestion(new AttemptStageData(attempt, stageIndex));
    }

    private @NotNull QuestionData generateQuestion(@NotNull AttemptStageData stage) {
        long exerciseAttemptId = stage.getAttempt().id();
        // Банк может сохранить заявку в отдельной транзакции, которой нужен доступ к строке попытки по FK.
        var context = exerciseAttemptService.getGenerationContext(exerciseAttemptId);
        if (context.status() != AttemptStatus.INCOMPLETE) {
            throw new IllegalStateException("Cannot generate a question in a completed attempt");
        }
        Domain domain = domainFactory.getDomain(context.domainId());
        AbstractStrategy strategy = strategyFactory.getStrategy(stage.getStage().getStrategyId());

        QuestionRequest qr = strategy.generateQuestionRequest(stage);
        qr = domain.ensureQuestionRequestValid(qr);

        GeneratedQuestionData generated = domain.makeQuestion(qr, context.exerciseOptions(), context.userLanguage());

        return questionDataRepository.save(QuestionData.of(generated.getContent()), questionRequestLogMapper.map(qr),
                exerciseAttemptId, stage.getIndex());
    }

    public QuestionData generateQuestion(int questionMetadataId, Language lang) {
        var rawQuestion = questionStorage.loadQuestion(questionMetadataId);
        if (rawQuestion == null) {
            throw new RuntimeException("Metadata with id " + questionMetadataId + " not found");
        }
        var domain = domainFactory.getDomain(rawQuestion.getDomainShortname());
        var tags = domain.getAllTags().stream()
                .filter(t -> rawQuestion.getTagBits() != null && (rawQuestion.getTagBits() & t.getBitmask()) != 0)
                .toList();
        var generated = domain.makeQuestion(rawQuestion, tags, lang);
        return saveQuestion(QuestionData.of(generated.getContent()), null, null);
    }

    @Transactional
    public @NotNull SupplementaryQuestionDto generateSupplementaryQuestion(long sourceQuestionId, @NotNull ViolationData violation, Language lang) {
        lockQuestionForWriting(sourceQuestionId);
        val sourceQuestion = questionDataRepository.findById(sourceQuestionId);
        val domain = domainFactory.getDomain(sourceQuestion.getContent().getDomainId());
        val interactions = sourceQuestion.getInteractions();
        val latestStep = interactions.isEmpty() ? null
                : supplementaryStepDataRepository.findLatestStepOfInteraction(interactions.getLast().getId());
        val responseGen = domain.makeSupplementaryQuestion(sourceQuestion, latestStep, violation, lang);

        return switch (responseGen.getResponse()) {
            case SupplementaryResponse.Question(var question) -> {
                val supplementary = saveQuestion(
                        QuestionData.of(question.getContent()),
                        null,
                        exerciseAttemptService.findAttemptIdOfQuestion(sourceQuestionId).orElse(null));
                createStep(responseGen.getNewStep(), supplementary.getId());
                var content = supplementary.getContent();
                boolean hasAnswers = content.getAnswerObjects().stream()
                        .anyMatch(answer -> content.getQuestionType() != QuestionType.MATCHING || !answer.isRightCol());
                if (!hasAnswers) {
                    var message = domain.getQuestionText(content).replaceAll("<[^>]*>", "");
                    yield supplementaryQuestionDtoMapper.map(message);
                }
                yield supplementaryQuestionDtoMapper.map(presentation.prepareQuestion(supplementary, lang));
            }
            case SupplementaryResponse.Feedback(var feedback) -> {
                createStep(responseGen.getNewStep(), null);
                yield supplementaryQuestionDtoMapper.map(feedback);
            }
        };
    }

    @Transactional
    public SupplementaryFeedbackDto judgeSupplementaryQuestion(long supplementaryQuestionId, List<? extends AnswerData> responses, Language language) {
        lockQuestionForWriting(supplementaryQuestionId);
        val step = supplementaryStepDataRepository.findBySupplementaryQuestionId(supplementaryQuestionId);
        if (step == null) {
            throw new IllegalArgumentException(
                    "Question with id " + supplementaryQuestionId + " isn't supplementary");
        }

        // Наводящий вопрос судится по фактам основного, поэтому сам он не поднимается.
        val mainQuestion = questionDataRepository.findById(step.getMainQuestionId());
        val stepContext = new SupplementaryStepContext(step, findInteraction(mainQuestion, step));

        Domain domain = domainFactory.getDomain(mainQuestion.getContent().getDomainId());
        val feedbackGen = domain.judgeSupplementaryQuestion(mainQuestion, stepContext, responses, language);
        createStep(feedbackGen.getNewStep(), null);
        return feedbackGen.getFeedback();
    }

    private void createStep(@Nullable NewSupplementaryStepData step, @Nullable Long supplementaryQuestionId) {
        if (step != null) {
            supplementaryStepDataRepository.create(step, supplementaryQuestionId);
        }
    }

    private static @NotNull QuestionInteractionData findInteraction(@NotNull QuestionData question,
                                                                    @NotNull SupplementaryStepData step) {
        return question.getInteractions().stream()
                .filter(i -> Objects.equals(i.getId(), step.getMainQuestionInteractionId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Interaction " + step.getMainQuestionInteractionId()
                        + " is not among interactions of question " + question.getId()));
    }

    public QuestionType getQuestionType(long questionId) {
        return questionDataRepository.getQuestionType(questionId);
    }

    public List<AnswerData> resolveAnswers(long questionId, List<SubmittedAnswerData> answers) {
        return interactionDataRepository.resolveAnswers(questionId, answers);
    }

    /** Записать взаимодействие студента с вопросом. */
    public @NotNull QuestionInteractionData recordInteraction(@NotNull NewInteractionData interaction) {
        return interactionDataRepository.record(interaction);
    }

    public void answerClarification(long interactionId, @Nullable Integer chosenReasoning) {
        interactionDataRepository.answerClarification(interactionId, chosenReasoning);
    }

    public void updateStateFacts(long questionId, @Nullable List<BackendFactData> stateFacts) {
        questionDataRepository.updateStateFacts(questionId, stateFacts);
    }

    /** Выставить оценку за уже записанное взаимодействие. */
    public void gradeInteraction(long interactionId, @NotNull StrategyDecision decision) {
        interactionDataRepository.grade(interactionId, decision);
    }

    public QuestionData getQuestion(Long questionId) {
        return questionDataRepository.findById(questionId);
    }

    private void lockQuestionForWriting(long questionId) {
        if (!questionDataRepository.lockQuestionAndCheckWritable(questionId)) {
            throw new IllegalStateException("Cannot change a question in a completed attempt");
        }
    }

    /** Имя домена вопроса — скалярным запросом, без подъёма всего вопроса. */
    private @NotNull String getDomainId(long questionId) {
        return questionDataRepository.getDomainId(questionId);
    }

    @Transactional
    public @NotNull QuestionData getQuestionForClarification(long questionId) {
        boolean writable = questionDataRepository.lockQuestionAndCheckWritable(questionId);
        var question = getQuestion(questionId);
        // Если уточнение уже обработано, клиент может повторить тот же выбор после потери ответа.
        if (!writable && question.findInteractionAwaitingClarification().isPresent()) {
            throw new IllegalStateException("Cannot answer a clarification in a completed attempt");
        }
        return question;
    }

    @Transactional
    public QuestionData getSolvedQuestion(Long questionId) {
        lockQuestionForWriting(questionId);
        val question = getQuestion(questionId);
        if (question.findInteractionAwaitingClarification().isPresent()) {
            throw new IllegalStateException("Answer the pending clarification before continuing the question");
        }
        val content = question.getContent();
        var domain = domainFactory.getDomain(content.getDomainId());
        if (!domain.requiresSolving()) {
            return question;
        }

        QuestionContentData solved = domain.solveQuestion(content, domain.resolveTags(content.getTags()));

        // Решение дописывает в вопрос факты, и их нужно сохранить явно
        return saveQuestion(question.withContent(solved), null, null);
    }

    /**
     * Id пользователя, которому принадлежит попытка, породившая вопрос.
     */
    public Optional<Long> findQuestionOwnerUserId(Long questionId) {
        return questionDataRepository.findOwnerUserId(questionId);
    }

    public @NotNull QuestionData saveQuestion(@NotNull QuestionData question,
                                              @Nullable QuestionRequestLogData questionRequestLog,
                                              @Nullable Long exerciseAttemptId) {
        return questionDataRepository.save(question, questionRequestLog, exerciseAttemptId, null);
    }
}
