import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, vi } from 'vitest';
import { Intake, REFRESH_MS } from '../pages/Intake';
import { mockFetch, type Routes } from '../mockApi';
import { renderWithProviders } from '../ui/renderWithProviders';

afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks(); });

const base = '/v1/admin/companies/c1/intake-batches';
const candidatesRoute = `GET ${base}/b1/project-candidates`;
const projectsRoute = 'GET /v1/admin/companies/c1/projects';
const confirmKey = `POST ${base}/b1/project-candidates/confirm`;
const batch = (changes = {}) => ({
  id: 'b1', companyId: 'c1', channel: 'COMMAND', state: 'READING', createdAt: '2026-11-13T10:00:00Z',
  uploaded: 40, reading: 0, pending: 12, read: 40, failed: 0, awaitingReader: 0, alreadyThere: 3, discarded: 1, warnings: [], proposed: {}, unplaced: 0, ...changes,
});
const obra = { id: 'p1', companyId: 'c1', name: 'Calle Olmo 24', restricted: true, memberCount: 0 };
const otra = { id: 'p2', companyId: 'c1', name: 'Residencial Sur', restricted: true, memberCount: 0 };
const pad = (n: number) => String(n).padStart(2, '0');
const proposed = (n: number) => Array.from({ length: n }, (_, i) => ({ name: `Comunidad ${pad(i + 1)}`, origin: 'IMPORTED', documentCount: 1, state: 'PROPOSED' }));
const confirmed = [obra, otra].map((p) => ({ name: p.name, origin: 'IMPORTED', documentCount: 2, state: 'CONFIRMED', projectId: p.id }));
const list = (n = 25) => ({ candidates: [...proposed(n), ...confirmed] });

const show = (routes: Routes = {}) => {
  const calls = mockFetch({
    [`GET ${base}`]: () => ({ batches: [{ id: 'b1', state: 'READING', channel: 'COMMAND', createdAt: '2026-11-13T10:00:00Z' }] }),
    [`GET ${base}/b1`]: () => batch(), [projectsRoute]: () => [obra, otra], [candidatesRoute]: () => list(), [confirmKey]: () => list(), ...routes,
  });
  renderWithProviders(<Intake companyId="c1" />);
  return calls;
};
type Sent = { decisions: { name: string; decision: string }[] };
const sent = (calls: { key: string; body: unknown }[]) => calls.filter((c) => c.key === confirmKey).map((c) => (c.body as Sent).decisions);
const selectAll = async (n = 25) => userEvent.click(await screen.findByRole('checkbox', { name: `Seleccionar todos (${n} por decidir)` }));
const answer = (button: string) => userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: button }));
const pages = () => screen.getByRole('navigation', { name: 'Páginas de candidatos' });
const nextPage = () => userEvent.click(within(pages()).getByRole('button', { name: 'Siguiente' }));

test('candidatesArePagedTenPerPage', async () => {
  show();
  await screen.findByText('Comunidad 01');
  expect(within(screen.getByRole('table')).getAllByRole('row')).toHaveLength(11);
  expect(pages()).toHaveTextContent('Página 1 de 3');
});

test('selectAllMarksEveryUndecidedNotOnlyThePage', async () => {
  show();
  await selectAll();
  expect(screen.getByText('25 seleccionados')).toBeInTheDocument();
  await nextPage();
  await nextPage();
  expect(pages()).toHaveTextContent('Página 3 de 3');
  expect(screen.getByRole('checkbox', { name: 'Seleccionar Comunidad 25' })).toBeChecked();
});

test('bulkCreateSendsOneRequestWithEverySelected', async () => {
  const calls = show();
  await selectAll();
  await userEvent.click(screen.getByRole('button', { name: 'Crear 25' }));
  expect(screen.getByRole('dialog', { name: '¿Crear 25 proyectos?' })).toBeInTheDocument();
  await answer('Crear');
  await waitFor(() => expect(sent(calls)).toEqual([proposed(25).map(({ name }) => ({ name, decision: 'CREATE' }))]));
});

test('bulkRejectSendsRejections', async () => {
  const calls = show();
  await userEvent.click(await screen.findByRole('checkbox', { name: 'Seleccionar Comunidad 01' }));
  await userEvent.click(screen.getByRole('checkbox', { name: 'Seleccionar Comunidad 02' }));
  await userEvent.click(screen.getByRole('button', { name: 'Rechazar 2' }));
  expect(screen.getByRole('dialog', { name: '¿Rechazar 2 candidatos?' })).toBeInTheDocument();
  await answer('Rechazar');
  await waitFor(() => expect(calls.find((c) => c.key === confirmKey)?.body).toEqual({ decisions: [{ name: 'Comunidad 01', decision: 'REJECT' }, { name: 'Comunidad 02', decision: 'REJECT' }] }));
});

test('bulkCreateLeavesOutNamesThatAlreadyExist', async () => {
  const calls = show({ [projectsRoute]: () => [obra, { ...otra, id: 'p3', name: 'comunidad 03' }] });
  await screen.findAllByRole('option', { name: 'comunidad 03' });
  await selectAll();
  expect(screen.getByText('Ya existen con ese nombre y se unen de uno en uno: Comunidad 03')).toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Crear 24' }));
  expect(screen.getByRole('dialog', { name: '¿Crear 24 proyectos?' })).toBeInTheDocument();
  await answer('Crear');
  await waitFor(() => expect(sent(calls)).toHaveLength(1));
  expect(sent(calls)[0]).toHaveLength(24);
  expect(sent(calls)[0]).not.toContainEqual(expect.objectContaining({ name: 'Comunidad 03' }));
  expect(await screen.findByText('1 seleccionado')).toBeInTheDocument();
});

test('withOnlyExistingNamesSelectedThereIsNothingToCreate', async () => {
  show({ [projectsRoute]: () => [obra, { ...otra, id: 'p3', name: 'comunidad 03' }] });
  await userEvent.click(await screen.findByRole('checkbox', { name: 'Seleccionar Comunidad 03' }));
  expect(screen.getByRole('button', { name: 'Crear 0' })).toBeDisabled();
  expect(screen.getByRole('button', { name: 'Rechazar 1' })).toBeEnabled();
});

test('cancellingTheConfirmationSendsNothing', async () => {
  const calls = show();
  await selectAll();
  await userEvent.click(screen.getByRole('button', { name: 'Rechazar 25' }));
  await answer('Cancelar');
  expect(screen.queryByRole('dialog')).toBeNull();
  expect(sent(calls)).toEqual([]);
  expect(screen.getByText('25 seleccionados')).toBeInTheDocument();
});

test('moreThan500GoInChunks', async () => {
  const calls = show({ [candidatesRoute]: () => list(742) });
  await selectAll(742);
  await userEvent.click(screen.getByRole('button', { name: 'Crear 742' }));
  await answer('Crear');
  await waitFor(() => expect(sent(calls).map((decisions) => decisions.length)).toEqual([500, 242]));
});

test('aFailedChunkSaysHowManyWereDecidedAndReloadsTheList', async () => {
  let n = 0;
  const calls = show({ [candidatesRoute]: () => list(742), [confirmKey]: () => (++n === 2 ? { status: 409, body: { detail: 'Ya existe un proyecto llamado «Comunidad 600»: únelo a él' } } : list(742)) });
  await selectAll(742);
  await userEvent.click(screen.getByRole('button', { name: 'Crear 742' }));
  await answer('Crear');
  expect(await screen.findByRole('alert')).toHaveTextContent('Se aplicaron 500 de 742; el resto no: Ya existe un proyecto llamado «Comunidad 600»: únelo a él');
  await waitFor(() => expect(calls.filter((c) => c.key === candidatesRoute).length).toBeGreaterThan(1));
});

test('aClosedListHasNoCheckboxes', async () => {
  show({ [`GET ${base}/b1`]: () => batch({ projectListClosedAt: '2026-11-13T11:00:00Z' }) });
  await screen.findByText('Lista terminada: Odín está clasificando los documentos.');
  expect(await screen.findByText('Comunidad 01')).toBeInTheDocument();
  expect(screen.queryByRole('checkbox')).toBeNull();
  expect(screen.queryByText(/seleccionados/)).toBeNull();
});

test('decidedCandidatesHaveNoCheckbox', async () => {
  show({ [candidatesRoute]: () => list(1) });
  await selectAll(1);
  expect(screen.getByRole('cell', { name: 'Calle Olmo 24' })).toBeInTheDocument();
  expect(screen.getByRole('checkbox', { name: 'Seleccionar Comunidad 01' })).toBeInTheDocument();
  expect(screen.getAllByRole('checkbox')).toHaveLength(2);
});

test('aRefreshKeepsSelectionAndPage', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  const calls = show();
  await userEvent.click(await screen.findByRole('checkbox', { name: 'Seleccionar Comunidad 01' }));
  await nextPage();
  await act(() => vi.advanceTimersByTimeAsync(REFRESH_MS));
  await waitFor(() => expect(calls.filter((c) => c.key === `GET ${base}/b1`).length).toBeGreaterThan(1));
  expect(pages()).toHaveTextContent('Página 2 de 3');
  expect(screen.getByText('1 seleccionado')).toBeInTheDocument();
  expect(calls.filter((c) => c.key === candidatesRoute)).toHaveLength(1);
});
