import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, vi } from 'vitest';
import type { S } from '../api/client';
import { mockFetch } from '../mockApi';
import { renderWithProviders } from '../ui/renderWithProviders';
import { IntakeClassification } from './IntakeClassification';

afterEach(() => { vi.restoreAllMocks(); });

const retryKey = 'POST /v1/admin/companies/c1/intake-batches/b1/classification/retry';
const batch = (changes: Partial<S['IntakeBatchView']> = {}): S['IntakeBatchView'] => ({
  id: 'b1', companyId: 'c1', channel: 'COMMAND', state: 'READING', createdAt: '2026-12-03T10:00:00Z',
  uploaded: 12626, reading: 0, pending: 12626, read: 12626, failed: 0, awaitingReader: 0, alreadyThere: 0, discarded: 0,
  warnings: [], proposed: {}, unplaced: 0, toDecide: 0, ...changes,
});
const show = (b: S['IntakeBatchView'], onRetried = vi.fn()) => {
  renderWithProviders(<IntakeClassification companyId="c1" batch={b} onRetried={onRetried} />);
  return onRetried;
};
const step = (stage: string, done: number, total: number) =>
  batch({ classificationStage: stage, classificationDone: done, classificationTotal: total, classificationUpdatedAt: '2026-12-03T10:05:00Z' });
const failed = (kind: string) => batch({ classificationFailure: kind, classificationFailedAt: '2026-12-03T10:05:00Z' });

test('withoutProgressNorFailureItShowsNothing', () => {
  show(batch());
  expect(screen.queryByText('Clasificación')).not.toBeInTheDocument();
});

test('theProgressNamesTheStageAndItsCountsInSpanishFormat', () => {
  show(step('PROPOSALS', 120, 12626));
  expect(screen.getByRole('heading', { name: 'Clasificación' })).toBeInTheDocument();
  expect(screen.getByRole('progressbar', { name: 'Clasificación' })).toHaveAttribute('value', '120');
  expect(screen.getByText('Propuestas: 120 de 12.626 documentos')).toBeInTheDocument();
});

test('theLinksAndDuplicatesStagesHaveTheirOwnText', () => {
  show(step('CASE_LINKS', 1000, 12626));
  expect(screen.getByText('Enlaces a fichas: 1000 de 12.626 documentos')).toBeInTheDocument();
});

test('theDuplicatesStageCountsGroups', () => {
  show(step('DUPLICATES', 3, 41));
  expect(screen.getByText('Duplicados: 3 de 41 grupos')).toBeInTheDocument();
});

test.each([
  ['OUT_OF_MEMORY', 'La clasificación se detuvo: la API se quedó sin memoria.'],
  ['INTERRUPTED', 'La clasificación se interrumpió: la API se paró o se reinició mientras clasificaba.'],
  ['ERROR', 'La clasificación falló.'],
])('aFailure %s says why and that it is in the log', (kind, text) => {
  show(failed(kind));
  expect(screen.getByText(`${text} Está en el registro de la API.`)).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
  expect(screen.queryByRole('progressbar')).not.toBeInTheDocument();
});

test('retryCallsTheEndpointAndReloadsTheBatch', async () => {
  const calls = mockFetch({ [retryKey]: () => batch() });
  const onRetried = show(failed('OUT_OF_MEMORY'));
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }));
  await waitFor(() => expect(onRetried).toHaveBeenCalledTimes(1));
  expect(calls.map((c) => c.key)).toEqual([retryKey]);
});

test('aRefusedRetryShowsTheErrorAndDoesNotReload', async () => {
  mockFetch({ [retryKey]: () => ({ status: 409, body: { detail: 'La clasificación no ha fallado' } }) });
  const onRetried = show(failed('ERROR'));
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('La clasificación no ha fallado');
  expect(onRetried).not.toHaveBeenCalled();
});
