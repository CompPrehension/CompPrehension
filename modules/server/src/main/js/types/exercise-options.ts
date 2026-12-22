import * as io from 'io-ts'

const TAnswerReaction = io.partial({
    reasoningSelection: io.keyof({ FEWEST_ERRORS: null, ALL: null }),
    wrongAnswerClarification: io.keyof({ WHEN_AMBIGUOUS: null, ALWAYS: null }),
    correctAnswerClarification: io.partial({
        mode: io.keyof({ NEVER: null, ALWAYS: null, UNTIL_STREAK: null }),
        streakLength: io.number,
    }),
})

export function resolveAnswerReaction(settings?: io.TypeOf<typeof TAnswerReaction> | null) {
    return {
        reasoningSelection: settings?.reasoningSelection ?? 'FEWEST_ERRORS',
        wrongAnswerClarification: settings?.wrongAnswerClarification ?? 'WHEN_AMBIGUOUS',
        correctAnswerClarification: {
            mode: settings?.correctAnswerClarification?.mode ?? 'NEVER',
            streakLength: settings?.correctAnswerClarification?.streakLength ?? 7,
        },
    } as const;
}

export type AnswerReaction = ReturnType<typeof resolveAnswerReaction>;

export type ExerciseOptions = {
    gradingStrategyId: string,
    surveyOptions?: {
        enabled: boolean,
        surveyId: string,
    },
    forceNewAttemptCreationEnabled: boolean,
    newQuestionGenerationEnabled: boolean,
    supplementaryQuestionsEnabled: boolean,
    correctAnswerGenerationEnabled: boolean,
    debugButtonEnabled: boolean,
    maxExpectedConcurrentStudents: number,
    answerReaction?: io.TypeOf<typeof TAnswerReaction> | null,
}
export const TExerciseOptions: io.Type<ExerciseOptions> = io.intersection([
    io.type({
        gradingStrategyId: io.string,
        forceNewAttemptCreationEnabled: io.boolean,
        debugButtonEnabled: io.boolean,
        newQuestionGenerationEnabled: io.boolean,
        supplementaryQuestionsEnabled: io.boolean,
        correctAnswerGenerationEnabled: io.boolean,
        maxExpectedConcurrentStudents: io.number,
    }),
    io.partial({
        surveyOptions: io.type({
            enabled: io.boolean,
            surveyId: io.string,
        }),
        answerReaction: io.union([TAnswerReaction, io.null]),
    })
], 'ExerciseOptions');
