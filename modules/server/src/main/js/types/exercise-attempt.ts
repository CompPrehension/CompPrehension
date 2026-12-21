import * as io from 'io-ts'
import { TOptionalRequestResult } from '../utils/helpers';

export const TExerciseAttempt = io.type({
    attemptId: io.number,
    exerciseId: io.number,
    questionIds: io.array(io.number),
    finalGrade: io.union([io.number, io.null, io.undefined]),
    status: io.keyof({ INCOMPLETE: null, COMPLETED_BY_USER: null, COMPLETED_BY_SYSTEM: null }),
}, 'ExerciseAttempt');
export type ExerciseAttempt = io.TypeOf<typeof TExerciseAttempt>;
export const TOptionalExerciseAttemptResult = TOptionalRequestResult(TExerciseAttempt);
