import { API_URL } from "../../appconfig";
import { AnswerResult, ClarificationAnswer, EvaluatedAnswer, TAnswerResult, TEvaluatedAnswer } from "../../types/feedback";
import { Interaction } from "../../types/interaction";
import { Question, TQuestion } from "../../types/question";
import { RequestError } from "../../types/request-error";
import { SupplementaryQuestionRequest, SupplementaryQuestion, SupplementaryFeedback, TSupplementaryQuestion, TSupplementaryFeedback } from "../../types/supplementary-question";
import { ajaxGet, ajaxPost, PromiseEither } from "../../utils/ajax";

export class QuestionController {

    generateQuestionByAttempt(attemptId: number): PromiseEither<RequestError, Question> {
        return ajaxGet(`${API_URL}/api/question/generate?attemptId=${attemptId}`, TQuestion); 
    }

    generateQuestionByMetadata(metadataId: number): PromiseEither<RequestError, Question> {
        return ajaxGet(`${API_URL}/api/question/generateByMetadata?metadataId=${metadataId}`, TQuestion); 
    }

    getQuestion(questionId: number): PromiseEither<RequestError, Question> {
        return ajaxGet(`${API_URL}/api/question?questionId=${questionId}`, TQuestion);
    }

    generateSupplementaryQuestion(questionRequest: SupplementaryQuestionRequest): PromiseEither<RequestError, SupplementaryQuestion> {
        return ajaxPost(`${API_URL}/api/question/generateSupplementaryQuestion`, questionRequest, TSupplementaryQuestion);
    }

    generateNextCorrectAnswer(questionId: number): PromiseEither<RequestError, EvaluatedAnswer> {
        return ajaxGet(`${API_URL}/api/question/generateNextCorrectAnswer?questionId=${questionId}`, TEvaluatedAnswer);
    }

    addQuestionAnswer(interaction: Interaction): PromiseEither<RequestError, AnswerResult> {
        return ajaxPost(`${API_URL}/api/question/addQuestionAnswer`, interaction, TAnswerResult);
    }
    
    answerClarification(answer: ClarificationAnswer): PromiseEither<RequestError, EvaluatedAnswer> {
        return ajaxPost(`${API_URL}/api/question/answerClarification`, answer, TEvaluatedAnswer);
    }

    addSupplementaryQuestionAnswer(interaction: Interaction): PromiseEither<RequestError, SupplementaryFeedback> {
        return ajaxPost(`${API_URL}/api/question/addSupplementaryQuestionAnswer`, interaction, TSupplementaryFeedback);
    }
}
