import { HttpResponse, delay, http } from 'msw';
import { ExerciseCard } from '../types/exercise-settings';
import { Interaction } from '../types/interaction';
import type { AnswerResult, ClarificationAnswer, QuestionFeedback } from '../types/feedback';
import type { SupplementaryQuestionRequest } from '../types/supplementary-question';
import { readApiDelayMs } from './api-delay';
import { mockBackends, mockCard, mockDomains, mockGradingStrategies, mockStrategies, saveMockCard } from './exercise-settings';
import { answerClarification, gradeAnswers, mockAttempt, mockQuestions, nextCorrectAnswer, recordAnswers, resetAnswers } from './questions';
import { expressionFollowUp, gradeExpressionFollowUp } from './supplementary-question';

function startAttempt() {
    mockAttempt.grade = null;
    return HttpResponse.json(mockAttempt);
}

// stepsLeft counts steps of this question; FINISH would mean the whole attempt is over,
// which makes the exercise page latch to 'completed' for every other question
function answerResult(questionId: number, result: QuestionFeedback): AnswerResult {
    if ('clarification' in result)
        return result;
    const steps = mockQuestions[questionId]?.correctAnswers.length ?? 0;
    mockAttempt.grade = steps === 0 ? 1 : (result.correctAnswers?.length ?? 0) / steps;
    return { feedback: { ...result, strategyDecision: 'CONTINUE' }, attemptGrade: mockAttempt.grade };
}

/** RFC 7807 ProblemDetail, the same shape `GlobalExceptionHandler` returns. */
const problem = (status: number, title: string, detail: string) =>
    HttpResponse.json({ type: 'about:blank', status, title, detail }, {
        status,
        headers: { 'content-type': 'application/problem+json' },
    });

export const handlers = [
    // Without a response, MSW continues to the matching route after the delay.
    http.all('/api/*', () => {
        const ms = readApiDelayMs();
        if (ms > 0) return delay(ms);
    }),

    http.get('/api/users/whoami', () => HttpResponse.json({
        id: 999999,
        displayName: 'front user',
        email: 'test@mail.ru',
        language: 'EN',
        permissions: { canViewGlobalPool: true, isLtiMode: false, canRegisterLms: true, },
    })),

    http.post('/api/users/language', async ({ request }) => {
        const { language } = await request.json() as { language: string };
        return HttpResponse.text(language);
    }),

    http.get('/api/course/my', () => HttpResponse.json([
        { id: 1, name: 'Mocked course', educationResourceId: 1, educationResourceUrl: 'https://lms.mocked.local' },
    ])),

    http.get('/api/exercise/list', () => HttpResponse.json({
        exercises: [{ id: 1, name: 'Mocked exercise', isPublic: false }],
        permissions: { canCreateExercise: true, canImportInherit: true, canImportClone: true },
    })),

    http.get('/api/course/memberships', () => HttpResponse.json([
        { id: 1, name: 'Mocked course', educationResourceId: 1, educationResourceUrl: 'https://lms.mocked.local' },
    ])),

    http.post('/api/course/exercise/add', () => new HttpResponse(null, { status: 200 })),
    http.delete('/api/course/exercise/remove', () => new HttpResponse(null, { status: 200 })),

    // ---- exercise settings page ----

    http.get('/api/refTables/domains', () => HttpResponse.json(mockDomains)),
    http.get('/api/refTables/gradingStrategies', () => HttpResponse.json(mockGradingStrategies)),
    http.get('/api/refTables/strategies', () => HttpResponse.json(mockStrategies)),
    http.get('/api/refTables/backends', () => HttpResponse.json(mockBackends)),
    http.get('/api/refTables/domainLaws', () => HttpResponse.json(mockDomains[0].laws.map(l => l.name))),
    http.get('/api/refTables/domainConcepts', () => HttpResponse.json(mockDomains[0].concepts.map(c => c.name))),

    http.get('/api/exercise', () => HttpResponse.json(mockCard)),

    http.post('/api/exercise', async ({ request }) => {
        saveMockCard(await request.json() as ExerciseCard);
        return new HttpResponse(null, { status: 200 });
    }),

    http.put('/api/exercise', () => HttpResponse.json(mockCard.id + 1)),
    http.post('/api/exercise/:id/clone', () => HttpResponse.json(mockCard.id + 1)),
    http.delete('/api/exercise', () => new HttpResponse(null, { status: 200 })),

    http.post('/api/question-bank/search', () => HttpResponse.json({
        count: 42,
        topRatedCount: 12,
        questions: [
            { metadataId: 1, name: 'a + b * c' },
            { metadataId: 2, name: 'a * b + c / d' },
        ],
    })),

    // ---- exercise attempt ----

    http.get('/api/exercise/shortInfo', () => HttpResponse.json({
        id: -1,
        options: {
            debugButtonEnabled: false,
            forceNewAttemptCreationEnabled: false,
            correctAnswerGenerationEnabled: true,
            newQuestionGenerationEnabled: true,
            supplementaryQuestionsEnabled: true,
            gradingStrategyId: 'Accuracy',
            maxExpectedConcurrentStudents: 7,
        },
    })),

    // no attempt in progress: the backend answers 200 with an empty body
    http.get('/api/exercise/getExistingExerciseAttempt', () => new HttpResponse(null, { status: 200 })),

    http.get('/api/exercise/createExerciseAttempt', startAttempt),

    http.get('/api/exercise/createDebugExerciseAttempt', startAttempt),

    http.get('/api/exercise/getExerciseAttempt', () => HttpResponse.json(mockAttempt)),

    http.get('/api/exercise/getExercises', () => HttpResponse.json([1])),

    http.get('/api/exercise/getExerciseStatistics', () => HttpResponse.json([
        {
            attemptId: -1,
            questionsCount: mockAttempt.questionIds.length,
            totalInteractionsCount: 12,
            totalInteractionsWithErrorsCount: 3,
            averageGrade: 0.75,
        },
    ])),

    http.get('/api/question', ({ request }) => {
        const questionId = Number(new URL(request.url).searchParams.get('questionId'));
        const fixture = mockQuestions[questionId];
        if (!fixture) {
            return problem(404, 'Not Found', `No mocked question with id ${questionId}`);
        }
        return HttpResponse.json(fixture.question);
    }),

    // the exercise hands out a fixed list of question ids, so generation only happens
    // when the ui asks for one more
    http.get('/api/question/generate', () => {
        resetAnswers(1);
        return HttpResponse.json(mockQuestions[1].question);
    }),

    http.get('/api/question/generateByMetadata', () => {
        resetAnswers(1);
        return HttpResponse.json(mockQuestions[1].question);
    }),

    http.get('/api/question/generateNextCorrectAnswer', ({ request }) => {
        const questionId = Number(new URL(request.url).searchParams.get('questionId'));
        const answers = nextCorrectAnswer(questionId);
        const graded = gradeAnswers(questionId, answers, true);
        recordAnswers(questionId, answers, graded);
        return HttpResponse.json(answerResult(questionId, graded));
    }),

    http.post('/api/question/addQuestionAnswer', async ({ request }) => {
        const interaction = await request.json() as Interaction;
        const graded = gradeAnswers(interaction.questionId, interaction.answers);
        recordAnswers(interaction.questionId, interaction.answers, graded);
        return HttpResponse.json(answerResult(interaction.questionId, graded));
    }),

    http.post('/api/question/answerClarification', async ({ request }) => {
        const answer = await request.json() as ClarificationAnswer;
        const result = answerClarification(answer);
        if (!result) {
            return problem(409, 'Conflict', 'Unknown clarification');
        }
        recordAnswers(answer.questionId, result.correctAnswers ?? [], result);
        return HttpResponse.json(answerResult(answer.questionId, result));
    }),

    http.post('/api/question/generateSupplementaryQuestion', async ({ request }) => {
        const { questionId } = await request.json() as SupplementaryQuestionRequest;
        const question = mockQuestions[questionId]?.supplementaryQuestion;
        if (!question) {
            return problem(404, 'Not Found', `No mocked follow-up for question ${questionId}`);
        }
        return HttpResponse.json({ kind: 'QUESTION', question });
    }),

    http.post('/api/question/addSupplementaryQuestionAnswer', async ({ request }) => {
        const { questionId, answers } = await request.json() as Interaction;
        if (questionId !== expressionFollowUp.questionId) {
            return problem(404, 'Not Found', `No mocked follow-up with id ${questionId}`);
        }
        return HttpResponse.json(gradeExpressionFollowUp(answers));
    }),

    http.get('/api/lti/registrations', () => HttpResponse.json([{
        id: 1,
        lmsUrl: 'https://moodle.example.org',
        issuer: 'https://moodle.example.org',
        clientId: 'hWaijgsuC4fZ3a2',
        description: 'Site tool',
        method: 'LINK',
        createdAt: '2026-09-27T10:00:00Z',
    }])),

    http.get('/api/lti/tool-configuration', () => HttpResponse.json({
        launchUrl: 'https://localhost:4200/lti/launch',
        loginUrl: 'https://localhost:4200/lti/login',
        jwksUrl: 'https://localhost:4200/lti/jwks',
        publicKeyPem: '-----BEGIN PUBLIC KEY-----\nMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAnNqNDdHlU/e1R/dP/ddG\n-----END PUBLIC KEY-----\n',
    })),

    // everything the mocks do not cover answers like the real backend would for a gap in
    // the data, which keeps the ui on its error paths instead of hanging
    http.all('/api/*', ({ request }) =>
        problem(501, 'Not Implemented', `No mock handler for ${new URL(request.url).pathname}`)),
];
