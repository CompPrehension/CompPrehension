import { observer } from "mobx-react";
import React from "react";
import { Alert, Button } from "react-bootstrap";
import { useTranslation } from "react-i18next";
import { QuestionStore } from "../../stores/question-store";

type ClarificationProps = {
    store: QuestionStore,
}

/** Asks why the student chose an answer that several hypotheses explain; the question stays frozen until then. */
export const Clarification = observer(({ store }: ClarificationProps) => {
    const { t } = useTranslation();
    const { clarification } = store;
    const sending = store.isRequestPending;

    if (clarification) {
        return (
            <Alert variant='warning' className='comp-ph-clarification'>
                <div className='mb-2 fw-semibold' dangerouslySetInnerHTML={{ __html: clarification.prompt }}></div>
                <div className='d-flex flex-column align-items-start gap-2'>
                    {clarification.options.map(option =>
                        <Button key={option.id} variant='outline-dark' size='sm' className='text-start'
                                disabled={sending}
                                onClick={() => store.answerClarification({ skip: false, option: option.id })}>
                            <div dangerouslySetInnerHTML={{ __html: option.reason }}></div>
                        </Button>
                    )}
                    <div className='d-flex flex-wrap gap-2'>
                        <Button variant='outline-secondary' size='sm' disabled={sending}
                                onClick={() => store.answerClarification({ skip: false, option: null })}>
                            {t('clarification_other_reason')}
                        </Button>
                        <Button variant='link' className='text-dark' size='sm' disabled={sending}
                                onClick={() => store.answerClarification({ skip: true, option: null })}>
                            {t('clarification_skip')}
                        </Button>
                    </div>
                </div>
            </Alert>
        );
    }

    return null;
});
