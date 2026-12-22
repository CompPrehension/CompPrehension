package org.vstu.compprehension.frontend;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.enums.Language;
import org.vstu.compprehension.frontend.dto.DomainDto;
import org.vstu.compprehension.frontend.dto.StrategyDto;

import java.util.List;
import java.util.Set;

public interface ReferenceTableFrontendService {
    List<StrategyDto> getStrategies(Language language);

    @NotNull List<StrategyDto> getGradingStrategies(@NotNull Language language);

    Set<String> getBackendIds();

    List<DomainDto> getDomains(Language language);

    @Nullable String findQuestionStyle(@NotNull String domainId);
}
