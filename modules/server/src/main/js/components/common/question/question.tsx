import {absurd} from "fp-ts/lib/function";
import {observer} from "mobx-react";
import React from "react";
import {API_URL} from "../../../appconfig";
import {Answer} from "../../../types/answer";
import {Feedback} from "../../../types/feedback";
import {Question} from "../../../types/question"
import {MatchingQuestionComponent} from "./matching-question";
import {MultiChoiceQuestionComponent} from "./multi-choice-question";
import {OrderQuestionComponent} from "./order-question";
import {SingleChoiceQuestionComponent} from "./single-choice-question";
import {SolutionTraceComponent} from "./solution-trace";
import "remixicon/fonts/remixicon.css";

type QuestionComponentProps = {
    question: Question,
    getFeedback: () => Feedback | undefined,
    isFeedbackLoading: boolean,
    isQuestionFreezed: boolean,
    answers: Answer[],
    getAnswers: () => Answer[],
    onChanged: (x: Answer[]) => void,
}

export const QuestionComponent = observer((props: QuestionComponentProps) => {
    const { question, answers, onChanged, getAnswers, getFeedback, isFeedbackLoading, isQuestionFreezed } = props;
    let questonComponent: React.JSX.Element;
    switch(question.type) {
        case 'MATCHING':                
            questonComponent = <MatchingQuestionComponent question={question} onChanged={onChanged} answers={answers} getAnswers={getAnswers} getFeedback={getFeedback}/>;
            break;
        case 'MULTI_CHOICE':
            questonComponent = <MultiChoiceQuestionComponent question={question} onChanged={onChanged} answers={answers} getAnswers={getAnswers} getFeedback={getFeedback}/>;
            break;
        case 'SINGLE_CHOICE':
            questonComponent = <SingleChoiceQuestionComponent question={question} onChanged={onChanged} answers={answers} getAnswers={getAnswers}/>;
            break;
        case 'ORDER':
            questonComponent = <OrderQuestionComponent question={question} onChanged={onChanged} answers={answers} getAnswers={getAnswers} getFeedback={getFeedback}/>;
            break;
        default:
            // compile-time checking whether the question has `never` type 
            // to ensure that all case branches have been processed
            return absurd<React.JSX.Element>(question);
    }

    const wrapperClassName = [
        "comp-ph-question comp-ph-question-wrapper",
        getFeedback()?.stepsLeft === 0 && "comp-ph-question-wrapper--finished" || "",
        isFeedbackLoading && "comp-ph-question-wrapper--loading-feedback" || "",
        isQuestionFreezed && "comp-ph-question-wrapper--freezed" || "",
    ].join(' ');

    // Until the first answer is accepted the trace comes with the question, afterwards with the feedback.
    const trace = getFeedback()?.trace ?? (getAnswers().length === 0 || isQuestionFreezed ? question.initialTrace : null);

    return (
        <fieldset className={wrapperClassName} disabled={isQuestionFreezed || isFeedbackLoading}>
            {question.hasDomainStyle && (
                <link rel="stylesheet" href={`${API_URL}/api/domains/${encodeURIComponent(question.domainId)}/question-style`} />
            )}
            {questonComponent}
            {question.options.showTrace && <SolutionTraceComponent trace={trace} />}
        </fieldset>
    );
})
