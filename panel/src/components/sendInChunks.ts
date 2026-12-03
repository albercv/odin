/** The API takes at most 500 items per request (decisions or proposals), each request all or nothing. */
export const MAX_PER_REQUEST = 500;

/** Sends one chunk after another and stops at the first that fails, saying how many went through. */
export async function sendInChunks<T>(items: T[], send: (chunk: T[]) => Promise<unknown>, size = MAX_PER_REQUEST): Promise<void> {
  for (let sent = 0; sent < items.length; sent += size) {
    try {
      await send(items.slice(sent, sent + size));
    } catch (e) {
      if (sent === 0) throw e;
      throw new Error(`Se aplicaron ${sent} de ${items.length}; el resto no: ${(e as Error).message}`, { cause: e });
    }
  }
}
