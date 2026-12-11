import { expect, test } from '@playwright/test';
import nestedCalls from '../../../../domains/src/test/resources/org/vstu/compprehension/businesslogic/domains/controlflowdt/nested_calls.json' with { type: 'json' };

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
        feedback: { isCorrect: true, stepsLeft: 1, clarification: {
            prompt: 'Почему вы выбрали этот ответ?', options: [{ id: 0, reason: 'По правилу' }],
        } },
    } }));
    await page.route('**/api/question/answerClarification', route =>
        route.fulfill({ json: { explanation: 'Правило применено верно.' } }));
    await page.route('**/api/question/answerClarification', route =>
        route.fulfill({ status: 503, json: { detail: 'Сервис временно недоступен' } }), { times: 1 });
    await page.goto('/pages/question?metadataId=2');
    const reason = page.getByRole('button', { name: 'По правилу' });

    // Act & Assert.
    await reason.click();
    await expect(page.getByText('Сервис временно недоступен', { exact: true })).toBeVisible();
    await reason.click();
    await expect(page.getByText('Правило применено верно.', { exact: true })).toBeVisible();
    await expect(page.locator('.comp-ph-hint-btn')).toBeVisible();
    await expect(page.getByText('Сервис временно недоступен', { exact: true })).toHaveCount(0);
});
