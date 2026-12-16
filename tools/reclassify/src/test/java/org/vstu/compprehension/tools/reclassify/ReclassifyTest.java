package org.vstu.compprehension.tools.reclassify;

import org.junit.jupiter.api.Test;
import org.vstu.compprehension.businesslogic.Law;
import org.vstu.compprehension.businesslogic.Skill;
import org.vstu.compprehension.businesslogic.domains.helpers.meaningtree.MeaningTreeOrderQuestionBuilder;
import org.vstu.compprehension.data.question.QuestionMetadataWithData;
import org.vstu.meaningtree.SupportedLanguage;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ReclassifyTest {
    /** Решатель учитывает ошибочный выбор сложения до умножения и завершение после двух операций. */
    @Test
    void solverCountsBothOperatorsAndRecordsThePrecedenceError() {
        // Arrange.
        var domain = Reclassify.newDomain();
        var options = new Reclassify.Options();
        options.solver = true;
        var tool = new Reclassify(options, domain);
        var generated = MeaningTreeOrderQuestionBuilder.newQuestion(domain)
                .skipMutations(true)
                .questionOrigin("test", "MIT")
                .expression("a + b * c", SupportedLanguage.CPP)
                .build(SupportedLanguage.CPP).getLast();
        var metadata = generated.getValue();
        var record = new QuestionMetadataWithData();
        record.setData(generated.getKey());
        record.setName(metadata.getName());
        record.setTagBits(metadata.getTagBits());
        record.setLawBits(metadata.getLawBits());
        record.setVersion(metadata.getVersion());
        record.setOrigin(metadata.getOrigin());
        record.setOriginLicense(metadata.getOriginLicense());

        // Act.
        var result = tool.recalculate(record);

        // Assert.
        assertNotNull(result);
        assertEquals(3, result.getSolutionSteps());
        assertEquals(Set.of("error_base_higher_precedence_right", "error_base_binary_having_associativity_left",
                        "error_base_student_error_early_finish"),
                domain.negativeLawFromBitmask(result.getViolationBits()).stream().map(Law::getName).collect(Collectors.toSet()));
        assertEquals(Set.of("are_central_operands_strict_order", "central_operand_needed", "competing_operator_present",
                        "order_determined_by_precedence", "strict_order_operators_present"),
                domain.skillsFromBitmask(result.getSkillBits()).stream().map(Skill::getName).collect(Collectors.toSet()));
    }
}
