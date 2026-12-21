package org.vstu.compprehension.frontend.dto;

import lombok.Builder;
import lombok.Data;
import org.jetbrains.annotations.Nullable;
import org.vstu.compprehension.enums.AttemptStatus;

@Data
@Builder
public class ExerciseAttemptDto {
    private Long userId;
    private Long attemptId;
    private Long exerciseId;
    private Long courseId;
    private AttemptStatus status;
    private @Nullable Float finalGrade;
    private Long[] questionIds;
}
