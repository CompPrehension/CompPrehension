package org.vstu.compprehension.businesslogic.domains.typeevaluation;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeDomainStructureContract;
import org.vstu.compprehension.businesslogic.domains.DecisionTreeReasoningDomain;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TypeEvaluationDTDomainStructureTest extends DecisionTreeDomainStructureContract {

    private static final Pattern CODE_TAG = Pattern.compile("</?code>");

    @Override
    protected @NotNull DecisionTreeReasoningDomain domain() {
        return TypeEvaluationDomainFixture.domain();
    }

    /** Угловые скобки в названиях операторов должны быть видны в HTML объяснения. */
    @Test
    void tagNamesAreEscapedHtml() {
        // Arrange.
        var solvingModel = domain().getDomainSolvingModels().getFirst();

        // Act.
        var unescaped = new ArrayList<String>();
        for (var tag : domain().getTags().keySet()) {
            for (var domainClass : solvingModel.getMergedTagDomain(tag.toLowerCase()).getClasses()) {
                for (var language : List.of("RU", "EN")) {
                    var name = domainClass.getMetadata().get(language, "localizedName");
                    if (name != null && CODE_TAG.matcher(name.toString()).replaceAll("").matches(".*[<>].*")) {
                        unescaped.add(tag + " " + domainClass.getName() + ": " + name);
                    }
                }
            }
        }

        // Assert.
        assertEquals(List.of(), unescaped);
    }
}
