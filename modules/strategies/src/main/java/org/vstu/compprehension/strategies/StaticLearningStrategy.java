package org.vstu.compprehension.strategies;

import lombok.extern.log4j.Log4j2;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.vstu.compprehension.businesslogic.QuestionRequest;
import org.vstu.compprehension.businesslogic.domains.Domain;
import org.vstu.compprehension.businesslogic.domains.DomainFactory;
import org.vstu.compprehension.businesslogic.strategies.StrategyOptions;
import org.vstu.compprehension.businesslogic.strategies.LearningStrategyBase;
import org.vstu.compprehension.data.exerciseattempt.AttemptStageData;
import org.vstu.compprehension.enums.Language;


@Log4j2
public class StaticLearningStrategy extends LearningStrategyBase {

    private final DomainFactory domainFactory;
    private final StrategyOptions options;

    @Autowired
    public StaticLearningStrategy(DomainFactory domainFactory) {
        this.domainFactory = domainFactory;
        this.options = StrategyOptions.builder()
                .visibleToUser(true)
                .build();
    }

    @NotNull
    @Override
    public String getStrategyId() {
        return "StaticStrategy";
    }

    @NotNull
    @Override
    public String getDisplayName(Language language) {
        if (language == Language.RUSSIAN) {
            return "Статическая стратегия";
        }
        return "Static strategy";
    }

    @Nullable
    @Override
    public String getDescription(Language language) {
        if (language == Language.RUSSIAN) {
            return "Статическая стратегия задаёт на этапе все запланированные на него вопросы";
        }
        return "Static strategy asks all questions planned for the stage";
    }

    @NotNull
    @Override
    public StrategyOptions getOptions() {
        return options;
    }

    @Override
    public @NotNull QuestionRequest generateQuestionRequest(@NotNull AttemptStageData stage) {
        Domain domain = domainFactory.getDomain(stage.getAttempt().exercise().domainId());

        QuestionRequest qr = initQuestionRequest(stage, domain);

//        Random random = domain.getRandomProvider().getRandom();
//
//        //  * (0.8 .. 1.2)
//        float changeCoeff = 0.8f + 0.4f * random.nextFloat();
//        float complexity = qr.getComplexity() * changeCoeff;
//        qr.setComplexity(complexity);

        return adjustQuestionRequest(qr, stage);
    }
}
