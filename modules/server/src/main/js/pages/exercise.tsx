import { observer } from "mobx-react";
import React, { useCallback, useEffect } from "react";
import { Alert } from "react-bootstrap";
import { useTranslation } from "react-i18next";
import DebugButton from "../components/common/debug";
import { InlineError } from "../components/common/errors";
import { LoadingWrapper } from "../components/common/loader";
import { Modal } from "../components/common/modal";
import { Optional } from "../components/common/optional";
import { CurrentQuestion } from "../components/exercise/current-question";
import { GradeBadge } from "../components/exercise/feedback";
import { GenerateNextAnswerBtn } from "../components/exercise/generate-next-answer-btn";
import { GenerateNextQuestionBtn } from "../components/exercise/generate-next-question-btn";
import { ExerciseHeader } from "../components/exercise/header";
import { SurveyComponent } from "../components/exercise/survey";
import tourSteps from "../data/introduction-tour";
import { getExerciseStore } from "../stores/exercise-store";
import { Survey } from "../types/survey";
import { TourLauncher } from "../utils/TourLauncher";
import { TourProvider } from "../utils/TourProvider";

export const Exercise = observer(() => {
    const exerciseStore = getExerciseStore();
    const { exerciseState, setExerciseState, storeState:excerciseStoreState, currentQuestion, survey } = exerciseStore;
    const { t } = useTranslation();

    const loadQuestion = useCallback(async () => {
        const attempt = exerciseStore.currentAttempt;
        if (!attempt || exerciseStore.storeState.tag === 'ERROR') {
            setExerciseState('LAUNCH_ERROR');
            return;
        }

        setExerciseState(attempt.status === 'INCOMPLETE' ? 'EXERCISE' : 'COMPLETED');

        const questionId = attempt.questionIds.at(-1);
        if (questionId != null) {
            await exerciseStore.currentQuestion.loadQuestion(questionId);
        } else if (attempt.status === 'INCOMPLETE') {
            await exerciseStore.generateQuestion();
        }
    }, [exerciseStore, setExerciseState]);

    const createAttemptAndLoadQuestion = useCallback(async () => {
        setExerciseState('INITIAL');
        await exerciseStore.createExerciseAttempt();
        await loadQuestion();
    }, [exerciseStore, setExerciseState, loadQuestion]);

    // on first render
    useEffect(() => {
        (async () => {
            if (exerciseState === 'LAUNCH_ERROR' || exerciseStore.currentQuestion.question)
                return;

            await exerciseStore.loadExercise();
            if (!exerciseStore.exercise) {
                setExerciseState('LAUNCH_ERROR');
                return;
            }

            const attemptId = exerciseStore.currentAttemptId;
            if (exerciseStore.isDebug) {
                await exerciseStore.createDebugExerciseAttempt();
            } else if (attemptId && Number.isInteger(attemptId)) {
                await exerciseStore.loadExerciseAttempt(attemptId);
            } else {
                if (!exerciseStore.exercise.options.forceNewAttemptCreationEnabled) {
                    const found = await exerciseStore.loadExistingExerciseAttempt();
                    if (found === undefined) {
                        setExerciseState('LAUNCH_ERROR');
                        return;
                    }
                    if (found) {
                        setExerciseState('MODAL');
                        return;
                    }
                }
                await createAttemptAndLoadQuestion();
                return;
            }
            await loadQuestion();
        })()
        // startup sequence: runs once, on mount
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, []);

    const onSurveyAnswered = useCallback((survey: Survey, questionId: number, answers: Record<number, string>) => {
        exerciseStore.setSurveyAnswers(questionId, answers);
    }, [exerciseStore]);

    return (
      <TourProvider steps={tourSteps}>
        <TourLauncher />
        <div
          className={
            `compph-exercise${exerciseStore.isDebug ? ' compph-exercise--debug' : ''}`
          }
        >
          <LoadingWrapper
            isLoading={
              exerciseStore.isExerciseLoading === true ||
              exerciseState === 'INITIAL'
            }
          >
            <Optional
              isVisible={
                exerciseState === 'EXERCISE' || exerciseState === 'COMPLETED'
              }
            >
              <ExerciseHeader />
              <div className='mt-5 position-relative comp-ph-exercise-body'>
                <CurrentQuestion />
                {survey != null && currentQuestion.question &&
                  (exerciseStore.currentQuestion.questionState ===
                    'COMPLETED' ||
                    exerciseState === 'COMPLETED') && (
                    <div className='mt-2'>
                      <SurveyComponent
                        questionId={
                          exerciseStore.currentQuestion.question?.questionId ??
                          -1
                        }
                        survey={survey!.survey}
                        enabledSurveyQuestions={exerciseStore.ensureQuestionSurveyExists(
                          currentQuestion.question?.questionId ?? -1
                        )}
                        value={
                          survey!.questions[
                            exerciseStore.currentQuestion.question
                              ?.questionId ?? -1
                          ]?.results
                        }
                        onAnswersSended={onSurveyAnswered}
                        isCompleted={
                          survey.questions[
                            exerciseStore.currentQuestion.question
                              ?.questionId ?? -1
                          ]?.status === 'COMPLETED'
                        }
                      />
                    </div>
                  )}
                <Optional isVisible={exerciseState === 'EXERCISE'}>
                  <Optional
                    isVisible={
                      exerciseStore.currentQuestion.questionState === 'LOADED'
                    }
                  >
                    <div className='mt-3'>
                      {exerciseStore.exercise?.options
                        .correctAnswerGenerationEnabled && (
                        <GenerateNextAnswerBtn
                          store={exerciseStore.currentQuestion}
                        />
                      )}
                    </div>
                  </Optional>
                  <Optional
                    isVisible={
                      (survey == null &&
                        (exerciseStore.exercise?.options
                          .newQuestionGenerationEnabled ||
                          exerciseStore.currentQuestion.questionState ===
                            'COMPLETED')) ||
                      (survey != null &&
                        survey.questions[
                          exerciseStore.currentQuestion.question?.questionId ??
                            -1
                        ]?.status === 'COMPLETED')
                    }
                  >
                    <div className='mt-2'>
                      <GenerateNextQuestionBtn />
                    </div>
                  </Optional>
                </Optional>
                <Optional isVisible={exerciseState === 'COMPLETED'}>
                  <div className='mt-3'>
                    <Alert variant={'success'}>
                      <span>{t('exercise_completed')!}</span>{' '}
                      {exerciseStore.exercise?.options.supplementaryQuestionsEnabled && exerciseStore.currentAttempt?.finalGrade != null &&
                        <GradeBadge grade={exerciseStore.currentAttempt.finalGrade} />}
                    </Alert>
                  </div>
                </Optional>
                <Optional
                  isVisible={
                    (exerciseStore.exercise?.options.debugButtonEnabled ??
                      false) &&
                    currentQuestion.question !== undefined
                  }
                >
                  <DebugButton
                    metadataId={
                      currentQuestion.question?.questionMetadataId ?? -1
                    }
                    attemptId={exerciseStore.currentAttempt?.attemptId}
                  />
                </Optional>
              </div>
            </Optional>
            <Optional isVisible={exerciseState === 'MODAL'}>
              <Modal
                type={'DIALOG'}
                title={t('foundExisitingAttempt_title')}
                primaryBtnTitle={t('foundExisitingAttempt_continueattempt')}
                handlePrimaryBtnClicked={loadQuestion}
                secondaryBtnTitle={t('foundExisitingAttempt_newattempt')}
                handleSecondaryBtnClicked={createAttemptAndLoadQuestion}
              >
                <p>{t('foundExisitingAttempt_descr')}?</p>
              </Modal>
            </Optional>
          </LoadingWrapper>
          {excerciseStoreState.tag === 'ERROR' && (
            <div className='mt-2'>
              <InlineError error={excerciseStoreState.error} />
            </div>
          )}
        </div>
      </TourProvider>
    );
})
