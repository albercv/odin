// Paso 21 (encargo 38): lo que ve, por el panel, quien llega a través del proxy de delante. Este script hace de ese
// proxy: pone la IP del visitante al final de X-Forwarded-For.
type Check = (ok: boolean, text: string) => void;

const VISITOR_A = '203.0.113.10';
const VISITOR_B = '203.0.113.20';

async function failedLogin(panelUrl: string, forwardedFor: string, attempt: number): Promise<number> {
  const r = await fetch(`${panelUrl}/v1/admin/session`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': forwardedFor },
    body: JSON.stringify({ email: `visitante-${attempt}@demo.invalid`, password: 'no-es-la-clave' }),
  });
  return r.status;
}

async function realIpStep(panelUrl: string, check: Check): Promise<void> {
  for (let i = 0; i < 5; i++) await failedLogin(panelUrl, VISITOR_A, i);
  check((await failedLogin(panelUrl, VISITOR_A, 5)) === 429, 'Paso 21: el sexto fallo seguido desde la IP de un visitante da 429');
  check((await failedLogin(panelUrl, VISITOR_B, 6)) === 401, 'Paso 21b: otro visitante no comparte ese límite');
  check((await failedLogin(panelUrl, `${VISITOR_A}, ${VISITOR_B}`, 7)) === 401,
    'Paso 21c: lo que el visitante escribe a la izquierda de X-Forwarded-For no cuenta');
}

async function hiddenRoutesStep(panelUrl: string, check: Check): Promise<void> {
  const post = (path: string, body: object) => fetch(panelUrl + path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
  const setup = await post('/v1/setup', { setupToken: 'no-vale', groupName: 'G', adminName: 'A', adminEmail: 'a@demo.invalid', password: 'no-es-la-clave' });
  const recover = await post('/v1/setup/admin-password', { setupToken: 'no-vale', newPassword: 'no-es-la-clave' });
  check(setup.status === 404 && recover.status === 404, 'Paso 21d: el alta y la recuperación no existen por el panel');
  const docs = await Promise.all(['/v1/openapi.json', '/v1/docs'].map((p) => fetch(panelUrl + p).then((r) => r.status)));
  check(docs.every((s) => s === 404), 'Paso 21e: la documentación de la API no se publica');
}

export async function publishedStep({ panelUrl, check }: { panelUrl: string; check: Check }): Promise<void> {
  await realIpStep(panelUrl, check);
  await hiddenRoutesStep(panelUrl, check);
}
