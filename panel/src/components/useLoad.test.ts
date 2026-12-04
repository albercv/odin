import { act, renderHook, waitFor } from '@testing-library/react';
import { vi } from 'vitest';
import { useLoad } from './useLoad';

it('loadClearsTheErrorWhenALaterLoadSucceeds', async () => {
  const load = vi.fn().mockRejectedValueOnce(new Error('Sin conexión')).mockResolvedValueOnce('lote');
  const { result } = renderHook(() => useLoad(load, []));
  await waitFor(() => expect(result.current.error).toBe('Sin conexión'));
  act(() => result.current.reload());
  await waitFor(() => expect(result.current.data).toBe('lote'));
  expect(result.current.error).toBeUndefined();
});
