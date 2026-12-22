import { Answer } from '../types/answer';
import type { ExerciseAttempt } from '../types/exercise-attempt';
import { QuestionFeedback, ClarificationAnswer, Feedback } from '../types/feedback';
import { MatchingQuestion, Question } from '../types/question';
import { expressionFollowUp } from './supplementary-question';

const longAnswer = 'answer1 answer1 answer1answer1answer1answer1answer1 answer1answer1 answer1 answer1 answer1answer1answer1answer1answer1 answer1answer1 answer1 answer1 answer1answer1answer1answer1answer1 answer1answer1 answer1 answer1 answer1answer1answer1answer1answer1 answer1answer1 answer1 answer1 answer1answer1answer1answer1answer1 answer1answer1 ';
const expressionDomain = { domainId: 'expression_dt', hasDomainStyle: false };
const dragStyles = {
    dropzoneStyle: '{ "display": "inline-block", "minHeight": "40px", "minWidth": "80px" }',
    dropzoneHtml: 'drop',
    draggableStyle: '{ "padding": "10px", "border": "5px solid", "borderRadius": "5px", "borderColor": "black", "backgroundColor": "white" }',
};
const groups = [
    { id: 0, text: '<div style="width:70px; height: 40px;">group1<div/>' },
    { id: 1, text: '<div style="width:50px;height: 100px;">group2 group2 group2 group2<div/>' },
];

/** A clarifying question as the backend keeps it: every reason comes with the explanation of its misconception. */
export type MockClarification = {
    prompt: string,
    options: { reason: string, explanation: string, correct?: boolean }[],
};

export type MockQuestion = {
    question: Question,
    correctAnswers: [number, number][],
    // keyed by an answer pair that several hypotheses explain; a correct pair is clarified as the strategy "always" does
    clarifications?: Record<string, MockClarification>,
    supplementaryQuestion?: Question,
};

export const mockQuestions: Record<number, MockQuestion> = {
    1: {
        question: {
            type: 'SINGLE_CHOICE',
            questionId: 1,
            questionMetadataId: 1,
            ...expressionDomain,
            text: 'question text. Choose answer 1.',
            answers: [
                { id: 0, text: longAnswer },
                { id: 1, text: 'answer2' + longAnswer },
                { id: 2, text: 'answer3' + longAnswer },
            ],
            responses: [],
            feedback: null,
            options: { requireContext: false, showSupplementaryQuestions: true, displayMode: 'radio' },
        },
        correctAnswers: [[1, 1]],
        supplementaryQuestion: expressionFollowUp,
    },
    2: {
        question: {
            type: 'MULTI_CHOICE',
            questionId: 2,
            questionMetadataId: 2,
            ...expressionDomain,
            text: 'question text. Switch answers 0 and 2 to yes, answer 1 to no.',
            answers: [
                { id: 0, text: longAnswer },
                { id: 1, text: 'answer2' + longAnswer },
                { id: 2, text: 'answer3' + longAnswer },
            ],
            responses: [],
            feedback: null,
            options: { requireContext: false, showSupplementaryQuestions: true, displayMode: 'switch' },
        },
        correctAnswers: [[0, 1], [1, 0], [2, 1]],
    },
    3: {
        question: {
            type: 'SINGLE_CHOICE',
            questionId: 3,
            questionMetadataId: 3,
            ...expressionDomain,
            text: 'question text with <span id="answer_0">select1</span> and <span id="answer_1">select2</span>. Choose select2.',
            answers: [],
            responses: [],
            feedback: null,
            options: { requireContext: true, showSupplementaryQuestions: true, displayMode: 'radio' },
        },
        correctAnswers: [[1, 1]],
    },
    4: {
        question: {
            type: 'MULTI_CHOICE',
            questionId: 4,
            questionMetadataId: 4,
            ...expressionDomain,
            text: 'question text with <span id="answer_0"></span> and <span id="answer_1"></span>. Switch the first answer to yes and the second one to no.',
            answers: [],
            responses: [],
            feedback: null,
            options: { requireContext: true, showSupplementaryQuestions: true, displayMode: 'switch' },
        },
        correctAnswers: [[0, 1], [1, 0]],
    },
    5: {
        question: {
            type: 'MATCHING',
            questionId: 5,
            questionMetadataId: 5,
            ...expressionDomain,
            text: 'question text. Drag group1 onto test1 and test3, group2 onto test2.',
            answers: [
                { id: 0, text: 'test1' },
                { id: 1, text: 'test2' },
                { id: 3, text: 'test3' },
            ],
            groups,
            responses: [],
            feedback: null,
            options: {
                requireContext: false,
                showSupplementaryQuestions: true,
                displayMode: 'dragNdrop',
                multipleSelectionEnabled: true,
                ...dragStyles,
            },
        },
        correctAnswers: [[0, 0], [1, 1], [3, 0]],
    },
    6: {
        question: {
            type: 'MATCHING',
            questionId: 6,
            questionMetadataId: 6,
            ...expressionDomain,
            text: 'question text with <span id="answer_0">drop</span> and <span id="answer_1">drop</span>. Drop group2 into the first slot and group1 into the second one.',
            answers: [],
            groups,
            responses: [],
            feedback: null,
            options: {
                requireContext: true,
                showSupplementaryQuestions: true,
                displayMode: 'dragNdrop',
                multipleSelectionEnabled: false,
                ...dragStyles,
            },
        },
        correctAnswers: [[0, 1], [1, 0]],
    },
    7: {
        question: {
            type: 'MULTI_CHOICE',
            questionId: 7,
            questionMetadataId: 7,
            ...expressionDomain,
            text: 'question text with <span id="answer_0"></span> and <span id="answer_1"></span>. Mark the first answer with the check and the second one with the cross.',
            answers: [],
            responses: [],
            feedback: null,
            options: {
                requireContext: true,
                showSupplementaryQuestions: true,
                displayMode: 'dragNdrop',
                dropzoneStyle: '{ "display": "inline-block", "height": "20px", "width": "20px" }',
                dropzoneHtml: '',
                draggableStyle: '{ "height": "20px", "width": "20px" }',
            },
        },
        correctAnswers: [[0, 0], [1, 1]],
    },
    8: {
        question: {
            type: 'MATCHING',
            questionId: 8,
            questionMetadataId: 8,
            ...expressionDomain,
            text: 'question text with <span id="answer_0">pick one</span> and <span id="answer_1">pick another</span>. Choose group2 for pick one and group1 for pick another.',
            answers: [],
            groups,
            responses: [],
            feedback: null,
            options: { requireContext: true, showSupplementaryQuestions: true, displayMode: 'combobox', multipleSelectionEnabled: false },
        },
        correctAnswers: [[0, 1], [1, 0]],
    },
    9: {
        question: {
            type: 'MATCHING',
            questionId: 9,
            questionMetadataId: 9,
            ...expressionDomain,
            text: 'question text. Choose group1 for test1 and group2 for test2.',
            answers: [
                { id: 0, text: 'test1' },
                { id: 1, text: 'test2' },
            ],
            groups,
            responses: [],
            feedback: null,
            options: { requireContext: false, showSupplementaryQuestions: true, displayMode: 'combobox', multipleSelectionEnabled: false },
        },
        correctAnswers: [[0, 0], [1, 1]],
    },
    10: {
        question: {
            type: 'MATCHING',
            questionId: 10,
            questionMetadataId: 10,
            domainId: 'type_eval_dt',
            hasDomainStyle: true,
            text: "<p>The program has stopped at the marked place. Choose the result type of every part of the expression, starting from the innermost ones: click the label above a part. If a part causes an error, choose the error.</p><div class=\"comp-ph-code\"><pre><code><span class=\"n\">student</span> <span class=\"o\">=</span> <span class=\"p\">{</span><span class=\"s2\">&quot;grades&quot;</span><span class=\"p\">:</span> <span class=\"p\">[</span><span class=\"mi\">5</span><span class=\"p\">,</span> <span class=\"mi\">4</span><span class=\"p\">,</span> <span class=\"mi\">5</span><span class=\"p\">]}</span>\n<span class=\"c1\"># ... вы находитесь здесь ...</span></code></pre></div><div class=\"comp-ph-typed-expr\" style=\"--depth:2\"><span class=\"comp-ph-expr-part\" style=\"--lvl:2\"><span class=\"comp-ph-expr-slot\" id=\"answer_1\"></span><span class=\"comp-ph-expr-part\" style=\"--lvl:1\"><span class=\"comp-ph-expr-slot\" id=\"answer_0\"></span><span class=\"comp-ph-expr-token\">student</span><span class=\"comp-ph-expr-token\">[</span><span class=\"comp-ph-expr-token\">&quot;grades&quot;</span><span class=\"comp-ph-expr-token\">]</span></span><span class=\"comp-ph-expr-token\">[</span><span class=\"comp-ph-expr-token\">0</span><span class=\"comp-ph-expr-token\">]</span></span></div>",
            answers: [],
            groups: [{"id": 100, "text": "int"}, {"id": 101, "text": "str"}, {"id": 102, "text": "list[int]"}, {"id": 103, "text": "dict[str, list[int]]"}, {"id": 104, "text": "TypeError"}],
            responses: [],
            feedback: null,
            options: { requireContext: true, showSupplementaryQuestions: false, displayMode: 'inline', multipleSelectionEnabled: true },
        },
        correctAnswers: [[0, 102], [1, 100]],
        clarifications: {
            '1:100': {
                prompt: 'Why did you choose the type <code>int</code>?',
                options: [
                    {
                        correct: true,
                        reason: 'Indexing takes one element out of <code>list[int]</code>, and its elements have the type <code>int</code>.',
                        explanation: 'The expression <code>student["grades"][0]</code> has the type <code>int</code> because indexing takes one element out of <code>list[int]</code>, and its elements have the type <code>int</code>.',
                    },
                    {
                        reason: 'Indexing gives the type of the index.',
                        explanation: 'The expression <code>student["grades"][0]</code> does have the type <code>int</code>, but the reasoning is wrong: an index only points to a position, and the result of indexing is the element of the sequence itself.',
                    },
                ],
            },
        },
    },
};

// total / len(grades): int for the division is explained both by "the result takes an operand's type" and by C-style division
mockQuestions[11] = {
    question: {
        ...(mockQuestions[10].question as MatchingQuestion),
        questionId: 11,
        questionMetadataId: 11,
        text: mockQuestions[10].question.text.split('<div class="comp-ph-code">')[0] + "<div class=\"comp-ph-code\"><pre><code><span class=\"n\">grades</span> <span class=\"o\">=</span> <span class=\"p\">[</span><span class=\"mi\">5</span><span class=\"p\">,</span> <span class=\"mi\">4</span><span class=\"p\">,</span> <span class=\"mi\">5</span><span class=\"p\">]</span>\n<span class=\"n\">total</span> <span class=\"o\">=</span> <span class=\"mi\">14</span>\n<span class=\"c1\"># ... вы находитесь здесь ...</span></code></pre></div><div class=\"comp-ph-typed-expr\" style=\"--depth:2\"><span class=\"comp-ph-expr-part\" style=\"--lvl:2\"><span class=\"comp-ph-expr-slot\" id=\"answer_1\"></span><span class=\"comp-ph-expr-token\">total</span><span class=\"comp-ph-expr-token\">/</span><span class=\"comp-ph-expr-part\" style=\"--lvl:1\"><span class=\"comp-ph-expr-slot\" id=\"answer_0\"></span><span class=\"comp-ph-expr-token\">len</span><span class=\"comp-ph-expr-token\">(</span><span class=\"comp-ph-expr-token\">grades</span><span class=\"comp-ph-expr-token\">)</span></span></span></div>",
        groups: [{ id: 100, text: 'int' }, { id: 101, text: 'float' }, { id: 102, text: 'str' }, { id: 103, text: 'list[int]' }, { id: 104, text: 'TypeError' }],
        responses: [],
    },
    correctAnswers: [[0, 100], [1, 101]],
    clarifications: {
        '1:100': {
            prompt: 'Why did you choose the type <code>int</code>?',
            options: [
                {
                    reason: 'The result takes the type of one of the operands.',
                    explanation: 'The expression <code>total / len(grades)</code> cannot have the type <code>int</code> because the operator <code>/</code> always returns a floating-point result.',
                },
                {
                    reason: 'Dividing integers gives an integer.',
                    explanation: 'The expression <code>total / len(grades)</code> cannot have the type <code>int</code> because the operator <code>/</code> always returns a floating-point result.',
                },
            ],
        },
    },
};

export const mockAttempt: ExerciseAttempt = {
    attemptId: -1,
    grade: null,
    exerciseId: -1,
    status: 'INCOMPLETE',
    questionIds: Object.keys(mockQuestions).map(Number),
};

const key = (pair: readonly number[]) => pair.join(':');

const pickRandom = <T,>(items: T[]): T => items[Math.floor(Math.random() * items.length)];

function currentAnswers(questionId: number): Answer[] {
    return mockQuestions[questionId]?.question.responses ?? [];
}

export function recordAnswers(questionId: number, answers: Answer[], result: QuestionFeedback | null = null) {
    const fixture = mockQuestions[questionId];
    if (fixture) {
        fixture.question.feedback = result;
        fixture.question.responses = result && 'isCorrect' in result ? result.correctAnswers ?? answers : answers;
    }
}

export function resetAnswers(questionId: number) {
    recordAnswers(questionId, []);
    pendingClarifications.delete(questionId);
}

let nextInteractionId = 1;
const pendingClarifications = new Map<number, {
    interactionId: number,
    clarification: MockClarification,
    feedback: Feedback,
}>();

/** A hint is the system's answer, so like the backend it is never clarified. */
export function gradeAnswers(questionId: number, submitted: Answer[], isHint = false): QuestionFeedback {
    const expected = mockQuestions[questionId]?.correctAnswers ?? [];
    const isRight = (a: Answer) => expected.some(pair => key(pair) === key(a.answer));

    const correctAnswers = submitted.filter(isRight);
    const settled = new Set(correctAnswers.map(a => a.answer[0]));
    const previous = new Set(currentAnswers(questionId).map(a => key(a.answer)));
    const taken = submitted.filter(a => !previous.has(key(a.answer)));
    const wrong = taken.filter(a => !isRight(a));

    const stepsLeft = expected.filter(pair => !settled.has(pair[0])).length;
    const clarification = isHint ? undefined : taken
        .map(a => mockQuestions[questionId]?.clarifications?.[key(a.answer)])
        .find(c => c !== undefined);
    const feedback: Feedback = {
        isCorrect: wrong.length === 0,
        correctAnswers,
        correctSteps: correctAnswers.length,
        stepsWithErrors: submitted.length - correctAnswers.length,
        stepsLeft,
        // Like the backend: a right answer is confirmed, except the last one.
        messages: wrong.length === 0
            ? stepsLeft === 0 ? null : [{ type: 'SUCCESS', message: 'Correct, keep doing...', knowledge: [] }]
            : wrong.map(a => ({
                type: 'ERROR',
                message: `${key(a.answer)} is not one of the expected pairs`,
                knowledge: [{ name: 'mocked_knowledge', canCreateSupplementaryQuestion: !!mockQuestions[questionId]?.supplementaryQuestion }],
            })),
    };
    if (!clarification) {
        pendingClarifications.delete(questionId);
        return feedback;
    }

    const interactionId = nextInteractionId++;
    pendingClarifications.set(questionId, { interactionId, clarification, feedback });
    return { clarification: {
        interactionId,
        prompt: clarification.prompt,
        options: clarification.options.map(({ reason }, id) => ({ id, reason })),
    } };
}

export function answerClarification({ questionId, interactionId, option, skip }: ClarificationAnswer): Feedback | undefined {
    const pending = pendingClarifications.get(questionId);
    if (!pending || pending.interactionId !== interactionId) {
        return;
    }
    const { clarification, feedback } = pending;
    const chosen = skip || option === null ? null : clarification.options[option];
    if (!chosen) {
        return feedback;
    }
    return { ...feedback, messages: [{
        type: !feedback.isCorrect ? 'ERROR' : chosen.correct ? 'SUCCESS' : 'WARNING',
        message: chosen.explanation,
        knowledge: [],
    }] };
}

export function nextCorrectAnswer(questionId: number): Answer[] {
    const current = currentAnswers(questionId);
    const remaining = (mockQuestions[questionId]?.correctAnswers ?? [])
        .filter(pair => !current.some(a => a.answer[0] === pair[0]));
    if (remaining.length === 0) {
        return current;
    }

    return [...current, { answer: pickRandom(remaining), isCreatedByUser: false }];
}
