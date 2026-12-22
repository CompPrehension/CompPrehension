import React, {useCallback, useEffect, useMemo, useState} from "react";
import {
    Domain,
    DomainConcept,
    DomainLaw,
    DomainSkill,
    ExerciseCardConcept,
    ExerciseCardConceptKind,
    ExerciseCardLaw,
    ExerciseCardSkill,
    Strategy
} from "../types/exercise-settings";
import {ExerciseCardViewModel, ExerciseSettingsStore, ExerciseStageStore} from "../stores/exercise-settings-store";
import {observer} from "mobx-react";
import {ToggleSwitch} from "../components/common/toggle";
import {Button, Dropdown, Form} from "react-bootstrap";
import {Link, useNavigate} from 'react-router';
import { InlineError, LoadFailure } from "../components/common/errors";
import {Loader, LoadingWrapper} from "../components/common/loader";
import {useTranslation} from "react-i18next";
import {PageLayout} from "../components/common/page-layout";
import { API_URL } from "../appconfig";
import { useCurrentUser } from "../hooks/session-context";
import { useCourseId } from "../hooks/use-course-id";
import { ExerciseRowBadge } from "../components/exercise/exercise-row-badge";
import { DeleteGlobalExerciseModal } from "../components/exercise/delete-global-exercise-modal";
import { ImportFromGlobalModal } from "../components/exercise/import-from-global-modal";
import { AnswerReactionSettings } from "../components/exercise/answer-reaction-settings";
import { RequestError } from "../types/request-error";

export const ExerciseSettings = observer(() => {
    const [exerciseStore] = useState(() => new ExerciseSettingsStore());
    const { t } = useTranslation();
    const user = useCurrentUser();
    const courseId = useCourseId();
    const navigate = useNavigate();
    const [showImportModal, setShowImportModal] = useState(false);
    const canCreate = exerciseStore.permissions.canCreateExercise;
    const { canImportInherit, canImportClone } = exerciseStore.permissions;
    const canImport = courseId != null && (canImportInherit || canImportClone);
    useEffect(() => {
        (async () => {
            await exerciseStore.loadExercises(courseId);

            const currentExercise = new URL(window.location.href).searchParams.get("exerciseId");
            if (currentExercise) {
                await exerciseStore.loadExercise(Number.parseInt(currentExercise));
            }
        })()
    }, [courseId, exerciseStore]);

    const onNewExerciseClicked = useCallback(() => {
        (async () => {
            await exerciseStore.createNewExecise();
        })()
    }, [exerciseStore]);

    const onExerciseImported = async (importedExerciseId: number) => {
        navigate(`?exerciseId=${importedExerciseId}&courseId=${courseId}`);
        await exerciseStore.loadImportedExercise(importedExerciseId);
    };

    // 'NONE' is also the state after a failed load, so only 'LOADING' means the data is on its way
    const isLoading = exerciseStore.exercisesLoadStatus === 'LOADING';

    const canOpenGlobalPool = user != null && user.permissions.canViewGlobalPool && courseId != null;

    const parent = courseId != null
        ? { label: t('course_page_title', { id: courseId }), to: `/pages/course?courseId=${courseId}` }
        : { label: t('globalPool_page_title'), to: '/pages/global-pool' };

    return (
        <PageLayout title={t('exercisesettings_title')} parent={parent}>
            <LoadingWrapper isLoading={isLoading}>
                <div className="flex-xl-nowrap row">
                    <div className="col-xl-3 col-md-3 col-12 d-flex flex-column">
                        {canCreate && <Button variant="primary" className="mb-3" onClick={onNewExerciseClicked}>{t('exercisesettings_createNew')}</Button>}
                        {(canImport || canOpenGlobalPool) && (
                            <Dropdown className="mb-3">
                                <Dropdown.Toggle variant="outline-secondary" className="w-100">
                                    {t('exercisesettings_globalPoolMenu')}
                                </Dropdown.Toggle>
                                <Dropdown.Menu className="w-100">
                                    {canImport && (
                                        <Dropdown.Item className="text-wrap" onClick={() => setShowImportModal(true)}>
                                            {t('course_page_importBtn')}
                                        </Dropdown.Item>
                                    )}
                                    {canOpenGlobalPool && (
                                        <Dropdown.Item className="text-wrap" onClick={() => window.open(`${window.location.origin}/pages/global-pool`, '_blank')?.focus()}>
                                            {t('exercisesettings_openGlobalPool')}
                                        </Dropdown.Item>
                                    )}
                                </Dropdown.Menu>
                            </Dropdown>
                        )}
                        <div className="list-group">
                            {exerciseStore.exercises?.map(e =>
                                <Link key={e.id}
                                      className={`list-group-item ${e.id === exerciseStore.currentCard?.id && "active" || ""}`}
                                      to={`?exerciseId=${e.id}${courseId != null ? `&courseId=${courseId}` : ''}`}
                                      onClick={() => exerciseStore.loadExercise(e.id)}
                                      title={e.name} >
                                    {e.name.length > 22 ? `${e.name.substring(0, 22)}...` : e.name}
                                </Link>
                            )}
                        </div>
                    </div>
                    <div className="col-xl-9 col-md-9 col-12">
                        {exerciseStore.storeState.tag === 'ERROR' &&
                            <LoadFailure error={exerciseStore.storeState.error} />}
                        <LoadingWrapper isLoading={exerciseStore.exercisesLoadStatus === 'EXERCISELOADING'}>
                            <ExerciseCardElement
                                key={exerciseStore.currentCard?.id}
                                store={exerciseStore}
                                card={exerciseStore.currentCard}
                                domains={exerciseStore.domains ?? []}
                                backends={exerciseStore.backends ?? []}
                                strategies={exerciseStore.strategies ?? []}
                            />
                        </LoadingWrapper>
                    </div>
                </div>
                {canImport && showImportModal && courseId != null && (
                    <ImportFromGlobalModal
                        courseId={courseId}
                        canInherit={canImportInherit}
                        canClone={canImportClone}
                        onClose={() => setShowImportModal(false)}
                        onImported={onExerciseImported} />
                )}
            </LoadingWrapper>
        </PageLayout>
    );
})


type ExerciseCardElementProps = {
    store: ExerciseSettingsStore,
    card?: ExerciseCardViewModel | null,
    domains: Domain[],
    backends: string[],
    strategies: Strategy[],
}

const ExerciseCardElement = observer((props: ExerciseCardElementProps) => {
    const { card, domains, strategies, store } = props;
    const { t } = useTranslation();
    const [saving, setSaving] = useState(false);
    const [saveError, setSaveError] = useState<RequestError | null>(null);

    if (card == null)
        return (<div>{t('exercisesettings_noExerciseSelected')}</div>);

    const currentDomain = domains.find(z => z.id === card.domainId);
    const grading = store.gradingStrategies.find(s => s.id === card.options.gradingStrategyId);
    const stageDomainLaws = currentDomain?.laws
        .filter(l => l.targetEnabled);
    const stageDomainConcepts = currentDomain?.concepts
        .filter(l => l.targetEnabled);
    const stageDomainSkills = currentDomain?.skills
    const cardLaws = card.stages[0].laws.reduce((acc, i) => (acc[i.name] = i, acc), {} as Record<string, ExerciseCardLaw>);
    const cardConcepts = card.stages[0].concepts.reduce((acc, i) => (acc[i.name] = i, acc), {} as Record<string, ExerciseCardConcept>);
    const sharedDomainLaws = currentDomain?.laws
        .filter(l => !l.targetEnabled);
    const sharedDomainConcepts = currentDomain?.concepts
        .filter(c => !c.targetEnabled);
    const sharedDomainSkills : DomainSkill[] = []; // TODO: temporarily disabled due to missing flags in domain skills
    const linkType = store.cardLinkType;
    const canEdit = card.permissions.canEdit;
    const exerciseUrl = `/pages/exercise?exerciseId=${card.id}${store.courseId != null ? `&courseId=${store.courseId}` : ''}`;
    const save = async (event: React.FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        if (!canEdit || saving)
            return;

        const open = (event.nativeEvent as SubmitEvent).submitter?.id === 'save-and-open';
        setSaving(true);
        setSaveError(null);
        const error = await store.saveCard(card);
        if (!error) {
            if (open && store.currentCard === card)
                window.open(exerciseUrl, '_blank')?.focus();
            await store.refreshExerciseList();
        }
        setSaving(false);
        setSaveError(error);
    };

    return (
        <div>
            <ExerciseModeBar store={store} linkType={linkType} courseId={store.courseId} />
            <fieldset disabled={!canEdit || saving} style={!canEdit || saving ? { pointerEvents: 'none', opacity: 0.65 } : undefined}>
            <form className="exercise-settings-form" id="exercise-settings" onSubmit={save}>
                <div className="mb-3">
                    <label className="fw-bold" htmlFor="exerciseName">{t('exercisesettings_name')}</label>
                    <Form.Control value={card.name} type="text" id="exerciseName" onChange={e => store.setCardName(e.target.value)} />
                </div>
                <div className="mb-3">
                    <label className="fw-bold" htmlFor="domainId">{t('exercisesettings_domain')}</label>
                    <Form.Select id="domainId" aria-describedby="domainDescription" value={card.domainId} onChange={e => store.setCardDomain(e.target.value)} title={currentDomain?.displayName}>
                        {domains?.map(d => <option key={d.id} value={d.id} title={d.description ?? d.displayName}>{d.displayName}</option>)}
                    </Form.Select>
                    <small id="domainDescription" className="form-text text-muted">{currentDomain?.description ?? ""}</small>
                </div>
                <div className="mb-3">
                    <label className="fw-bold" htmlFor="gradingStrategyId">{t('exercisesettings_grading')}</label>
                    <Form.Select id="gradingStrategyId" aria-describedby="gradingDescription"
                                 value={card.options.gradingStrategyId}
                                 onChange={event => store.setCardOption('gradingStrategyId', event.target.value)}>
                        {store.gradingStrategies.map(s => <option key={s.id} value={s.id}>{s.displayName}</option>)}
                    </Form.Select>
                    <small id="gradingDescription" className="form-text text-muted">{grading?.description}</small>
                </div>
                <AnswerReactionSettings value={card.options.answerReaction}
                                        onChange={value => store.setCardOption('answerReaction', value)} />

                <div className="mb-3">
                    <label className="fw-bold">{t('exercisesettings_qopt')}</label>
                    <Form.Check type="checkbox"
                                id="forceNewAttemptCreationEnabled"
                                label={t('exercisesettings_qopt_forceAttCreation')}
                                checked={card.options.forceNewAttemptCreationEnabled}
                                onChange={x => store.setCardOption('forceNewAttemptCreationEnabled', x.target.checked)} />
                    <Form.Check type="checkbox"
                                id="correctAnswerGenerationEnabled"
                                label={t('exercisesettings_qopt_genCorAnsw')}
                                checked={card.options.correctAnswerGenerationEnabled}
                                onChange={x => store.setCardOption('correctAnswerGenerationEnabled', x.target.checked)} />
                    <Form.Check type="checkbox"
                                id="newQuestionGenerationEnabled"
                                label={t('exercisesettings_qopt_forceShowGenNextQ')}
                                checked={card.options.newQuestionGenerationEnabled}
                                onChange={x => store.setCardOption('newQuestionGenerationEnabled', x.target.checked)} />
                    <Form.Check type="checkbox"
                                id="supplementaryQuestionsEnabled"
                                label={t('exercisesettings_qopt_supQ')}
                                checked={card.options.supplementaryQuestionsEnabled}
                                onChange={x => store.setCardOption('supplementaryQuestionsEnabled', x.target.checked)} />
                    <Form.Check type="checkbox"
                                id="debugButtonEnabled"
                                label={t('exercisesettings_qopt_debugBtn')}
                                checked={card.options.debugButtonEnabled}
                                onChange={x => store.setCardOption('debugButtonEnabled', x.target.checked)} />
                </div>

                <div className="mb-3">
                    <label className="fw-bold" htmlFor={`maxExpectedConcurrentStudents`}>{t('exercisesettings_max_concurrent_students')}</label>
                    <Form.Control type="number"
                        id={`maxExpectedConcurrentStudents`}
                        value={store.currentCard?.options.maxExpectedConcurrentStudents}
                        onChange={e => store.setCardOption('maxExpectedConcurrentStudents', +e.target.value)} />
                </div>

                <div className="mb-3">
                    <label htmlFor="survOptions" className="fw-bold">{t('exercisesettings_survey')}</label>
                    <div className="input-group mb-3">
                        <div className="input-group-text">
                            <input checked={card.options.surveyOptions?.enabled}
                                type="checkbox"
                                aria-label="Checkbox for following text input"
                                onChange={x => store.setCardSurveyEnabled(x.target.checked)} />
                        </div>
                        <Form.Control id="survOptions"
                            type="text"
                            value={card.options.surveyOptions?.surveyId}
                            aria-label="Text input with checkbox"
                            disabled={!card.options.surveyOptions?.enabled}
                            onChange={x => store.setCardSurveyId(x.target.value)} />
                    </div>
                </div>
                <div className="mb-3">
                    <label htmlFor="exTagsValues" className="fw-bold">{t('exercisesettings_tags')}</label>
                    {currentDomain?.tags.map((t, i) =>
                        <Form.Check key={i}
                            type="checkbox"
                            id={`tag_checkbox_${t}`}
                            label={t}
                            value={t}
                            checked={card.tags.includes(t)}
                            onChange={x => x.target.checked
                                ? store.setCardTags([...new Set([...card.tags, x.target.value])])
                                : store.setCardTags([...card.tags.filter(z => z !== x.target.value)])} />)}
                </div>
                {sharedDomainConcepts?.length
                    && <div className="mb-3">
                        <div>
                            <label className="fw-bold">{t('exercisesettings_commonConcepts')}</label>
                        </div>
                        <div className="row">
                            <div className="col-md-12">
                                <div className="list-group list-group-flush">
                                    <ExerciseConcepts                                        
                                        id="common_concepts"
                                        store={store}
                                        concepts={sharedDomainConcepts}
                                        cardConcepts={cardConcepts}
                                        onChange={(concept, conceptValue, parent) => {
                                            store.setCardCommonConceptValue(concept.name, conceptValue)
                                            if (!parent)
                                                concept.childs.forEach(c => store.setCardCommonConceptValue(c.name, conceptValue));
                                            else
                                                store.setCardCommonConceptValue(parent.name, 'PERMITTED');
                                        }} />
                                </div>
                            </div>
                        </div>
                    </div>
                    || null
                }
                {sharedDomainLaws?.length
                    && <div className="mb-3">
                        <label className="fw-bold">{t('exercisesettings_commonLaws')}</label>
                        <div className="list-group list-group-flush">
                            <ExerciseLaws
                                id="common_laws"
                                store={store}
                                laws={sharedDomainLaws}
                                cardLaws={cardLaws}
                                onChange={(law, lawValue, parent) => {
                                    store.setCardCommonLawValue(law.name, lawValue)
                                    if (!parent)
                                        law.childs.forEach(c => store.setCardCommonLawValue(c.name, lawValue));
                                    else
                                        store.setCardCommonLawValue(parent.name, 'PERMITTED');
                                }}
                            />
                        </div>
                    </div>
                    || null
                }
                {sharedDomainSkills?.length
                    && <div className="mb-3">
                        <label className="fw-bold">{t('exercisesettings_commonSkills')}</label>
                        <div className="list-group list-group-flush">
                            <ExerciseSkills
                                id="common_skills"
                                store={store}
                                skills={sharedDomainSkills}
                                cardSkills={card.stages[0].skills.reduce((acc, i) => (acc[i.name] = i, acc), {} as Record<string, ExerciseCardSkill>)}
                                onChange={(skill, skillValue, parent) => {
                                    store.setCardCommonSkillValue(skill.name, skillValue)
                                    if (!parent)
                                        skill.childs.forEach(c => store.setCardCommonSkillValue(c.name, skillValue));
                                    else
                                        store.setCardCommonSkillValue(parent.name, 'PERMITTED');
                                }}
                            />
                        </div>
                    </div>
                    || null
                }
                <div className="mb-3">
                    <label className="fw-bold mb-2">{t('exercisesettings_stages')}</label>
                    <div className="list-group list-group-flush">
                        {card.stages.map((stage, stageIdx, stages) => 
                            <ExerciseStage
                                key={stage.key}
                                store={store} 
                                stage={stage} 
                                stageIdx={stageIdx}
                                showDeleteBtn={stages.length > 1}
                                strategies={strategies}
                                stageDomainConcepts={stageDomainConcepts}
                                stageDomainSkills={stageDomainSkills}
                                stageDomainLaws={stageDomainLaws} />)
                        }
                    </div>
                </div>
                <div style={{marginTop: "-1rem"}}>
                    <Button variant="success" onClick={() => store.addStage()}>{t('exercisesettings_addStage')}</Button>
                </div>
            </form>
            </fieldset>
            <div className="mt-5">
                {saveError && <InlineError error={saveError} />}
                <div className="d-flex flex-wrap gap-2">
                    {canEdit && <Button type="submit" form="exercise-settings" disabled={saving}>{t('exercisesettings_save')}</Button>}
                    {canEdit && <Button type="submit" form="exercise-settings" disabled={saving} id="save-and-open">{t('exercisesettings_saveNopen')}</Button>}
                    <Button onClick={() => window.open(exerciseUrl, '_blank')?.focus()}>{t('exercisesettings_open')}</Button>
                    {canEdit && <Button onClick={() => window.open(`${exerciseUrl}&debug`, '_blank')?.focus()}>{t('exercisesettings_genDebugAtt')}</Button>}
                </div>
            </div>
        </div>
    );
})

type ExerciseModeBarProps = {
    store: ExerciseSettingsStore,
    linkType: 'global' | 'original' | 'inherited' | 'cloned',
    courseId: number | null,
};

const ExerciseModeBar = observer(({ store, linkType, courseId }: ExerciseModeBarProps) => {
    const { t } = useTranslation();
    const [showDeleteModal, setShowDeleteModal] = useState(false);
    const [busy, setBusy] = useState(false);
    const card = store.currentCard;
    if (!card) return null;

    const { canCloneToCourse, canUnlinkFromCourse, canCopyToGlobalPool, canDelete } = card.permissions;
    const showToolbar = canCloneToCourse || canUnlinkFromCourse || canCopyToGlobalPool || canDelete;

    const onConvertToClone = async () => {
        if (courseId == null) return;
        setBusy(true);
        await store.cloneCurrentToCourse(courseId);
        setBusy(false);
    };

    const onUnlink = async () => {
        if (courseId == null) return;
        setBusy(true);
        await store.unlinkFromCourse(courseId);
        setBusy(false);
    };

    const onCopyToPool = async () => {
        setBusy(true);
        const newId = await store.copyCurrentToPool();
        setBusy(false);
        if (newId != null) {
            window.location.href = `/pages/exercise-settings?exerciseId=${newId}`;
        }
    };

    const onDeleteClick = () => {
        if (card.isPublic) {
            setShowDeleteModal(true);
        } else if (window.confirm(t('exerciseModeBar_confirmDelete'))) {
            store.deleteCurrentExercise();
        }
    };

    const onConfirmGlobalDelete = async () => {
        setShowDeleteModal(false);
        setBusy(true);
        await store.deleteCurrentExercise();
        setBusy(false);
    };

    return (
        <div className="mb-3">
            <div className="mb-2">
                <ExerciseRowBadge linkType={linkType} />
            </div>
            {showToolbar && (
                <div className="btn-toolbar" role="toolbar">
                    <div className="btn-group btn-group-sm flex-wrap" role="group" style={{ gap: '0.25rem' }}>
                        {canCloneToCourse && (
                            <Button variant="warning" disabled={busy} onClick={onConvertToClone}>
                                {t('exerciseModeBar_convertToClone')}
                            </Button>
                        )}
                        {canUnlinkFromCourse && (
                            <Button variant="outline-danger" disabled={busy} onClick={onUnlink}>
                                {t('exerciseModeBar_unlinkFromCourse')}
                            </Button>
                        )}
                        {canCopyToGlobalPool && (
                            <Button variant="info" disabled={busy} onClick={onCopyToPool}>
                                {t('exerciseModeBar_copyToPool')}
                            </Button>
                        )}
                        {canDelete && (
                            <Button variant="danger" disabled={busy} onClick={onDeleteClick}>
                                {t('exerciseModeBar_deleteExercise')}
                            </Button>
                        )}
                    </div>
                </div>
            )}
            {showDeleteModal && (
                <DeleteGlobalExerciseModal
                    exerciseId={card.id}
                    onConfirm={onConfirmGlobalDelete}
                    onCancel={() => setShowDeleteModal(false)} />
            )}
        </div>
    );
});


type ExerciseStageProps = {
    store: ExerciseSettingsStore,
    stage: ExerciseStageStore,    
    stageIdx: number,
    showDeleteBtn?: boolean,
    strategies: Strategy[],
    stageDomainConcepts?: DomainConcept[],
    stageDomainLaws?: DomainLaw[],
    stageDomainSkills?: DomainSkill[],
}
const ExerciseStage = observer((props: ExerciseStageProps) => {
    const { t } = useTranslation();
    const { store, stage, strategies, stageIdx, showDeleteBtn, stageDomainConcepts, stageDomainLaws, stageDomainSkills } = props;
    const strategy = strategies.find(s => s.id === stage.strategyId);
    const card = store.currentCard;
    if (!card)
        throw new Error('card not set');
    const cardConcepts = stage.concepts.reduce((acc, i) => (acc[i.name] = i, acc), {} as Record<string, ExerciseCardConcept>);
    const cardLaws = stage.laws.reduce((acc, i) => (acc[i.name] = i, acc), {} as Record<string, ExerciseCardLaw>);
    const cardSkills = stage.skills.reduce((acc, i) => (acc[i.name] = i, acc), {} as Record<string, ExerciseCardSkill>);

    return (
        <div className="card mb-3">
            <div className="card-body">
                <div className="mb-3" style={{ display: 'flex', justifyContent: 'space-between' }}>
                    <div>{t('exercisesettings_stageN', { stageNumber: stageIdx + 1 })}</div>                                            
                    <div>
                        <span>{t('exercisesettings_questionsInBank')}:&nbsp;</span>
                        {
                            stage.bankLoadingState === 'IN_PROGRESS' || stage.bankSearchResult === null
                                ? <Loader styleOverride={{ width: '1rem', height: '1rem' }} delay={0} />
                                : <span>{`${stage.bankSearchResult.count} (${stage.bankSearchResult?.topRatedCount})`}</span>
                        }
                    </div>
                </div>
                <div className="mb-3">
                    <label className="fw-bold" htmlFor={`strategyId_stage${stageIdx}`}>{t('exercisesettings_strategy')}</label>
                    <Form.Select id={`strategyId_stage${stageIdx}`} aria-describedby={`strategyDescription_stage${stageIdx}`}
                                 value={stage.strategyId} title={strategy?.displayName}
                                 onChange={e => store.setStageStrategy(stageIdx, e.target.value)}>
                        {strategies.map(s => <option key={s.id} value={s.id} title={s.description ?? s.displayName}>{s.displayName}</option>)}
                    </Form.Select>
                    <small id={`strategyDescription_stage${stageIdx}`} className="form-text text-muted">{strategy?.description ?? ""}</small>
                </div>
                <div className="mb-3">
                    <label className="fw-bold" htmlFor={`numberOfQuestions_stage${stageIdx}`}>{t('exercisesettings_stageN_qnumber')}</label>
                    <Form.Control type="number" min={1} max={2147483647} step={1} required
                        id={`numberOfQuestions_stage${stageIdx}`}
                        aria-describedby={`numberOfQuestionsHint_stage${stageIdx}`}
                        defaultValue={stage.numberOfQuestions}
                        onChange={e => {
                            if (e.currentTarget.validity.valid)
                                store.setCardStageNumberOfQuestions(stageIdx, +e.currentTarget.value);
                        }} />
                    <small id={`numberOfQuestionsHint_stage${stageIdx}`} className="form-text text-muted">{t('exercisesettings_stageN_qnumberHint')}</small>
                </div>
                <div className="mb-3">
                    <label className="fw-bold">{t('exercisesettings_qcomplexity')}</label>
                    <div className="d-flex">
                        <input type="range"
                            className="form-range"
                            id={`complexity_stage${stageIdx}`}
                            value={(stage.complexity ?? 0.5) * 100}
                            onChange={e => store.setCardStageComplexity(stageIdx, e.target.value)} />
                        <div className="ms-2">{stage.complexity.toFixed(2)}</div>
                    </div>
                </div>
                {(stageDomainConcepts && stageDomainConcepts.length > 0) &&
                    <div className="mb-3">
                        <label className="fw-bold">{t('exercisesettings_stageN_concepts')}</label>
                        <div className="list-group list-group-flush">
                            <ExerciseConcepts
                                id={`stage${stageIdx}_concepts`}
                                store={store}
                                concepts={stageDomainConcepts}
                                cardConcepts={cardConcepts}
                                onChange={(concept, conceptValue, parent) => {
                                    store.setCardStageConceptValue(stageIdx, concept.name, conceptValue)
                                    if (!parent)
                                        concept.childs.forEach(c => store.setCardStageConceptValue(stageIdx, c.name, conceptValue));
                                    else
                                        store.setCardStageConceptValue(stageIdx, parent.name, 'PERMITTED');
                                }} />
                        </div>
                    </div>
                    || null}
                {(stageDomainLaws && stageDomainLaws.length > 0)
                    &&
                    <div className="mb-3">
                        <label className="fw-bold">{t('exercisesettings_stageN_laws')}</label>
                        <div className="list-group list-group-flush">
                            <ExerciseLaws
                                id={`stage${stageIdx}_laws`}
                                store={store}
                                laws={stageDomainLaws}
                                cardLaws={cardLaws}
                                onChange={(law, lawValue, parent) => {
                                    store.setCardStageLawValue(stageIdx, law.name, lawValue)
                                    if (!parent)
                                        law.childs.forEach(c => store.setCardStageLawValue(stageIdx, c.name, lawValue));
                                    else
                                        store.setCardStageLawValue(stageIdx, parent.name, 'PERMITTED');
                                }}
                            />
                        </div>
                    </div>
                    || null
                }
                {(stageDomainSkills && stageDomainSkills.length > 0)
                    &&
                    <div className="mb-3">
                        <label className="fw-bold">{t('exercisesettings_stageN_skills')}</label>
                        <div className="list-group list-group-flush">
                            <ExerciseSkills
                                id={`stage${stageIdx}_skills`}
                                store={store}
                                skills={stageDomainSkills}
                                cardSkills={cardSkills}
                                onChange={(skill, skillValue, parent) => {
                                    store.setCardStageSkillValue(stageIdx, skill.name, skillValue)
                                    if (!parent)
                                        skill.childs.forEach(c => store.setCardStageSkillValue(stageIdx, c.name, skillValue));
                                    else
                                        store.setCardStageSkillValue(stageIdx, parent.name, 'PERMITTED');
                                }}
                            />
                        </div>
                    </div>
                    || null
                }
                
                <div className="mb-3">
                    <label className="fw-bold">{t('exercisesettings_stageN_matchedQuestionExamples')}</label>
                    {
                        stage.bankLoadingState === 'IN_PROGRESS' && <Loader styleOverride={{ marginLeft: '0.5rem', width: '1rem', height: '1rem' }} delay={0} />}
                        <div className="list-group">
                                {
                                    stage.bankSearchResult.questions.length === 0
                                    ? <div className="list-group-item">{t('exercisesettings_noQuestionsFound')}</div>
                                    : stage.bankSearchResult.questions.map((q, i) =>
                                        <div key={i} className="list-group-item">
                                            <a target="_blank" href={`${API_URL}/pages/question?metadataId=${q.metadataId}`}>{q.name}</a>
                                        </div>)
                                }
                        </div>
                </div>
                {showDeleteBtn &&
                    <div className="d-flex justify-content-end">
                        <Button variant="danger" onClick={() => store.removeStage(stageIdx)}>{t('exercisesettings_removeStage')}</Button>
                    </div>
                    || null
                }
            </div>
        </div>
    );
})

type ExerciseConceptsProps = {
    id: string | number,
    store: ExerciseSettingsStore,
    concepts: DomainConcept[],
    cardConcepts: Record<string, ExerciseCardConcept>,
    onChange: (concept: DomainConcept, conceptValue: ExerciseCardConceptKind, parent?: DomainConcept) => void,
}
const ExerciseConcepts = observer((props: ExerciseConceptsProps) => {
    const { id, store, concepts, cardConcepts, onChange } = props;
    const { t  } = useTranslation();
    const card = store.currentCard;
    if (!card)
        throw new Error('card not set');
    const conceptFlagNames = useMemo(() => {
        return [t('exercisesettings_optDenied'), t('exercisesettings_optAllowed'), t('exercisesettings_optTarget')]
    }, [t])

    return (
        <>
            {concepts
                .map((coreConcept, idx) =>
                    <div key={idx} className="list-group-item p-0 bg-transparent pt-2 pb-2">
                        <div>
                            <div className={`d-flex flex-row align-items-center`}>
                                <ToggleSwitch id={`concept_${id}_toggle_${card.id}_${coreConcept.name}_${idx}`}
                                    selected={mapKindToValue(cardConcepts[coreConcept.name]?.kind)}
                                    values={getConceptFlags(coreConcept)}                                                            
                                    valueStyles={[{ backgroundColor: '#eb2828' }, null, { backgroundColor: '#009700' }]}
                                    displayNames={conceptFlagNames}
                                    onChange={val => onChange(coreConcept, mapValueToKind(val))} />
                                <div style={{ marginLeft: '15px' }}>{coreConcept.displayName}</div>
                            </div>
                        </div>

                        {coreConcept.childs.length > 0 &&
                            <ul className="">
                                {coreConcept.childs.map((childConcept, i) =>
                                    <>
                                        <li key={i}
                                            className={`d-flex flex-row align-items-centers mt-3`}>
                                            <ToggleSwitch id={`concept_${id}_toggle_${card.id}_${childConcept.name}_${idx}_${i}`}
                                                selected={mapKindToValue(cardConcepts[childConcept.name]?.kind)}
                                                values={getConceptFlags(childConcept)}
                                                valueStyles={[{ backgroundColor: '#eb2828' }, null, { backgroundColor: '#009700' }]}
                                                displayNames={conceptFlagNames}
                                                onChange={val => onChange(childConcept, mapValueToKind(val), coreConcept)} />
                                            <div style={{ marginLeft: '15px' }}>{childConcept.displayName}</div>
                                        </li>
                                    </>)}
                            </ul>}
                    </div>)}
        </>
    )
})

type ExerciseLawsProps = {    
    id: string | number,
    store: ExerciseSettingsStore,
    laws: DomainLaw[],
    cardLaws: Record<string, ExerciseCardLaw>,
    onChange: (law: DomainLaw, lawValue: ExerciseCardConceptKind, parent?: DomainLaw) => void,
}
const ExerciseLaws = observer((props: ExerciseLawsProps) => {
    const { id, store, laws, cardLaws, onChange } = props;
    const { t  } = useTranslation();
    const card = store.currentCard;
    if (!card)
        throw new Error('card not set');
    const lawFlagNames = useMemo(() => {
        return [t('exercisesettings_optDenied'), t('exercisesettings_optAllowed'), t('exercisesettings_optTarget')]
    }, [t])

    return(
    <>
        {
            laws.map((coreLaw, idx) =>
                (<div className="list-group-item p-0 bg-transparent pt-2 pb-2" key={idx}>
                    <div>
                        <div className={`d-flex flex-row align-items-center`}>
                            <ToggleSwitch id={`law_${id}_toggle_${card.id}_${idx}`}
                                selected={mapKindToValue(cardLaws[coreLaw.name]?.kind)}
                                values={['Denied', 'Allowed', 'Target']}
                                valueStyles={[{ backgroundColor: '#eb2828' }, null, { backgroundColor: '#009700' }]}
                                displayNames={lawFlagNames}
                                onChange={val => onChange(coreLaw, mapValueToKind(val))} />
                            <div style={{ marginLeft: '15px' }}>{coreLaw.displayName}</div>
                        </div>
                    </div>

                    {coreLaw.childs.length > 0 &&
                        <ul className="">
                            {coreLaw.childs.map((childLaw, i) =>
                                <>
                                    <li key={i} className={`d-flex flex-row align-items-centers mt-3`}>
                                    <ToggleSwitch id={`law_${id}_toggle_${card.id}_${idx}_${i}`}
                                        selected={mapKindToValue(cardLaws[childLaw.name]?.kind)}
                                        values={['Denied', 'Allowed', 'Target']}
                                        valueStyles={[{ backgroundColor: '#eb2828' }, null, { backgroundColor: '#009700' }]}
                                        displayNames={lawFlagNames}
                                        onChange={val => onChange(childLaw, mapValueToKind(val), coreLaw)} />
                                        <div style={{ marginLeft: '15px' }}>{childLaw.displayName}</div>
                                    </li>
                                </>)}
                        </ul>}
                </div>))
        }
    </>)
})

type ExerciseSkillsProps = {    
    id: string | number,
    store: ExerciseSettingsStore,
    skills: DomainSkill[],
    cardSkills: Record<string, ExerciseCardSkill>,
    onChange: (skill: DomainSkill, skillValue: ExerciseCardConceptKind, parent?: DomainSkill) => void,
}
const ExerciseSkills = observer((props: ExerciseSkillsProps) => {
    const { id, store, skills, cardSkills, onChange } = props;
    const { t  } = useTranslation();
    const card = store.currentCard;
    if (!card)
        throw new Error('card not set');   
    const skillFlagNames = useMemo(() => {
        return [t('exercisesettings_optDenied'), t('exercisesettings_optAllowed'), t('exercisesettings_optTarget')]
    }, [t])

    return(
    <>
        {
            skills.map((coreSkill, idx) =>
                (<div className="list-group-item p-0 bg-transparent pt-2 pb-2" key={idx}>
                    <div>
                        <div className={`d-flex flex-row align-items-center`}>
                            <ToggleSwitch id={`skill_${id}_toggle_${card.id}_${idx}`}
                                selected={mapKindToValue(cardSkills[coreSkill.name]?.kind)}
                                values={['Denied', 'Allowed', 'Target']}
                                valueStyles={[{ backgroundColor: '#eb2828' }, null, { backgroundColor: '#009700' }]}
                                displayNames={skillFlagNames}
                                onChange={val => onChange(coreSkill, mapValueToKind(val))} />
                            <div style={{ marginLeft: '15px' }}>{coreSkill.displayName}</div>
                        </div>
                    </div>

                    {coreSkill.childs.length > 0 &&
                        <ul className="">
                            {coreSkill.childs.map((childSkill, i) =>
                                <>
                                    <li key={i} className={`d-flex flex-row align-items-centers mt-3`}>
                                    <ToggleSwitch id={`skill_${id}_toggle_${card.id}_${idx}_${i}`}
                                        selected={mapKindToValue(cardSkills[childSkill.name]?.kind)}
                                        values={['Denied', 'Allowed', 'Target']}
                                        valueStyles={[{ backgroundColor: '#eb2828' }, null, { backgroundColor: '#009700' }]}
                                        displayNames={skillFlagNames}
                                        onChange={val => onChange(childSkill, mapValueToKind(val), coreSkill)} />
                                        <div style={{ marginLeft: '15px' }}>{childSkill.displayName}</div>
                                    </li>
                                </>)}
                        </ul>}
                </div>))
        }
    </>)
})

function mapKindToValue(kind?: ExerciseCardConceptKind): 'Denied' | 'Allowed' | 'Target' {
    return kind === 'FORBIDDEN' ? 'Denied'
        : kind === 'TARGETED' ? 'Target' : 'Allowed'
}
function mapValueToKind(value?: 'Denied' | 'Allowed' | 'Target'): ExerciseCardConceptKind {
    return value === 'Denied' ? 'FORBIDDEN'
        : value === 'Target' ? 'TARGETED' : 'PERMITTED'
}
function getConceptFlags(c: DomainConcept): ['Denied', 'Allowed'] | ['Denied', 'Allowed', 'Target'] {
    return c.targetEnabled ? ['Denied', 'Allowed', 'Target'] : ['Denied', 'Allowed']
}
