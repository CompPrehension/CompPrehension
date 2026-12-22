import * as io from 'io-ts';
import { TAnswer } from './answer';

export type FeedbackKnowledge = {
    name: string,
    canCreateSupplementaryQuestion: boolean,
}
const TFeedbackKnowledge: io.Type<FeedbackKnowledge> = io.type({
    name: io.string,
    canCreateSupplementaryQuestion: io.boolean,
})

export const TFeedbackMessage = io.type({
    type: io.keyof({ SUCCESS: null, WARNING: null, ERROR: null }),
    message: io.string,
    knowledge: io.union([io.array(TFeedbackKnowledge), io.null]),
})
export type FeedbackMessage = io.TypeOf<typeof TFeedbackMessage>

/** A question about the reasoning behind an answer that several misconceptions explain. */
const TClarification = io.type({
    interactionId: io.number,
    prompt: io.string,
    options: io.array(io.type({ id: io.number, reason: io.string })),
})
export type Clarification = io.TypeOf<typeof TClarification>

/** No option means the student named another reason. */
export type ClarificationChoice = { skip: false, option: number | null } | { skip: true, option: null }

export type ClarificationAnswer = {
    questionId: number,
    interactionId: number,
} & ClarificationChoice

export const TFeedback = io.intersection([
    io.type({
        isCorrect: io.boolean,
    }),
    io.partial({
        correctAnswers: io.union([io.array(TAnswer), io.null]),
        correctSteps: io.union([io.number, io.null]),
        stepsLeft: io.union([io.number, io.null]),
        stepsWithErrors: io.union([io.number, io.null]),
        messages: io.union([io.array(TFeedbackMessage), io.null]),
        strategyDecision: io.union([
            io.keyof({
                'CONTINUE': null,
                'FINISH': null,
            }),
            io.null,
        ]),
        trace: io.union([io.array(io.string), io.null]),
    }),
], 'Feedback');
export type Feedback = io.TypeOf<typeof TFeedback>;

const TAwaitingClarification = io.type({ clarification: TClarification });
export const TQuestionFeedback = io.union([TAwaitingClarification, TFeedback]);
export type QuestionFeedback = io.TypeOf<typeof TQuestionFeedback>;

export const TEvaluatedAnswer = io.type({
    feedback: TFeedback,
    attemptGrade: io.union([io.number, io.null]),
});
export type EvaluatedAnswer = io.TypeOf<typeof TEvaluatedAnswer>;

export const TAnswerResult = io.union([TAwaitingClarification, TEvaluatedAnswer], 'AnswerResult');
export type AnswerResult = io.TypeOf<typeof TAnswerResult>;
