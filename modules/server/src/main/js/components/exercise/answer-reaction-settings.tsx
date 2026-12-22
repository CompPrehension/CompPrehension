import React from "react";
import { Form } from "react-bootstrap";
import { useTranslation } from "react-i18next";
import { AnswerReaction } from "../../types/exercise-options";

type Props = {
    value: AnswerReaction,
    onChange: (reaction: AnswerReaction) => void,
}

export function AnswerReactionSettings({ value, onChange }: Props) {
    const { t } = useTranslation();
    const correct = value.correctAnswerClarification;

    return (
        <fieldset className="mb-3">
            <legend className="fs-6 fw-bold">{t('exercisesettings_answerReaction')}</legend>
            <div className="ps-3 border-start">
                <Form.Group className="mb-2" controlId="reasoningSelection">
                    <Form.Label>{t('exercisesettings_reasoningSelection')}</Form.Label>
                    <Form.Select value={value.reasoningSelection} onChange={e =>
                        onChange({ ...value, reasoningSelection: e.target.value as AnswerReaction['reasoningSelection'] })}>
                        <option value="FEWEST_ERRORS">{t('exercisesettings_fewestErrors')}</option>
                        <option value="ALL">{t('exercisesettings_allReasonings')}</option>
                    </Form.Select>
                </Form.Group>
                <Form.Group className="mb-2" controlId="wrongAnswerClarification">
                    <Form.Label>{t('exercisesettings_wrongAnswerClarification')}</Form.Label>
                    <Form.Select value={value.wrongAnswerClarification} onChange={e =>
                        onChange({ ...value, wrongAnswerClarification: e.target.value as AnswerReaction['wrongAnswerClarification'] })}>
                        <option value="WHEN_AMBIGUOUS">{t('exercisesettings_whenAmbiguous')}</option>
                        <option value="ALWAYS">{t('exercisesettings_whenReasonAvailable')}</option>
                    </Form.Select>
                </Form.Group>
                <Form.Group className="mb-2" controlId="correctAnswerClarification">
                    <Form.Label>{t('exercisesettings_correctAnswerClarification')}</Form.Label>
                    <Form.Select value={correct.mode} onChange={e =>
                        onChange({ ...value, correctAnswerClarification: { ...correct, mode: e.target.value as typeof correct.mode } })}>
                        <option value="NEVER">{t('exercisesettings_neverClarify')}</option>
                        <option value="ALWAYS">{t('exercisesettings_alwaysClarify')}</option>
                        <option value="UNTIL_STREAK">{t('exercisesettings_untilStreak')}</option>
                    </Form.Select>
                </Form.Group>
                {correct.mode === 'UNTIL_STREAK' &&
                    <Form.Group controlId="streakLength">
                        <Form.Label>{t('exercisesettings_streakLength')}</Form.Label>
                        <Form.Control type="number" min={1} max={2147483647} step={1} required
                            defaultValue={correct.streakLength} onChange={e => {
                                if (e.currentTarget.validity.valid)
                                    onChange({ ...value, correctAnswerClarification: { ...correct, streakLength: +e.currentTarget.value } });
                            }} />
                    </Form.Group>}
            </div>
        </fieldset>
    );
}
