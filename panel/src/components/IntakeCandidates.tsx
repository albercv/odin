import { useState } from 'react';
import { intake, type S } from '../api/client';
import { Button } from '../ui/Button';
import { useConfirm } from '../ui/ConfirmDialog';
import { EmptyState } from '../ui/EmptyState';
import { Pagination } from '../ui/Pagination';
import { Section } from '../ui/Section';
import { Table, Td, Tr } from '../ui/Table';
import { sendInChunks } from './sendInChunks';
import { noun } from './noun';
import { Notice } from './Notice';
import { useProjectTerms } from './projectTerms';
import { useAction, useLoad } from './useLoad';
import { usePagedList } from './usePagedList';
import styles from './Intake.module.css';

export type Step = { companyId: string; batchId: string; projects: S['ProjectView'][]; onChanged: () => void; batch?: S['IntakeBatchView']; scannedDocumentsSupported?: boolean };
type Candidate = S['ProjectCandidateView'];
type Decision = S['ProjectDecisionRequest'];
type Decide = (decision: Decision) => void;
type Send = (decisions: Decision[]) => Promise<boolean>;
type Selection = ReturnType<typeof useSelection>;

const ORIGIN: Record<string, string> = { IMPORTED: 'De la lista del cliente', DISCOVERED: 'De los textos' };
const STATE: Record<string, string> = { PROPOSED: 'Por decidir', CONFIRMED: 'Confirmado', REJECTED: 'Rechazado' };

function CandidateActions({ candidate, projects, decide }: { candidate: S['ProjectCandidateView']; projects: S['ProjectView'][]; decide: Decide }) {
  const [projectId, setProjectId] = useState('');
  const t = useProjectTerms();
  const { name } = candidate;
  return (
    <div className={styles.tools}>
      <Button variant="primary" aria-label={`Crear ${name}`} onClick={() => decide({ name, decision: 'CREATE' })}>Crear</Button>
      <select aria-label={`Unir ${name} a`} value={projectId} onChange={(e) => setProjectId(e.target.value)}>
        <option value="">{t.AOne.split(' ')[0]} {t.one}…</option>
        {projects.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
      </select>
      <Button aria-label={`Unir ${name}`} disabled={!projectId} onClick={() => decide({ name, decision: 'MERGE', projectId })}>Unir</Button>
      <Button variant="ghost" aria-label={`Rechazar ${name}`} onClick={() => decide({ name, decision: 'REJECT' })}>Rechazar</Button>
    </div>
  );
}

/** Kept by name: whatever stops being «Por decidir» drops out of `chosen` when painting. */
function useSelection(undecided: string[]) {
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const toggle = (name: string, on: boolean) => setSelected((previous) => {
    const next = new Set(previous);
    if (on) next.add(name); else next.delete(name);
    return next;
  });
  return { chosen: undecided.filter((name) => selected.has(name)), has: (name: string) => selected.has(name), toggle, set: (names: string[]) => setSelected(new Set(names)) };
}

function CandidateName({ name, selection }: { name: string; selection?: Selection }) {
  if (!selection) return name;
  return (
    <label className={styles.tools}>
      <input type="checkbox" aria-label={`Seleccionar ${name}`} checked={selection.has(name)} onChange={(e) => selection.toggle(name, e.target.checked)} />{name}
    </label>
  );
}

function CandidateTable({ candidates, projects, decide, selection }: { candidates: Candidate[]; projects: S['ProjectView'][]; decide?: Decide; selection?: Selection }) {
  const t = useProjectTerms();
  return (
    <Table columns={[t.One, 'Origen', 'Documentos', 'Estado']}>
      {candidates.map((c) => (
        <Tr key={c.name}>
          <Td label={t.One}><CandidateName name={c.name} selection={c.state === 'PROPOSED' ? selection : undefined} /></Td><Td label="Origen">{ORIGIN[c.origin] ?? c.origin}</Td>
          <Td label="Documentos">{c.documentCount}</Td><Td label="Estado">{STATE[c.state] ?? c.state}</Td>
          <Td>{c.state === 'PROPOSED' && decide && <CandidateActions candidate={c} projects={projects} decide={decide} />}</Td>
        </Tr>
      ))}
    </Table>
  );
}

/** The API refuses the whole request if one name is already a project, case aside: those are set aside to merge one by one. */
function setAsideExisting(names: string[], projects: S['ProjectView'][]) {
  const existing = new Set(projects.map((p) => p.name.toLowerCase()));
  return { taken: names.filter((n) => existing.has(n.toLowerCase())), fresh: names.filter((n) => !existing.has(n.toLowerCase())) };
}

function BulkBar({ undecided, selection, projects, send }: { undecided: string[]; selection: Selection; projects: S['ProjectView'][]; send: Send }) {
  const confirm = useConfirm();
  const t = useProjectTerms();
  const { chosen } = selection;
  const { taken, fresh } = setAsideExisting(chosen, projects);
  const all = chosen.length === undecided.length;
  const create = async () => {
    if (!(await confirm({ message: `¿Crear ${noun(fresh.length, t.one, t.many)}?`, confirmLabel: 'Crear' }))) return;
    if (await send(fresh.map((name) => ({ name, decision: 'CREATE' })))) selection.set(taken);
  };
  const reject = async () => {
    if (!(await confirm({ message: `¿Rechazar ${noun(chosen.length, 'candidato', 'candidatos')}?`, confirmLabel: 'Rechazar', danger: true }))) return;
    if (await send(chosen.map((name) => ({ name, decision: 'REJECT' })))) selection.set([]);
  };
  return (
    <div className={styles.body}>
      <div className={styles.tools}>
        <label><input type="checkbox" checked={all} onChange={() => selection.set(all ? [] : undecided)} /> {`Seleccionar todos (${undecided.length} por decidir)`}</label>
        <span>{noun(chosen.length, 'seleccionado', 'seleccionados')}</span>
        <Button variant="primary" disabled={fresh.length === 0} onClick={create}>{`Crear ${fresh.length}`}</Button>
        <Button disabled={chosen.length === 0} onClick={reject}>{`Rechazar ${chosen.length}`}</Button>
      </div>
      {taken.length > 0 && <p>{`Ya existen con ese nombre y se unen de uno en uno: ${taken.join(', ')}`}</p>}
    </div>
  );
}

const everything = () => true;

/** Paged in the panel only, without a search box, so «Seleccionar todos» never depends on a filter. */
function CandidateList({ candidates, projects, decide, send }: { candidates: Candidate[]; projects: S['ProjectView'][]; decide?: Decide; send?: Send }) {
  const paged = usePagedList(candidates, everything, 10);
  const undecided = candidates.filter((c) => c.state === 'PROPOSED').map((c) => c.name);
  const selection = useSelection(undecided);
  return (
    <>
      {send && undecided.length > 0 && <BulkBar undecided={undecided} selection={selection} projects={projects} send={send} />}
      <CandidateTable candidates={paged.visible} projects={projects} decide={decide} selection={send && selection} />
      <Pagination label="Páginas de candidatos" page={paged.page} pageCount={paged.pageCount} onPage={paged.setPage} />
    </>
  );
}

const toRead = (n: number) => (n === 1 ? 'Aún queda 1 documento por leer' : `Aún quedan ${n} documentos por leer`);
const scansLater = (n: number) => (n === 1 ? 'El escaneo se clasificará cuando el lector lo lea.' : `Los ${n} escaneos se clasificarán cuando el lector los lea.`);

type Finish = (withoutScans: boolean) => void;

/**
 * «Lista terminada»: only with every candidate decided and nothing left to read; the API checks it again (409).
 * With only scans left and a reader to read them, the list can be finished without waiting for them (spec 6).
 */
function FinishList({ batch, undecided, scanned, finish }: { batch?: S['IntakeBatchView']; undecided: number; scanned: boolean; finish: Finish }) {
  if (!batch || batch.state !== 'READING') return null;
  const missing = undecided > 0 ? `Faltan ${undecided} por decidir` : batch.reading > 0 ? toRead(batch.reading) : undefined;
  const onlyScans = scanned && batch.reading > 0 && batch.reading === batch.awaitingReader;
  return (
    <div className={styles.tools}>
      <Button variant="primary" disabled={missing !== undefined} onClick={() => finish(false)}>Lista terminada: clasificar</Button>
      {onlyScans && <Button disabled={undecided > 0} onClick={() => finish(true)}>Clasificar sin esperar a los escaneos</Button>}
      {missing && <p>{missing}</p>}
      {onlyScans && <p>{`Se clasifica lo que ya tiene texto. ${scansLater(batch.awaitingReader)}`}</p>}
    </div>
  );
}

/** Step 1: the list of projects (D6). Nothing is classified until the admin says the list is finished (spec 4.4). */
export function IntakeCandidates({ companyId, batchId, projects, onChanged, batch, scannedDocumentsSupported = false }: Step) {
  const list = useLoad(() => intake.candidates(companyId, batchId), [companyId, batchId]);
  const t = useProjectTerms();
  const { error, act } = useAction();
  const run = async (fn: () => Promise<unknown>) => { if (await act(fn)) { list.reload(); onChanged(); } };
  const decide: Decide = (d) => run(() => intake.confirmCandidates(companyId, batchId, [d]));
  // a 409 may come with candidates just found in the texts, or after some chunks went through: reload the list either way
  const settle = async (fn: () => Promise<unknown>) => { const done = await act(fn); list.reload(); onChanged(); return done; };
  const finish: Finish = (withoutScans) => settle(() => intake.closeList(companyId, batchId, { withoutScans }));
  const send: Send = (decisions) => settle(() => sendInChunks(decisions, (chunk) => intake.confirmCandidates(companyId, batchId, chunk)));
  const candidates = list.data?.candidates ?? [];
  const closed = !!batch && (!!batch.projectListClosedAt || batch.state === 'IN_REVIEW' || batch.state === 'CLOSED');
  const undecided = candidates.filter((c) => c.state === 'PROPOSED').length;
  return (
    <Section title={`Lista de ${t.many}`}
      description={`Importa la lista del programa de gestión o busca ${t.these} ${t.many} en los textos. Cuando no quede ${t.agree('ninguno', 'ninguna')} por decidir, da la lista por terminada: hasta entonces no se proponen ${t.many}.`}
      actions={<Button disabled={closed} onClick={() => run(() => intake.discover(companyId, batchId))}>Buscar {t.many} en los textos</Button>}>
      <div className={styles.body}>
        {closed ? <p>{batch?.state === 'READING' ? 'Lista terminada: Odín está clasificando los documentos.' : 'Lista terminada.'}</p>
          : <label>Importar la lista de {t.many} <input type="file" accept=".csv,.txt" onChange={(e) => { const file = e.target.files?.[0]; if (file) run(() => intake.importList(companyId, batchId, file)); }} /></label>}
        {!closed && list.data && <FinishList batch={batch} undecided={undecided} scanned={scannedDocumentsSupported} finish={finish} />}
        <Notice message={list.error ?? error} />
      </div>
      {candidates.length === 0 && !list.error && <EmptyState title="Todavía no hay candidatos" />}
      {candidates.length > 0 && <CandidateList candidates={candidates} projects={projects} decide={closed ? undefined : decide} send={closed ? undefined : send} />}
    </Section>
  );
}
