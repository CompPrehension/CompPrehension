import { expect, test } from '@playwright/test';
import nestedCalls from '../../../../domains/src/test/resources/org/vstu/compprehension/businesslogic/domains/controlflowdt/nested_calls.json' with { type: 'json' };
import gradeCount from '../../../../domains/src/test/resources/org/vstu/compprehension/businesslogic/domains/typeevaluation/grade_count.json' with { type: 'json' };

test.beforeEach(async ({ page }) => {
    await page.route('**/api/users/whoami', route => route.fulfill({ json: {
        id: 1, displayName: 'Student', email: null, language: 'RU',
        permissions: { canViewGlobalPool: false, isLtiMode: false, canRegisterLms: false },
    } }));
});

/** При выходе из функции студент выбирает значение из трассы текущего вызова. */
test('выбор возвращаемого значения вложенного вызова', async ({ page }) => {
    // Arrange.
    const bankQuestion = nestedCalls.data.questionData;
    await page.route('**/api/question/generateByMetadata?metadataId=1', route => route.fulfill({ json: {
        questionId: 17, questionMetadataId: 1, type: 'ORDER', options: bankQuestion.options,
        text: bankQuestion.questionText, responses: [], feedback: null,
        answers: bankQuestion.answerObjects.map(a => ({ id: a.answerId, text: a.hyperText })),
        initialTrace: ['<span class="trace-act" data-action="func_call_structure_action_BEGIN_ast25"><span class="value-hint">square(2)</span></span>'],
    } }));
    await page.route('**/api/question/addQuestionAnswer', route => route.fulfill({ json: { isCorrect: true } }));
    await page.goto('/pages/question?metadataId=1');

    // Act.
    const submission = page.waitForRequest('**/api/question/addQuestionAnswer');
    await page.locator('[data-answer-id="3"]').click();
    await page.getByRole('button', { name: 'square(2)', exact: true }).click();

    // Assert.
    expect((await submission).postDataJSON().answers).toEqual([{ answer: [9, 9], isCreatedByUser: true }]);
});

/** После временной ошибки студент может повторить уточнение и продолжить решение. */
test('повторная отправка причины после ошибки сервера', async ({ page }) => {
    // Arrange.
    await page.route('**/api/question/generateByMetadata?metadataId=2', route => route.fulfill({ json: {
        questionId: 19, questionMetadataId: 2, type: 'SINGLE_CHOICE', text: 'Вопрос',
        options: { requireContext: false, showSupplementaryQuestions: false, displayMode: 'radio' },
        answers: [], responses: [],
        feedback: { clarification: {
            interactionId: 25, prompt: 'Почему вы выбрали этот ответ?', options: [{ id: 0, reason: 'По правилу' }],
        } },
    } }));
    await page.route('**/api/question/answerClarification', route =>
        route.fulfill({ json: { isCorrect: true, stepsLeft: 1,
            messages: [{ type: 'SUCCESS', message: 'Правило применено верно.', knowledge: [] }],
        } }));
    await page.route('**/api/question/answerClarification', route =>
        route.fulfill({ status: 503, json: { detail: 'Сервис временно недоступен' } }), { times: 1 });
    await page.goto('/pages/question?metadataId=2');
    const reason = page.getByRole('button', { name: 'По правилу' });

    // Act & Assert.
    await reason.click();
    await expect(page.getByText('Сервис временно недоступен', { exact: true })).toBeVisible();
    const retry = page.waitForRequest('**/api/question/answerClarification');
    await reason.click();
    expect((await retry).postDataJSON()).toEqual({ questionId: 19, interactionId: 25, option: 0, skip: false });
    await expect(page.getByText('Правило применено верно.', { exact: true })).toBeVisible();
    await expect(page.locator('.comp-ph-hint-btn')).toBeVisible();
    await expect(page.getByText('Сервис временно недоступен', { exact: true })).toHaveCount(0);
});

const expression = gradeCount.data.questionData;
const typeQuestion = {
    questionId: 20, questionMetadataId: gradeCount.id, type: 'MATCHING',
    options: { ...expression.options, displayMode: 'inline', showSupplementaryQuestions: true },
    text: '<link rel="stylesheet" href="/api/domains/type_eval_dt/question-style">' + expression.questionText,
    answers: expression.answerObjects.filter(a => !a.isRightCol).map(a => ({ id: a.answerId, text: a.hyperText })),
    groups: expression.answerObjects.filter(a => a.isRightCol).map(a => ({ id: a.answerId, text: a.hyperText })),
};
const exercise = {
    id: 3,
    options: {
        forceNewAttemptCreationEnabled: true, correctAnswerGenerationEnabled: true,
        newQuestionGenerationEnabled: true, supplementaryQuestionsEnabled: true,
        debugButtonEnabled: false, maxExpectedConcurrentStudents: 10,
    },
};

/** После перезагрузки уточнение остаётся открытым, а верный ответ с заблуждением завершает попытку с предупреждением. */
test('уточнение последнего ответа блокирует изменения и переживает перезагрузку', async ({ page }) => {
    // Arrange.
    await page.addInitScript(() => localStorage.setItem('tour_completed', 'true'));
    const attempt = { attemptId: 13, exerciseId: exercise.id, questionIds: [18, 20], status: 'INCOMPLETE' };
    const length = { answer: [0, 100], isCreatedByUser: true, createdByInteraction: 46 };
    const product = { answer: [1, 100], isCreatedByUser: true, createdByInteraction: 47 };
    const pending = { clarification: {
        interactionId: 47, prompt: 'Почему вы выбрали int?', options: [{ id: 3, reason: 'Результат берёт тип операнда.' }],
    } };
    await page.route('**/api/exercise/shortInfo?id=3', route => route.fulfill({ json: exercise }));
    await page.route('**/api/exercise/getExerciseAttempt?attemptId=13', route => route.fulfill({ json: attempt }));
    await page.route('**/api/question?questionId=20', route => route.fulfill({ json: {
        ...typeQuestion, responses: [length, product], feedback: pending, initialTrace: ['len(grades) → int'],
    } }));
    await page.route('**/api/question?questionId=20', route => route.fulfill({ json: {
        ...typeQuestion, responses: [length], feedback: { isCorrect: true, correctAnswers: [length], stepsLeft: 1 },
    } }), { times: 1 });
    await page.route('**/api/question/addQuestionAnswer', route => route.fulfill({ json: pending }));
    const result = Promise.withResolvers<void>();
    await page.route('**/api/question/answerClarification', async route => {
        await result.promise;
        await route.fulfill({ json: {
            isCorrect: true, correctAnswers: [length, product], stepsLeft: 0, grade: 1, strategyDecision: 'FINISH',
            messages: [{ type: 'WARNING', message: 'Тип верный, но рассуждение ошибочно.', knowledge: [] }],
        } });
    });
    await page.goto('/pages/exercise?exerciseId=3&attemptId=13');
    const slot = page.locator('[data-answer-id="1"] > button');
    const reason = page.getByRole('button', { name: 'Результат берёт тип операнда.' });

    // Act & Assert.
    await slot.click();
    await page.locator('[data-answer-id="1"]').getByRole('button', { name: 'int', exact: true }).click();
    await expect(reason).toBeVisible();
    await expect(page.locator('.comp-ph-hint-btn, .comp-ph-feedback-grade')).toHaveCount(0);
    await expect(page.locator('.comp-ph-next-question-btn')).toBeVisible();
    await expect(slot).toBeDisabled();
    await slot.focus();
    await page.keyboard.press('Enter');
    await expect(page.locator('.dropdown-menu.show')).toHaveCount(0);
    await page.reload();
    await expect(reason).toBeVisible();
    await expect(slot).toHaveText('int');
    await expect(page.locator('.comp-ph-typed-expr')).toHaveCSS('font-size', '20px');
    await expect(page.locator('.comp-ph-expr-part.solved > [data-answer-id]')).toHaveAttribute('data-answer-id', '0');
    await expect(page.locator('.comp-ph-trace')).toHaveText('len(grades) → int');
    await expect(page.locator('.comp-ph-hint-btn, .comp-ph-feedback-grade')).toHaveCount(0);
    const answer = page.waitForRequest('**/api/question/answerClarification');
    await reason.click();
    expect((await answer).postDataJSON()).toEqual({ questionId: 20, interactionId: 47, option: 3, skip: false });
    await expect(reason).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Другая причина' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Пропустить уточнение' })).toBeDisabled();
    result.resolve();
    await expect(page.locator('.comp-ph-feedback-warning')).toHaveText('Тип верный, но рассуждение ошибочно.');
    await expect(page.locator('.comp-ph-feedback-grade')).toHaveText('Оценка: 1');
    await expect(page.getByText('Упражнение завершено', { exact: true })).toBeVisible();
});

/** После ответа в другой вкладке студент видит актуальный результат вместо устаревшего уточнения. */
test('конфликт при уточнении обновляет вопрос и позволяет исправить ответ', async ({ page }) => {
    // Arrange.
    const length = { answer: [0, 100], isCreatedByUser: true, createdByInteraction: 46 };
    const product = { answer: [1, 101], isCreatedByUser: true, createdByInteraction: 47 };
    await page.route('**/api/question/generateByMetadata?metadataId=2', route => route.fulfill({ json: {
        ...typeQuestion, responses: [length, product], feedback: { clarification: {
            interactionId: 47, prompt: 'Почему вы выбрали float?', options: [{ id: 1, reason: 'По правилу' }],
        } },
    } }));
    await page.route('**/api/question/answerClarification', route => route.fulfill({
        status: 409, json: { detail: 'Уточнение уже закрыто' },
    }));
    await page.route('**/api/question?questionId=20', route => route.fulfill({ json: {
        ...typeQuestion, responses: [length], feedback: {
            isCorrect: false, correctAnswers: [length], stepsLeft: 1,
            messages: [{ type: 'ERROR', message: 'Уточните тип произведения.', knowledge: [] }],
        },
    } }));
    await page.goto('/pages/question?metadataId=2');

    // Act.
    await page.getByRole('button', { name: 'По правилу' }).click();

    // Assert.
    await expect(page.locator('.comp-ph-feedback-error')).toHaveText('Уточните тип произведения.');
    await expect(page.getByText('Почему вы выбрали float?')).toHaveCount(0);
    await expect(page.locator('[data-answer-id="1"] > button')).toBeEnabled();
});

/** При недоступности текущей попытки студент сохраняет прогресс и видит причину ошибки. */
test('ошибка поиска текущей попытки не приводит к созданию новой', async ({ page }) => {
    // Arrange.
    await page.addInitScript(() => localStorage.setItem('tour_completed', 'true'));
    await page.route('**/api/exercise/shortInfo?id=3', route => route.fulfill({ json: {
        ...exercise, options: { ...exercise.options, forceNewAttemptCreationEnabled: false },
    } }));
    await page.route('**/api/exercise/getExistingExerciseAttempt?exerciseId=3', route =>
        route.fulfill({ status: 503, json: { detail: 'Не удалось получить попытку' } }));
    let attemptsCreated = 0;
    await page.route('**/api/exercise/createExerciseAttempt?exerciseId=3', route => {
        attemptsCreated++;
        return route.abort();
    });

    // Act.
    await page.goto('/pages/exercise?exerciseId=3');

    // Assert.
    await expect(page.getByText('Не удалось получить попытку', { exact: true })).toBeVisible();
    expect(attemptsCreated).toBe(0);
});

/** Уточнение восстанавливает ошибочный выбор до ответа и объясняет его при другой причине. */
test('другая причина возвращает сообщение об ошибке и открывает слот для исправления', async ({ page }) => {
    // Arrange.
    await page.addInitScript(() => localStorage.setItem('tour_completed', 'true'));
    const length = { answer: [0, 100], isCreatedByUser: true };
    const product = { answer: [1, 101], isCreatedByUser: true };
    await page.route('**/api/exercise/shortInfo?id=3', route => route.fulfill({ json: exercise }));
    await page.route('**/api/exercise/getExerciseAttempt?attemptId=13', route => route.fulfill({ json: {
        attemptId: 13, exerciseId: 3, questionIds: [20], status: 'INCOMPLETE',
    } }));
    await page.route('**/api/question?questionId=20', route => route.fulfill({ json: {
        ...typeQuestion, responses: [length, product], feedback: { clarification: {
            interactionId: 28, prompt: 'Почему вы выбрали float?', options: [{ id: 9, reason: 'По правилу деления.' }],
        } },
    } }));
    await page.route('**/api/question/answerClarification', route => route.fulfill({ json: {
        isCorrect: false, correctAnswers: [length], stepsLeft: 1, strategyDecision: 'CONTINUE',
        messages: [{ type: 'ERROR', message: 'Произведение не может иметь тип float.', knowledge: [] }],
    } }));
    await page.goto('/pages/exercise?exerciseId=3&attemptId=13');
    const slot = page.locator('[data-answer-id="1"] > button');
    await expect(slot).toHaveText('float');

    // Act.
    const answer = page.waitForRequest('**/api/question/answerClarification');
    await page.getByRole('button', { name: 'Другая причина' }).click();

    // Assert.
    expect((await answer).postDataJSON()).toEqual({ questionId: 20, interactionId: 28, option: null, skip: false });
    await expect(page.locator('.comp-ph-feedback-error')).toHaveText('Произведение не может иметь тип float.');
    await expect(page.locator('.comp-ph-feedback-error button')).toHaveCount(0);
    await expect(slot).toHaveText('...');
    await expect(slot).toBeEnabled();
    await expect(page.locator('.comp-ph-hint-btn')).toBeVisible();
    await expect(page.locator('.comp-ph-next-question-btn')).toBeVisible();
});

/** Студент может перейти к следующему вопросу, вернуться и пропустить уточнение, не называя причину. */
test('переход к другому вопросу сохраняет уточнение до явного пропуска', async ({ page }) => {
    // Arrange.
    await page.addInitScript(() => localStorage.setItem('tour_completed', 'true'));
    const length = { answer: [0, 100], isCreatedByUser: true };
    await page.route('**/api/exercise/shortInfo?id=3', route => route.fulfill({ json: exercise }));
    await page.route('**/api/exercise/createExerciseAttempt?exerciseId=3', route => route.fulfill({ json: {
        attemptId: 13, exerciseId: 3, questionIds: [20], status: 'INCOMPLETE',
    } }));
    await page.route('**/api/question?questionId=20', route => route.fulfill({ json: {
        ...typeQuestion, responses: [length, { answer: [1, 101], isCreatedByUser: true }],
        feedback: { clarification: {
            interactionId: 29, prompt: 'Почему вы выбрали float?', options: [{ id: 8, reason: 'По правилу деления.' }],
        } },
    } }));
    const next = { ...typeQuestion, questionId: 21, responses: [], feedback: null };
    await page.route('**/api/question/generate?attemptId=13', route => route.fulfill({ json: next }));
    await page.route('**/api/question?questionId=21', route => route.fulfill({ json: next }));
    await page.route('**/api/question/answerClarification', route => route.fulfill({ json: {
        isCorrect: false, messages: [], correctAnswers: [length], stepsLeft: 1, strategyDecision: 'CONTINUE',
    } }));
    await page.goto('/pages/exercise?exerciseId=3');
    const skip = page.getByRole('button', { name: 'Пропустить уточнение' });

    // Act & Assert.
    await expect(skip).toBeVisible();
    await page.locator('.comp-ph-next-question-btn').click();
    await page.getByRole('dialog').getByRole('button', { name: 'Следующий вопрос' }).click();
    await expect(page.locator('#question_21')).toBeVisible();
    await expect(skip).toHaveCount(0);
    await page.locator('.pagination').getByText('1', { exact: true }).click();
    await expect(skip).toBeVisible();
    await page.locator('.pagination').getByText('2', { exact: true }).click();
    await expect(page.locator('#question_21')).toBeVisible();
    await page.locator('.pagination').getByText('1', { exact: true }).click();
    await expect(page.locator('[data-answer-id="1"] > button')).toHaveText('float');
    const answer = page.waitForRequest('**/api/question/answerClarification');
    await skip.click();
    expect((await answer).postDataJSON()).toEqual({ questionId: 20, interactionId: 29, option: null, skip: true });
    await expect(page.locator('.comp-ph-feedback-error')).toHaveText('Ответ неверный.');
    await expect(page.locator('[data-answer-id="1"] > button')).toHaveText('...');
    await expect(skip).toHaveCount(0);
});

for (const status of ['COMPLETED_BY_USER', 'COMPLETED_BY_SYSTEM']) {
    /** После завершения попытки можно просматривать вопросы, но нельзя менять сохранённые ответы. */
    test(`повторный вход в завершённую попытку ${status}`, async ({ page }) => {
        // Arrange.
        await page.addInitScript(() => localStorage.setItem('tour_completed', 'true'));
        await page.route('**/api/exercise/shortInfo?id=3', route => route.fulfill({ json: exercise }));
        await page.route('**/api/exercise/getExerciseAttempt?attemptId=13', route => route.fulfill({ json: {
            attemptId: 13, exerciseId: 3, questionIds: [20, 21], status, finalGrade: 0.5,
        } }));
        for (const questionId of [20, 21]) {
            await page.route(`**/api/question?questionId=${questionId}`, route => route.fulfill({ json: {
                ...typeQuestion, questionId, responses: [],
                feedback: questionId === 21 ? { isCorrect: true, stepsLeft: 1, grade: 0.25, strategyDecision: 'CONTINUE' } : null,
            } }));
        }

        // Act.
        await page.goto('/pages/exercise?exerciseId=3&attemptId=13');
        await expect(page.locator('#question_21')).toBeVisible();
        await expect(page.locator('.comp-ph-feedback-grade')).toHaveText('Оценка: 0.5');
        await page.locator('.pagination').getByText('1', { exact: true }).click();

        // Assert.
        await expect(page.locator('#question_20')).toBeVisible();
        await expect(page.locator('.comp-ph-feedback-grade')).toHaveText('Оценка: 0.5');
        await expect(page.getByText('Упражнение завершено', { exact: true })).toBeVisible();
        await expect(page.locator('.comp-ph-hint-btn, .comp-ph-next-question-btn')).toHaveCount(0);
        const slot = page.locator('[data-answer-id="0"] > button');
        await expect(slot).toBeDisabled();
    });
}
