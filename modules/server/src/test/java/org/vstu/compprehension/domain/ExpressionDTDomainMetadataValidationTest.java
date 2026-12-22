package org.vstu.compprehension.domain;

import org.vstu.compprehension.enums.AttemptStatus;
import org.vstu.compprehension.data.exercise.ExerciseOptionsData;
import org.vstu.compprehension.data.exercise.reaction.AnswerReactionSettings;
import org.vstu.compprehension.data.exercise.ExerciseStageData;
import org.vstu.compprehension.data.exerciseattempt.AttemptExerciseData;
import org.vstu.compprehension.data.question.AnswerData;
import org.vstu.compprehension.data.question.QuestionMetadataData;
import org.vstu.compprehension.data.question.AnswerObjectData;
import org.vstu.compprehension.data.question.QuestionData;
import org.vstu.compprehension.businesslogic.*;

import org.vstu.compprehension.infrastructure.AbstractIntegrationTest;

import jakarta.transaction.Transactional;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.Assert;
import org.vstu.compprehension.mappers.Mapper;
import org.vstu.compprehension.services.QuestionDataService;
import org.vstu.compprehension.businesslogic.backend.DecisionTreeReasonerBackend;
import org.vstu.compprehension.businesslogic.domains.Judgement;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.domains.ProgrammingLanguageExpressionDTDomain;
import org.vstu.compprehension.businesslogic.domains.helpers.meaningtree.MeaningTreeRDFHelper;
import org.vstu.compprehension.businesslogic.domains.helpers.meaningtree.MeaningTreeUtils;
import org.vstu.compprehension.businesslogic.domains.helpers.meaningtree.QuestionDynamicDataAppender;
import org.vstu.compprehension.businesslogic.storage.QuestionBank;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.entities.ExerciseAttemptEntity;
import org.vstu.compprehension.entities.QuestionMetadataEntity;
import org.vstu.compprehension.entities.ExerciseEntity;
import org.vstu.compprehension.repositories.entity.ExerciseAttemptRepository;
import org.vstu.compprehension.repositories.entity.ExerciseRepository;
import org.vstu.compprehension.repositories.entity.QuestionMetadataRepository;
import org.vstu.compprehension.repositories.entity.UserRepository;
import org.vstu.meaningtree.SupportedLanguage;
import org.vstu.meaningtree.exceptions.MeaningTreeException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Disabled("Утилита сверки метаданных банка в БД с решателем.")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Transactional
public class ExpressionDTDomainMetadataValidationTest extends AbstractIntegrationTest {
    @Autowired
    private DomainFactory domainFactory;
    @Autowired
    private ExerciseAttemptRepository exerciseAttemptRepository;
    @Autowired
    private ExerciseRepository exerciseRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private QuestionMetadataRepository qMetaRepo;
    @Autowired
    private QuestionBank qBank;
    @Autowired
    private Mapper<QuestionMetadataEntity, QuestionMetadataData> questionMetadataMapper;
    
    private ExerciseAttemptEntity attempt;
    private ExerciseEntity exercise;
    private ProgrammingLanguageExpressionDTDomain domain;

    @BeforeAll
    public void tearUp() {
        domain = (ProgrammingLanguageExpressionDTDomain) domainFactory.getDomain(ProgrammingLanguageExpressionDTDomain.DOMAIN_ID);
        exercise = new ExerciseEntity();
        exercise.setDomainId(domain.getDomainId());
        exercise.setBackendId("DTReasoner");
        exercise.setTags("");
        exercise.setOptions(new ExerciseOptionsData(ExerciseOptionsData.ACCURACY_GRADING, null, true,
                true, true, true,
                true, 7, null, null, AnswerReactionSettings.DEFAULT));
        exercise.setName("test");
        exercise.setStages(Collections.singletonList(ExerciseStageData.builder().strategyId("StaticStrategy").build()));
        exercise.getStages().getFirst();
        exerciseRepository.save(exercise);
        attempt = new ExerciseAttemptEntity();
        attempt.setQuestions(List.of());
        attempt.setExercise(exercise);
        attempt.setExerciseSnapshot(new AttemptExerciseData(exercise.getDomainId(), exercise.getStages(), List.of(),
                exercise.getOptions().getGradingStrategyId(), AnswerReactionSettings.DEFAULT));
        attempt.setAttemptStatus(AttemptStatus.INCOMPLETE);
        attempt.setUser(userRepository.findAll().iterator().next());
        exerciseAttemptRepository.save(attempt);
    }

    @AfterAll
    public void tearDown() {
        exerciseAttemptRepository.delete(attempt);
        exerciseRepository.delete(exercise);
    }

    @Test
    public void verify() {
        int count = 0;
        for (QuestionMetadataEntity meta : qMetaRepo.findAll()) {
            try {
                boolean qOk = true;
                if (!meta.getDomainShortname().equals(domain.getDomainId())) {
                    continue;
                }
                QuestionData q = prepareQuestion(meta);
                SupportedLanguage lang = MeaningTreeUtils.detectLanguageFromTags(meta.getTagBits(), domain);
                String text;
                try {
                    text = MeaningTreeUtils.viewExpression(MeaningTreeRDFHelper.backendFactsToMeaningTree(q.getContent().getStatementFacts()), lang);
                } catch (MeaningTreeException e) {
                    text = meta.getName();
                }
                String qInfo = String.format("[Question metadata id %d, lang %s, text: %s]: ", meta.getId(), lang.toString(), text);
                System.err.println(qInfo.concat("Processing"));
                List<AnswerObjectData> ansObj = q.getContent().getAnswerObjects().stream()
                        .filter((AnswerObjectData obj) -> !obj.getDomainInfo().equals("end_token")).toList();
                List<List<AnswerObjectData>> combinations = generateAllCombinations(ansObj);
                HashSet<Skill> allSkills = new HashSet<>();
                HashSet<NegativeLaw> allLaws = new HashSet<>();

                HashSet<Skill> questionSkills = new HashSet<>(domain.skillsFromBitmask(q.getContent().getMetadata().getSkillBits()));
                for (Skill skill : new HashSet<>(questionSkills)) {
                    if (!skill.getBaseSkills().isEmpty()) {
                        questionSkills.remove(skill);
                        questionSkills.addAll(skill.getBaseSkills());
                    }
                }
                HashSet<NegativeLaw> questionLaws = new HashSet<>(domain.negativeLawFromBitmask(q.getContent().getMetadata().getViolationBits()).stream().filter(
                        (NegativeLaw nLaw) -> nLaw.getLawsImplied() != null && !nLaw.getLawsImplied().isEmpty()).toList());
                questionLaws.remove(domain.getNegativeLaw("error_base_student_error_early_finish"));
                boolean foundCorrectSolution = false;
                for (List<AnswerObjectData> ans : combinations) {
                    var result = solve(q, lang, ans);
                    if (result.stepsLeft() == 0) {
                        foundCorrectSolution = true;
                    }
                    for (String rawSkill : traceMetadata(q, lang, ans, "skill")) {
                        Skill skill = domain.getSkill(rawSkill);
                        if (skill == null) {
                            System.err.println(qInfo.concat("Unknown skill in domain " + rawSkill));
                            qOk = false;
                            continue;
                        }
                        if (skill.getBaseSkills().isEmpty()) {
                            allSkills.add(skill);
                        } else {
                            allSkills.addAll(skill.getBaseSkills());
                        }
                    }
                    for (String rawLaw : traceMetadata(q, lang, ans, "law")) {
                        NegativeLaw nLaw = domain.getNegativeLaw(rawLaw);
                        if (nLaw == null) {
                            System.err.println(qInfo.concat("Unknown law in domain " + rawLaw));
                            qOk = false;
                            continue;
                        }
                        allLaws.add(nLaw);
                    }
                }

                if (!foundCorrectSolution) {
                    System.err.println(qInfo.concat("Correct solution wasn't found for this question in all combinations of answer object"));
                    qOk = false;
                }

                HashSet<Skill> missingSkills = distinct(questionSkills, allSkills);
                HashSet<Skill> extraSkills = distinct(allSkills, questionSkills);
                HashSet<NegativeLaw> missingLaws = distinct(questionLaws, allLaws);
                HashSet<NegativeLaw> extraLaws = distinct(allLaws, questionLaws);

                if (!missingSkills.isEmpty() || !extraSkills.isEmpty() || !missingLaws.isEmpty() || !extraLaws.isEmpty()) {
                    qOk = false;
                }

                if (!missingSkills.isEmpty()) {
                    System.err.println(qInfo.concat("These skills are missing while solving: ").concat(
                            missingSkills.stream().map(Skill::getName).toList().toString()));
                }
                if (!extraSkills.isEmpty()) {
                    System.err.println(qInfo.concat("These skills are missing in question metadata: ").concat(
                            extraSkills.stream().map(Skill::getName).toList().toString()));
                }
                if (!missingLaws.isEmpty()) {
                    System.err.println(qInfo.concat("These negative laws are missing while solving: ").concat(
                            missingLaws.stream().map(Law::getName).toList().toString()));
                }
                if (!extraLaws.isEmpty()) {
                    System.err.println(qInfo.concat("These negative laws are missing in question metadata: ").concat(
                            extraLaws.stream().map(Law::getName).toList().toString()));
                }
                count += qOk ? 0 : 1;
            } catch (Exception e) {
                e.printStackTrace();
                count++;
            }
        }
        if (count > 0) {
            Assertions.fail("There are differences between question metadata and solving skills/laws in " + count + " questions");
        }
    }

    public static <T> HashSet<T> distinct(HashSet<T> a, HashSet<T> b) {
        HashSet<T> set = new HashSet<>(a);
        set.removeAll(b);
        return set;
    }

    public QuestionData prepareQuestion(QuestionMetadataEntity meta) {
        SupportedLanguage lang = MeaningTreeUtils.detectLanguageFromTags(meta.getTagBits(), domain);
        var q = meta.getQuestionData().getData().toQuestion(domain, questionMetadataMapper.map(meta));
        return QuestionData.of(
                QuestionDynamicDataAppender.appendQuestionData(q, qBank, lang, domain, Language.ENGLISH).getContent());
    }

    public Judgement solve(QuestionData q, SupportedLanguage language, List<AnswerObjectData> answerSequence) {

        // Check metadata
        Assert.isTrue(q.getContent().getMetadata() != null
                && q.getContent().getMetadata().getIntegralComplexity() >= 0
                && q.getContent().getMetadata().getIntegralComplexity() <= 1, String.format(
                "Invalid integral complexity %f, possibleErrors=%d, solutionLength=%d",
                q.getContent().getMetadata().getIntegralComplexity(),
                q.getContent().getMetadata().getDistinctErrorsCount(),
                q.getContent().getMetadata().getSolutionSteps()));

        return domain.judgeAnswer(q, responses(answerSequence), tags(language), Language.ENGLISH);
    }

    // Метаданные узлов, через которые прошло рассуждение по дереву: их сверяют с метаданными вопроса.
    private Set<String> traceMetadata(QuestionData q, SupportedLanguage language, List<AnswerObjectData> answerSequence,
                                      String key) {
        DecisionTreeReasonerBackend.Interface backendInterface = domain.getBackendInterface();
        var output = new DecisionTreeReasonerBackend().judge(
                backendInterface.prepareBackendInfoForJudge(q, responses(answerSequence), tags(language)));
        if (!output.isReasoningDone()) {
            return Set.of();
        }
        return DecisionTreeReasonerBackend.nestedTraceElements(output.results()).stream()
                .map(element -> element.getNode().getMetadata().get(key))
                .filter(Objects::nonNull)
                .flatMap(value -> Arrays.stream(value.toString().split(";")))
                .collect(Collectors.toSet());
    }

    private static List<AnswerData> responses(List<AnswerObjectData> answerSequence) {
        List<AnswerData> responses = new ArrayList<>();
        for (AnswerObjectData answerObject : answerSequence) {
            responses.add(new AnswerData.Pair(answerObject, answerObject));
        }
        return responses;
    }

    private List<org.vstu.compprehension.businesslogic.Tag> tags(SupportedLanguage language) {
        String outLangStr = language.toString().substring(0, 1).toUpperCase() + language.toString().substring(1);
        return List.of(domain.getTag(outLangStr));
    }

    // Метод для получения всех комбинаций
    public static <T> List<List<T>> generateAllCombinations(List<T> inputList) {
        List<List<T>> result = new ArrayList<>();
        for (int size = 1; size <= inputList.size(); size++) {
            generateCombinations(inputList, new ArrayList<>(), result, size);
        }
        return result;
    }

    // Рекурсивный метод для генерации комбинаций заданного размера
    private static <T> void generateCombinations(List<T> inputList, List<T> current, List<List<T>> result, int size) {
        if (current.size() == size) {
            generatePermutations(current, 0, result);
            return;
        }
        for (int i = 0; i < inputList.size(); i++) {
            List<T> remaining = new ArrayList<>(inputList.subList(i + 1, inputList.size()));
            current.add(inputList.get(i));
            generateCombinations(remaining, current, result, size);
            current.removeLast();
        }
    }

    // Метод для генерации всех перестановок текущей комбинации
    private static <T> void generatePermutations(List<T> list, int start, List<List<T>> result) {
        if (start == list.size() - 1) {
            result.add(new ArrayList<>(list));
            return;
        }
        for (int i = start; i < list.size(); i++) {
            swap(list, i, start);
            generatePermutations(list, start + 1, result);
            swap(list, i, start); // Возврат к исходному состоянию
        }
    }

    // Метод для обмена элементов в списке
    private static <T> void swap(List<T> list, int i, int j) {
        T temp = list.get(i);
        list.set(i, list.get(j));
        list.set(j, temp);
    }
}
