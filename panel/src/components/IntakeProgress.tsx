import type { S } from '../api/client';
import { Section } from '../ui/Section';
import styles from './Intake.module.css';

const waiting = (n: number) => (n === 1 ? '1 escaneo espera al lector OCR' : `${n} escaneos esperan al lector OCR`);
const failed = (n: number) => (n === 1 ? '1 no se pudo leer' : `${n} no se pudieron leer`);

/** How much of the batch is read. No pages nor time left: Odín knows neither until it reads. */
export function IntakeProgress({ batch }: { batch: S['IntakeBatchView'] }) {
  if (batch.uploaded === 0) return null;
  return (
    <Section title="Lectura">
      <div className={styles.body}>
        <progress className={styles.progress} value={batch.read} max={batch.uploaded} aria-label="Documentos leídos" />
        <p>{`${batch.read} de ${batch.uploaded} documentos leídos`}</p>
        {batch.awaitingReader > 0 && <p>{waiting(batch.awaitingReader)}</p>}
        {batch.failed > 0 && <p>{failed(batch.failed)}</p>}
      </div>
    </Section>
  );
}
