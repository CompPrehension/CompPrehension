import * as E from "fp-ts/lib/Either";
import { makeAutoObservable, toJS } from "mobx";
import { questionController } from "../controllers";
import { Answer } from "../types/answer";
import { AnswerResult, Clarification, ClarificationChoice, EvaluatedAnswer, Feedback } from "../types/feedback";
import { Question } from "../types/question";
import { RequestError } from "../types/request-error";
import { PromiseEither } from "../utils/ajax";
import { notifications } from "./notifications-store";
import { SupplementaryQuestionStore } from "./sup-question-store";

/**
 * Store question data
 */
export class QuestionStore {
    isFeedbackVisible: boolean = true;
    feedback?: Feedback = undefined;
    /**
     * Evaluation of an answer that waits for the student to name the reason behind it. Knowing whether the answer
     * is right would bias the choice, so nothing of the evaluation is shown or applied until then.
     */
    clarification?: Clarification = undefined;
    question?: Question = undefined;
    lastAnswer: ReadonlyArray<Answer> = [];
    supplementaryQuestion?: SupplementaryQuestionStore;
    questionState: 'INITIAL' | 'LOADING' | 'LOADED' | 'ANSWER_EVALUATING' | 'COMPLETED' = 'INITIAL';
    storeState: { tag: 'VALID' } | { tag: 'ERROR', error: RequestError, } = { tag: 'VALID' };

    constructor(
        private readonly isAttemptClosed: () => boolean = () => false,
        private readonly onEvaluated?: (result: EvaluatedAnswer) => void,
    ) {
        makeAutoObservable(this);
    }

    get isRequestPending() {
        return this.questionState === 'ANSWER_EVALUATING' || this.questionState === 'LOADING';
    }

    /** The student answers the clarifying question before going on with the question. */
    get isQuestionFreezed() {
        return !!this.clarification || this.isRequestPending || this.isAttemptClosed();
    }

    private onQuestionLoaded = (question: Question) => {
        // add question id to answers
        if (question.options.requireContext) {
            // regex searchs all tags with id='answer_id' and prepends them with question id
            const allMatches = question.text.matchAll(/(<\w.*?\sid\s*?=(['"]))\s*(answer_(\d+?))\2(.*?>)/igm);
            [...allMatches].forEach((match, matchIdx) => {
                question.text = question.text.replace(
                    match[0],
                    `${match[1]}question_${question.questionId}_${match[3]}_${matchIdx}${match[2]} data-answer-id='${match[4]}' ${match[5]}`
                )
            })
        }

        this.question = question;
        this.supplementaryQuestion = new SupplementaryQuestionStore(question.questionId);
        const result = question.feedback;
        this.feedback = result && 'isCorrect' in result ? result : undefined;
        this.clarification = result && 'clarification' in result && !this.isAttemptClosed() ? result.clarification : undefined;
        this.isFeedbackVisible = true;
        this.lastAnswer = question.responses ?? [];
        this.setQuestionState(this.feedback?.stepsLeft === 0 ? 'COMPLETED' : 'LOADED');
    }

    private applyResult(result: AnswerResult) {
        this.isFeedbackVisible = true;
        if ('clarification' in result) {
            this.clarification = result.clarification;
            this.setQuestionState('LOADED');
            return;
        }

        this.clarification = undefined;
        this.feedback = result.feedback;
        this.lastAnswer = result.feedback.correctAnswers ?? this.lastAnswer;
        this.setQuestionState(result.feedback.stepsLeft === 0 ? 'COMPLETED' : 'LOADED');
        this.onEvaluated?.(result);
    }

    private setQuestionState = (newState: QuestionStore['questionState']) => {
        if (this.questionState !== newState)
            this.questionState = newState;
    }

    private setValidStoreState = () => {
        if (this.storeState.tag !== 'VALID') {
            this.storeState = { tag: 'VALID' };
        }
    }

    private setErrorStoreState = (error: RequestError) => {
        this.storeState = { tag: 'ERROR', error: error };
    }

    loadQuestion = (questionId: number) =>
        this.requestQuestion(() => questionController.getQuestion(questionId));

    generateQuestion = (attemptId: number) =>
        this.requestQuestion(() => questionController.generateQuestionByAttempt(attemptId));

    generateQuestionByMetadata = (metadataId: number) =>
        this.requestQuestion(() => questionController.generateQuestionByMetadata(metadataId));

    private async requestQuestion(request: () => PromiseEither<RequestError, Question>) {
        if (this.isRequestPending) {
            return;
        }
        const previousState = this.questionState;
        this.setValidStoreState();
        this.setQuestionState('LOADING');
        const result = await request();
        if (E.isLeft(result)) {
            this.setQuestionState(previousState);
            this.setErrorStoreState(result.left);
            return;
        }
        this.onQuestionLoaded(result.right);
        return result.right.questionId;
    }

    generateNextCorrectAnswer = async () => {
        const { question } = this;
        if (!question || this.isQuestionFreezed) {
            return;
        }
        await this.requestFeedback(() => questionController.generateNextCorrectAnswer(question.questionId));
    }

    answerClarification = async (choice: ClarificationChoice) => {
        const { question, clarification } = this;
        if (!question || !clarification || this.isRequestPending || this.isAttemptClosed()) {
            return;
        }
        const submitted = await this.requestFeedback(() => questionController.answerClarification({
            questionId: question.questionId,
            interactionId: clarification.interactionId,
            ...choice,
        }));
        if (!submitted && this.storeState.tag === 'ERROR' && this.storeState.error.status === 409) {
            // Another tab may already have answered this clarification.
            notifications.handled(this.storeState.error);
            await this.loadQuestion(question.questionId);
        }
    }

    private async requestFeedback(request: () => PromiseEither<RequestError, AnswerResult>): Promise<boolean> {
        this.setValidStoreState();
        this.setQuestionState('ANSWER_EVALUATING');
        try {
            const result = await request();
            if (E.isRight(result)) {
                this.applyResult(result.right);
                return true;
            }
            this.setErrorStoreState(result.left);
        } catch (error: unknown) {
            // rollback asnwer if found unexpected error
            this.setErrorStoreState({ message: error instanceof Error ? error.message : String(error) });
        }
        this.setQuestionState('LOADED');
        return false;
    }

    setFullAnswer = async (fullAnswer: Answer[]) => {
        const { question, lastAnswer } = this;
        if (!question || this.isQuestionFreezed || !this.isAnswerChanged(fullAnswer)) {
            return false;
        }
        this.lastAnswer = fullAnswer;
        const submitted = await this.requestFeedback(() => questionController.addQuestionAnswer({
            questionId: question.questionId,
            answers: toJS(fullAnswer),
        }));
        if (!submitted) {
            this.lastAnswer = lastAnswer;
        }
        return submitted;
    }

    isAnswerChanged = (newAnswer: Answer[]): boolean => {
        const { lastAnswer, question } = this;
        if (!question) {
            throw new Error('no question');
        }

        const answersHistoryRaw = lastAnswer.map(x => x.answer);
        const newHistoryRaw = newAnswer.map(x => x.answer);

        switch(question.type) {
            case 'ORDER':
                // for ordering question type we must consider the order
                return newHistoryRaw.length !== answersHistoryRaw.length || JSON.stringify(newHistoryRaw) !== JSON.stringify(answersHistoryRaw);
            case 'MATCHING':
            case 'MULTI_CHOICE':
            case 'SINGLE_CHOICE':
                // for other questions we can ignore the order
                return newHistoryRaw.length !== answersHistoryRaw.length || JSON.stringify(newHistoryRaw.sort()) !== JSON.stringify(answersHistoryRaw.sort());
        }
    }
}
