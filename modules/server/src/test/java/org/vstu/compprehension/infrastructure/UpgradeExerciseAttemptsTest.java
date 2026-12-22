package org.vstu.compprehension.infrastructure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.LiquibaseException;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.vstu.compprehension.data.exerciseattempt.AttemptExerciseData;
import org.vstu.compprehension.data.question.BackendFactData;
import org.vstu.compprehension.data.question.ExplanationTemplateInfoData;
import org.vstu.compprehension.data.question.InteractionReasoningData;
import org.vstu.compprehension.data.question.ViolationData;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UpgradeExerciseAttemptsTest extends AbstractIntegrationTest {

    private static final @NotNull String MASTER = "db/changelog/db.changelog-master.xml";

    /** Обновление и откат сохраняют этапы, теги и объяснения ошибок старой попытки. */
    @Test
    void upgradeAndRollbackPreserveAttemptAndAnswerHistory() throws Exception {
        // Arrange.
        try (var mysql = new MySQLContainer(DockerImageName.parse("mysql:8.4"))) {
            mysql.start();
            var source = new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
            var db = new JdbcTemplate(source);
            try (var migrations = new Liquibase(MASTER, new ClassLoaderResourceAccessor(),
                    new JdbcConnection(source.getConnection()))) {
                createDevelopSchema(migrations);
                var tags = "\t , Python ,,  \"quoted\" , , C:\\code , ";
                insertAttemptWithSupplementaryQuestion(db, tags);
                db.update("insert into feedback (id, grade, interactions_left) values (1, 0, 1), (2, 0.75, 0), (3, 1, 0)");
                db.update("""
                        insert into interaction (id, order_number, interaction_type, feedback_id, question_id, created_at)
                        values (1, 1, 'SEND_RESPONSE', 1, 1, now()), (2, 2, 'SEND_RESPONSE', 2, 1, now()),
                               (3, 1, 'SEND_RESPONSE', 3, 3, now())
                        """);
                db.update("""
                        insert into violation (id, interaction_id, law_name, violation_facts)
                        values (1, 1, 'precedence', '[{"subject":"a","verb":"before","object":"b"}]'),
                               (2, 1, 'associativity', '[]')
                        """);
                db.update("""
                        insert into explanation_template_info (id, violation_id, field_name, value)
                        values (42, 1, 'operator', '+')
                        """);
                db.update("""
                        insert into correct_law (interaction_id, law_name)
                        values (2, 'operand'), (2, 'addition'), (2, 'operand')
                        """);

                // Act & Assert.
                migrations.update(new Contexts());
                assertUpgradedAttempt(db, tags);

                migrations.rollback("develop", new Contexts());
                assertEquals(0.75f, db.queryForObject("select grade from feedback where id = 2", Float.class));
                assertEquals("StaticStrategy", db.queryForObject("""
                        select strategy_id from exercise where stages_json = cast('[{},{}]' as json) and tags = ?
                        """, String.class, tags));
                assertEquals(7, db.queryForObject("select count(*) from question where state_facts is null", Integer.class));
                assertEquals("+", db.queryForObject("""
                        select t.value from violation v join explanation_template_info t on t.violation_id = v.id
                        where v.interaction_id = 1 and v.law_name = 'precedence' and t.field_name = 'operator'
                        """, String.class));
                assertEquals(List.of("operand", "addition", "operand"), db.queryForList(
                        "select law_name from correct_law where interaction_id = 2 order by id", String.class));

                migrations.update(new Contexts());
                assertUpgradedAttempt(db, tags);
            }
        }
    }

    private static void createDevelopSchema(@NotNull Liquibase migrations) throws LiquibaseException {
        var count = migrations.getDatabaseChangeLog().getChangeSets().stream()
                .takeWhile(change -> !change.getId().equals("2026-12-21-01-interaction-reasonings"))
                .count();
        migrations.update(Math.toIntExact(count), new Contexts(), new LabelExpression());
        migrations.tag("develop");
    }

    private static void insertAttemptWithSupplementaryQuestion(@NotNull JdbcTemplate db, @NotNull String tags) {
        db.update("insert into user (id, email, preferred_language) values (1, 'student@test.local', 0)");
        db.update("""
                insert into exercise (id, name, tags, options_json, stages_json, domain_id, backend_id,
                                      strategy_id, created_at, updated_at)
                values (1, 'Operators', ?, '{}', '[{},{}]', 'expression', 'Jena', 'StaticStrategy', now(), now())
                """, tags);
        db.update("""
                insert into exercise_attempt (id, exercise_id, user_id, attempt_status, created_at, updated_at)
                values (1, 1, 1, 0, now(), now())
                """);
        for (int id = 1; id <= 7; id++) {
            db.update("""
                    insert into question (id, exercise_attempt_id, question_type, question_text, question_domain_type,
                                          options_json, domain_name, solution_facts, statement_facts, tags, created_at)
                    values (?, 1, 0, 'a + b', ?, '{}', 'expression', '[]', '[]', '[]', now())
                    """, id, id == 3 ? "OrderOperatorsSupplementary" : "OrderOperators");
        }
    }

    private static void assertUpgradedAttempt(@NotNull JdbcTemplate db, @NotNull String originalTags)
            throws JsonProcessingException {
        var json = new ObjectMapper();
        var snapshot = json.readValue(db.queryForObject(
                "select exercise_snapshot_json from exercise_attempt", String.class), AttemptExerciseData.class);
        assertEquals(List.of("Python", "\"quoted\"", "C:\\code"), snapshot.tags());
        assertEquals("Accuracy", snapshot.gradingStrategyId());
        assertEquals(List.of("StaticStrategy", "StaticStrategy"),
                snapshot.stages().stream().map(stage -> stage.getStrategyId()).toList());
        assertEquals(originalTags, db.queryForObject("select tags from exercise", String.class));
        assertEquals(Arrays.asList(0, 0, null, 0, 0, 0, 1),
                db.queryForList("select stage_index from question order by id", Integer.class));

        assertEquals(0.75f, db.queryForObject("select grade from exercise_attempt where id = 1", Float.class));
        assertEquals(List.of(false, true), db.queryForList(
                "select is_correct from interaction where question_id = 1 order by id", Boolean.class));
        var responses = db.queryForList("select reasonings from interaction where question_id = 1 order by id", String.class);
        var violation = ViolationData.builder()
                .knowledgeName("precedence")
                .violationFacts(List.of(new BackendFactData(null, "a", "before", null, "b")))
                .explanationTemplateInfo(List.of(new ExplanationTemplateInfoData(42L, "operator", "+"))).build();
        assertArrayEquals(new InteractionReasoningData[] {
                new InteractionReasoningData(0, List.of(), true, false, null,
                        List.of(violation, ViolationData.builder().knowledgeName("associativity").build()), List.of())
        }, json.readValue(responses.getFirst(), InteractionReasoningData[].class));
        assertArrayEquals(new InteractionReasoningData[] {
                new InteractionReasoningData(0, List.of(), true, true, null,
                        List.of(), List.of("operand", "addition", "operand"))
        }, json.readValue(responses.getLast(), InteractionReasoningData[].class));
    }
}
