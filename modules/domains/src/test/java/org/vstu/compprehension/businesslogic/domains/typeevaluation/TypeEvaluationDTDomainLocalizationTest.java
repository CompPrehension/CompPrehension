package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeDomainLocalizationContract;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeReasoningDomain;
import tpg.model.nodes.BranchResult;
import tpg.model.nodes.BranchResultNode;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class TypeEvaluationDTDomainLocalizationTest extends DecisionTreeDomainLocalizationContract {

    @Override
    protected @NotNull DecisionTreeReasoningDomain domain() {
        return TypeEvaluationDomainFixture.domain();
    }

    @Override
    protected @NotNull List<String> messageBundles() {
        return TypeEvaluationDomainFixture.BUNDLES;
    }

    /** Для каждого заблуждения можно предложить студенту причину на обоих языках. */
    @Test
    void misconceptionsHaveLocalizedReasons() {
        // Arrange.
        var misconceptions = decisionTreeElements().stream()
                .filter(element -> element instanceof BranchResultNode result && result.getValue() == BranchResult.ERROR)
                .map(element -> element.getMetadata())
                .filter(metadata -> metadata.getString("hypothesis") != null)
                .toList();

        // Act.
        var missing = misconceptions.stream()
                .flatMap(metadata -> LOCALES.stream()
                        .filter(locale -> !(metadata.get(locale, "reason") instanceof String reason) || reason.isBlank())
                        .map(locale -> locale + " " + metadata.getString("hypothesis")))
                .toList();

        // Assert.
        assertFalse(misconceptions.isEmpty());
        assertEquals(List.of(), missing);
    }
}
