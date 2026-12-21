import { observer } from 'mobx-react';
import * as React from 'react';
import { Badge } from 'react-bootstrap';
import { Pagination } from './pagination';
import { getExerciseStore } from "../../stores/exercise-store";
import { useTranslation } from "react-i18next";
import { Header } from '../common/header';
import { useCurrentUser } from '../../hooks/session-context';

export const ExerciseHeader = observer(() => {
    const exerciseStore = getExerciseStore();
    const { t } = useTranslation();
    const user = useCurrentUser();
    const { currentAttempt, exercise, currentQuestion } = exerciseStore;

    /*
    const onLangClicked = useCallback(() => {
        const currentLang = user?.language;
        const newLang = currentLang === "RU" ? "EN" : "RU";
        session.changeLanguage(newLang);
    }, [session, user]);
    */

    if (!currentAttempt || !exercise || !user) {
        return null;
    }
    const currentQuestionIdx = currentAttempt.questionIds.findIndex(id => currentQuestion.question?.questionId === id);
    const questionTitle = currentQuestionIdx !== -1 ? t('question_header', { questionNumber: currentQuestionIdx + 1 }) : '';

    return (
        <Header
            crumbs={questionTitle ? [{ label: questionTitle }] : []}
            pagination={<>
                {exercise.options.supplementaryQuestionsEnabled && currentAttempt.grade != null && (
                    <Badge className="comp-ph-feedback-grade" bg="primary">{t('grade_feeback')}: {currentAttempt.grade}</Badge>
                )}
                <Pagination />
            </>}
            languageHint={t('language_header')}
            language={user.language}
            userHint={t('signedin_as_header')}
            user={user.displayName}
            onLanguageClicked={null/*onLangClicked*/}
            logoutLabel={!user?.permissions.isLtiMode ? t('logout_header') : null}
        />
    );
});
