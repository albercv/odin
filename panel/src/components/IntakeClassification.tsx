import { intake, type S } from '../api/client';
import { Button } from '../ui/Button';
import { Section } from '../ui/Section';
import { Notice } from './Notice';
import { useAction } from './useLoad';
import styles from './Intake.module.css';

const n = (value: number) => value.toLocaleString('es-ES');

const STAGES: Record<string, (done: string, total: string) => string> = {
  PROPOSALS: (done, total) => `Propuestas: ${done} de ${total} documentos`,
  CASE_LINKS: (done, total) => `Enlaces a fichas: ${done} de ${total} documentos`,
  DUPLICATES: (done, total) => `Duplicados: ${done} de ${total} grupos`,
};

const FAILURES: Record<string, string> = {
  OUT_OF_MEMORY: 'La clasificación se detuvo: la API se quedó sin memoria.',
  INTERRUPTED: 'La clasificación se interrumpió: la API se paró o se reinició mientras clasificaba.',
  ERROR: 'La clasificación falló.',
};

type Props = { companyId: string; batch: S['IntakeBatchView']; onRetried: () => void };

/** Where the classification of a batch being read (or of the late pass in review) is, or why it stopped. No time left: Odín does not know it. */
export function IntakeClassification({ companyId, batch, onRetried }: Props) {
  const { error, act } = useAction();
  const { classificationStage: stage, classificationDone: done, classificationTotal: total, classificationFailure: failure } = batch;
  const retry = async () => { if (await act(() => intake.retryClassification(companyId, batch.id))) onRetried(); };
  const text = stage && done != null && total != null ? STAGES[stage]?.(n(done), n(total)) : undefined;
  if (!failure && !text) return null;
  return (
    <Section title="Clasificación">
      <div className={styles.body}>
        <Notice message={error} />
        {failure ? (
          <>
            <p>{`${FAILURES[failure] ?? FAILURES.ERROR} Está en el registro de la API.`}</p>
            <div className={styles.tools}><Button variant="primary" onClick={retry}>Reintentar</Button></div>
          </>
        ) : (
          <>
            <progress className={styles.progress} value={done} max={total} aria-label="Clasificación" />
            <p>{text}</p>
          </>
        )}
      </div>
    </Section>
  );
}
