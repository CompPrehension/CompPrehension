/// <reference lib="dom" />

import { expect, test, type Page } from '@playwright/test';
import { mockBackends, mockCard, mockDomains, mockGradingStrategies, mockStrategies } from '../../main/js/mocks/exercise-settings';
import type { ExerciseCard } from '../../main/js/types/exercise-settings';

async function openSettings(page: Page, card: ExerciseCard, domains = mockDomains) {
    await page.route('**/api/users/whoami', route => route.fulfill({ json: {
        id: 1, displayName: 'Teacher', email: null, language: 'RU',
        permissions: { canViewGlobalPool: true, isLtiMode: false, canRegisterLms: false },
    } }));
    await page.route('**/api/exercise/list', route => route.fulfill({ json: {
        exercises: [{ id: card.id, name: card.name, isPublic: card.isPublic }],
        permissions: { canCreateExercise: true, canImportInherit: false, canImportClone: false },
    } }));
    await page.route('**/api/refTables/domains', route => route.fulfill({ json: domains }));
    await page.route('**/api/refTables/backends', route => route.fulfill({ json: mockBackends }));
    await page.route('**/api/refTables/gradingStrategies', route => route.fulfill({ json: mockGradingStrategies }));
    await page.route('**/api/refTables/strategies', route => route.fulfill({ json: mockStrategies }));
    await page.route('**/api/question-bank/search', route => route.fulfill({ json: { count: 0, topRatedCount: 0, questions: [] } }));
    await page.route(`**/api/exercise?id=${card.id}`, route => route.fulfill({ json: card }));
    await page.route('**/api/exercise', route => route.fulfill({ status: 200 }));
    await page.goto(`/pages/exercise-settings?exerciseId=${card.id}`);
}

/** У старого упражнения преподаватель может настроить уточнения и ограничить число завершённых вопросов адаптивной стадии. */
test('настройка уточнений и лимита вопросов в упражнении без настроек реакции', async ({ page }) => {
    // Arrange.
    await openSettings(page, mockCard);
    const reasoning = page.getByLabel('Какие рассуждения учитывать');
    const wrong = page.getByLabel('Уточнять причину неверного ответа');
    const correct = page.getByLabel('Уточнять рассуждение при верном ответе');
    const streak = page.getByLabel('Длина серии верных ответов');
    const save = page.getByRole('button', { name: 'Сохранить', exact: true });

    // Act & Assert.
    await expect(streak).toHaveCount(0);
    await reasoning.selectOption('ALL');
    await wrong.selectOption('ALWAYS');
    await correct.selectOption('UNTIL_STREAK');
    for (const invalid of ['', '0', '1.5']) {
        await streak.fill(invalid);
        await save.click();
        await expect(streak).toBeFocused();
    }
    await streak.fill('3');
    await correct.selectOption('ALWAYS');
    await expect(streak).toHaveCount(0);
    await correct.selectOption('UNTIL_STREAK');
    await page.getByLabel('Оценка попытки').selectOption('BktStrategy');
    await page.getByLabel('Подбор вопросов', { exact: true }).selectOption('GradeConfidenceBaseStrategy');
    await page.getByLabel('Максимум завершённых вопросов').fill('12');
    const saved = page.waitForRequest('**/api/exercise');
    await save.click();
    const exercise = (await saved).postDataJSON();
    expect(exercise.options.gradingStrategyId).toBe('BktStrategy');
    expect(exercise.options.answerReaction).toEqual({
        reasoningSelection: 'ALL', wrongAnswerClarification: 'ALWAYS',
        correctAnswerClarification: { mode: 'UNTIL_STREAK', streakLength: 3 },
    });
    expect(exercise.stages).toEqual([{ ...mockCard.stages[0], strategyId: 'GradeConfidenceBaseStrategy', numberOfQuestions: 12 }]);
});

/** При ошибке сохранения преподаватель остаётся в форме и может повторить отправку без потери правок. */
test('сохранить и открыть запускает упражнение только после успешной записи', async ({ page }) => {
    // Arrange.
    await openSettings(page, {
        ...mockCard, options: { ...mockCard.options, answerReaction: { correctAnswerClarification: { mode: 'UNTIL_STREAK' } } },
    });
    await page.route('**/api/exercise', route => route.fulfill({ status: 400, json: { detail: 'Не удалось сохранить упражнение' } }), { times: 1 });
    await page.route('**/pages/exercise?exerciseId=1', route => route.fulfill({ body: 'Упражнение' }));
    const saveAndOpen = page.getByRole('button', { name: 'Сохранить & Открыть' });
    const message = page.getByText('Не удалось сохранить упражнение', { exact: true });
    const streak = page.getByLabel('Длина серии верных ответов');
    await streak.fill('5');
    await page.getByLabel('Название').fill('Новая версия');
    const refresh = Promise.withResolvers<void>();
    await page.route('**/api/exercise/list', async route => {
        await refresh.promise;
        await route.fulfill({ json: {
            exercises: [{ id: mockCard.id, name: 'Новая версия', isPublic: false }],
            permissions: { canCreateExercise: true, canImportInherit: false, canImportClone: false },
        } });
    });

    // Act & Assert.
    await saveAndOpen.click();
    await expect(message).toBeVisible();
    await expect(streak).toHaveValue('5');
    expect(page.context().pages()).toHaveLength(1);
    const popup = page.waitForEvent('popup');
    await saveAndOpen.click();
    await expect(await popup).toHaveURL('/pages/exercise?exerciseId=1');
    refresh.resolve();
    await expect(page.getByRole('link', { name: 'Новая версия' })).toBeVisible();
    await expect(message).toHaveCount(0);
});

/** При повторном открытии той же карточки преподаватель видит сохранённые значения без ошибки предыдущей отправки. */
test('загрузка карточки заново сбрасывает ошибку сохранения', async ({ page }) => {
    // Arrange.
    await openSettings(page, mockCard);
    await page.route('**/api/exercise', route => route.fulfill({ status: 400, json: { detail: 'Ошибка записи' } }));
    const name = page.getByLabel('Название');
    const error = page.getByText('Ошибка записи', { exact: true });
    await name.fill('Новая версия');
    await page.getByRole('button', { name: 'Сохранить', exact: true }).click();
    await expect(error).toBeVisible();

    // Act.
    await page.getByRole('link', { name: mockCard.name }).click();

    // Assert.
    await expect(name).toHaveValue(mockCard.name);
    await expect(error).toHaveCount(0);
});

/** Удаление стадии с ошибочным лимитом не подменяет число вопросов соседней стадии. */
test('лимит вопросов принимает только целые положительные числа и остаётся у своей стадии', async ({ page }) => {
    // Arrange.
    const stage = mockCard.stages[0];
    await openSettings(page, { ...mockCard, stages: [stage, { ...stage, numberOfQuestions: 5 }] });
    const limits = page.getByLabel('Максимум завершённых вопросов');
    const save = page.getByRole('button', { name: 'Сохранить', exact: true });

    // Act & Assert.
    await limits.last().fill('8');
    for (const invalid of ['0', '1.5']) {
        await limits.first().fill(invalid);
        await save.click();
        await expect(limits.first()).toHaveValue(invalid);
        await expect(limits.first()).toBeFocused();
    }
    await page.getByRole('button', { name: 'Удалить стадию' }).first().click();
    await expect(limits).toHaveValue('8');
    const saved = page.waitForRequest('**/api/exercise');
    await save.click();
    expect((await saved).postDataJSON().stages).toEqual([{ ...stage, numberOfQuestions: 8 }]);
});

/** Снятие цели для умения не меняет заданные законы стадии. */
test('разрешение целевого умения сохраняет ограничения на законы', async ({ page }) => {
    // Arrange.
    const stage = mockCard.stages[0];
    await openSettings(page, {
        ...mockCard, stages: [{ ...stage, skills: [{ name: 'evaluate_expression', kind: 'TARGETED' }] }],
    });

    // Act.
    await page.getByText('Evaluate an expression', { exact: true }).locator('..').getByText('Разреш.', { exact: true }).click();
    const saved = page.waitForRequest('**/api/exercise');
    await page.getByRole('button', { name: 'Сохранить', exact: true }).click();

    // Assert.
    const [updated] = (await saved).postDataJSON().stages;
    expect(updated.skills).toEqual([]);
    expect(updated.laws).toEqual(stage.laws);
});

/** После смены домена в упражнение не попадают умения и ограничения из прежнего домена. */
test('смена домена очищает цели прежнего домена', async ({ page }) => {
    // Arrange.
    const newDomain = { ...mockDomains[0], id: 'types', displayName: 'Типы', skills: [], laws: [], concepts: [] };
    const stage = mockCard.stages[0];
    await openSettings(page, {
        ...mockCard, stages: [{ ...stage, skills: [{ name: 'evaluate_expression', kind: 'TARGETED' }] }],
    }, [...mockDomains, newDomain]);

    // Act.
    await page.getByLabel('Домен').selectOption(newDomain.id);
    const saved = page.waitForRequest('**/api/exercise');
    await page.getByRole('button', { name: 'Сохранить', exact: true }).click();

    // Assert.
    expect((await saved).postDataJSON().stages).toEqual([{ ...stage, skills: [], concepts: [], laws: [] }]);
});
