import { vi } from 'vitest';
import { sendInChunks } from './candidateDecisions';

const items = (n: number) => Array.from({ length: n }, (_, i) => i);
const taken = new Error('Ya existe un proyecto llamado «X»: únelo a él');
const sender = () => vi.fn<(chunk: number[]) => Promise<void>>(async () => undefined);

test('sendInChunksSplitsIntoChunksOfAtMost500', async () => {
  const send = sender();
  await sendInChunks(items(1201), send);
  expect(send.mock.calls.map(([chunk]) => chunk)).toEqual([items(1201).slice(0, 500), items(1201).slice(500, 1000), items(1201).slice(1000)]);
});

test('sendInChunksStopsAtTheFirstFailureAndSaysHowManyWentThrough', async () => {
  const send = sender().mockResolvedValueOnce(undefined).mockRejectedValueOnce(taken);
  await expect(sendInChunks(items(1200), send)).rejects.toThrow(new Error('Se decidieron 500 de 1200. El resto no: Ya existe un proyecto llamado «X»: únelo a él'));
  expect(send).toHaveBeenCalledTimes(2);
});

test('sendInChunksRethrowsTheOriginalErrorWhenNothingWentThrough', async () => {
  const send = sender().mockRejectedValue(taken);
  await expect(sendInChunks(items(1200), send)).rejects.toBe(taken);
  expect(send).toHaveBeenCalledTimes(1);
});

test('sendInChunksSendsNothingWithoutItems', async () => {
  const send = sender();
  await sendInChunks([], send);
  expect(send).not.toHaveBeenCalled();
});
