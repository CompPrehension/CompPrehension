import type { Answer } from '../types/answer';
import type { MatchingQuestion } from '../types/question';
import type { SupplementaryFeedback } from '../types/supplementary-question';

const statements = [
    { position: 2, operator: '.', isTrue: true },
    { position: 4, operator: '?:', isTrue: false },
    { position: 5, operator: '~', isTrue: true },
    { position: 7, operator: '.', isTrue: true },
    { position: 9, operator: '&amp;', isTrue: true },
    { position: 13, operator: '.', isTrue: false },
    { position: 15, operator: '&gt;&gt;', isTrue: false },
];

export const expressionFollowUp: MatchingQuestion = {
    type: 'MATCHING',
    questionId: 101,
    questionMetadataId: -1,
    domainId: 'expression_dt',
    hasDomainStyle: false,
    text: 'В выражении <code>a.b ? ~c.d &amp; e : f.g &gt;&gt; h</code> уже вычислено только условие ' +
        '<code>a.b</code>, и оно ложно. Отметьте, верно ли каждое утверждение.',
    answers: statements.map(({ position, operator }) => ({
        id: position,
        text: `оператор <code>${operator}</code> на позиции ${position} не мешает закончить вычисление выражения`,
    })),
    groups: [{ id: 1, text: 'Верно' }, { id: 0, text: 'Неверно' }],
    options: { requireContext: false, showSupplementaryQuestions: false, displayMode: 'combobox', multipleSelectionEnabled: true },
    responses: [],
    feedback: null,
};

export function gradeExpressionFollowUp(answers: Answer[]): SupplementaryFeedback {
    const correct = answers.length === statements.length && statements.every(({ position, isTrue }) =>
        answers.some(({ answer: [id, group] }) => id === position && group === Number(isTrue)));
    return {
        action: 'FINISH',
        message: {
            type: correct ? 'SUCCESS' : 'ERROR',
            message: correct ? 'Все утверждения оценены верно.' :
                'Условие уже вычислено и ложно. Осталось вычислить <code>f.g &gt;&gt; h</code> и получить результат условного оператора.',
            knowledge: [],
        },
    };
}
