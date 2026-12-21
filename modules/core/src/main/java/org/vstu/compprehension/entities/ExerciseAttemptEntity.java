package org.vstu.compprehension.entities;

import io.hypersistence.utils.hibernate.type.json.JsonType;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Type;
import org.hibernate.annotations.UpdateTimestamp;
import org.vstu.compprehension.data.exerciseattempt.AttemptExerciseData;
import org.vstu.compprehension.enums.AttemptStatus;
import org.vstu.compprehension.entities.course.CourseEntity;

import java.util.Date;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

@Entity
@Data
@NoArgsConstructor
@Table(name = "exercise_attempt", indexes = {
    @Index(name = "idx_exercise_attempt_course", columnList = "course_id")
})
public class ExerciseAttemptEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_status", nullable = false)
    @Enumerated(EnumType.ORDINAL)
    private AttemptStatus attemptStatus;

    @Column(name = "grade")
    private @Nullable Float grade;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Date createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Date updatedAt;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exercise_id", nullable = false)
    private ExerciseEntity exercise;

    /** Настройки упражнения на момент начала попытки: правка упражнения идущую попытку не меняет. */
    @Type(JsonType.class)
    @Column(name = "exercise_snapshot_json", columnDefinition = "json", nullable = false, updatable = false)
    private AttemptExerciseData exerciseSnapshot;

    @Type(JsonType.class)
    @Column(name = "passed_stage_grades", columnDefinition = "json")
    private @Nullable Map<Integer, Float> passedStageGrades;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id", nullable = true)
    private CourseEntity course;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ToString.Exclude
    @OneToMany(mappedBy = "exerciseAttempt", fetch = FetchType.LAZY)
    private List<QuestionEntity> questions;

    /** LTI AGS lineitem URL для отправки оценки. {@code null} при прямом доступе через Keycloak. */
    @Column(name = "lti_lineitem_url", length = 512)
    private String ltiLineitemUrl;

    /** Вместе с {@code ltiClientId} — инструмент LMS, через который создана колонка журнала: оценку в неё принимают только от его имени. */
    @Column(name = "lti_issuer", length = 512)
    private String ltiIssuer;

    @Column(name = "lti_client_id", length = 255)
    private String ltiClientId;
}
