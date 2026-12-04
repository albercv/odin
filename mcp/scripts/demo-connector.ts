// Paso del conector remoto (OAuth) en la demostración: el cliente OAuth del SDK entra por el nginx del panel, como Claude.
// Solo imprime estados: nunca claves ni tokens.
import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import {
  discoverAuthorizationServerMetadata,
  refreshAuthorization,
  UnauthorizedError,
  type OAuthClientProvider,
} from '@modelcontextprotocol/sdk/client/auth.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import type { OAuthClientInformationMixed, OAuthClientMetadata, OAuthTokens } from '@modelcontextprotocol/sdk/shared/auth.js';

export type ConnectorDemo = {
  panelUrl: string;
  check(ok: boolean, text: string): void;
  /** Petición del administrador con su sesión. */
  admin(method: string, path: string, body?: unknown): Promise<Response>;
};

type Worker = { key: string; keyId: string; project: string };

async function expect<T>(response: Promise<Response>, status: number, what: string): Promise<T> {
  const r = await response;
  if (r.status !== status) throw new Error(`${what}: HTTP ${r.status} (se esperaba ${status}): ${await r.text()}`);
  return (r.status === 204 ? undefined : await r.json()) as T;
}

class DemoProvider implements OAuthClientProvider {
  info?: OAuthClientInformationMixed;
  saved?: OAuthTokens;
  verifier = '';
  authorizationUrl?: URL;

  constructor(readonly redirectUrl: string) {}

  get clientMetadata(): OAuthClientMetadata {
    return { redirect_uris: [this.redirectUrl], client_name: 'Demostración Odín', token_endpoint_auth_method: 'none',
      grant_types: ['authorization_code', 'refresh_token'], response_types: ['code'] };
  }
  clientInformation() { return this.info; }
  saveClientInformation(info: OAuthClientInformationMixed) { this.info = info; }
  tokens() { return this.saved; }
  saveTokens(tokens: OAuthTokens) { this.saved = tokens; }
  redirectToAuthorization(url: URL) { this.authorizationUrl = url; }
  saveCodeVerifier(verifier: string) { this.verifier = verifier; }
  codeVerifier() { return this.verifier; }
}

async function newWorker(demo: ConnectorDemo, companyId: string, name: string, project: string): Promise<Worker> {
  const added = await expect<{ member: { userId: string } }>(demo.admin('POST', `/v1/admin/companies/${companyId}/members`,
    { firstName: name, lastName: 'Conector', email: `${name.toLowerCase()}.conector@demo.invalid`, roles: ['WORKER'] }), 201, 'alta de persona');
  const { userId } = added.member;
  const created = await expect<{ id: string }>(demo.admin('POST', `/v1/admin/companies/${companyId}/projects`, { name: project }), 201, 'comunidad');
  await expect(demo.admin('PUT', `/v1/admin/companies/${companyId}/projects/${created.id}/members/${userId}`), 204, 'miembro de la comunidad');
  const key = await expect<{ id: string; key: string }>(
    demo.admin('POST', `/v1/admin/companies/${companyId}/members/${userId}/keys`, { label: 'conector' }), 201, 'clave');
  return { key: key.key, keyId: key.id, project };
}

/** Como Claude: 401 → descubrimiento → registro → página de la clave → código → tokens → sesión. */
async function connect(demo: ConnectorDemo, worker: Worker) {
  const mcpUrl = new URL(`${demo.panelUrl}/mcp`);
  const provider = new DemoProvider(`${demo.panelUrl}/demo-callback`);
  const first = new StreamableHTTPClientTransport(mcpUrl, { authProvider: provider });
  const refused = await new Client({ name: 'demo-conector', version: '1' }).connect(first).then(() => false, (e) => e instanceof UnauthorizedError);
  const page = provider.authorizationUrl ? await fetch(provider.authorizationUrl) : undefined;
  const html = page ? await page.text() : '';
  const form = new URLSearchParams(provider.authorizationUrl?.searchParams);
  form.set('access_key', worker.key);
  const back = await fetch(`${demo.panelUrl}/oauth/authorize`, { method: 'POST', body: form, redirect: 'manual' });
  const location = new URL(back.headers.get('location') ?? `${demo.panelUrl}/sin-vuelta`);
  await first.finishAuth(location.searchParams.get('code') ?? '');
  const client = new Client({ name: 'demo-conector', version: '1' });
  await client.connect(new StreamableHTTPClientTransport(mcpUrl, { authProvider: provider }));
  const ok = refused && page?.status === 200 && html.includes('Conectar Odín') && back.status === 303 &&
    location.searchParams.get('iss') === demo.panelUrl && !!provider.saved?.refresh_token;
  return { client, provider, ok };
}

async function projectNames(client: Client): Promise<string[]> {
  const result = (await client.callTool({ name: 'listProjects', arguments: {} })) as { content: { text: string }[] };
  return ((JSON.parse(result.content[0]?.text ?? '{}') as { projects?: { name: string }[] }).projects ?? []).map((p) => p.name);
}

export async function connectorStep(demo: ConnectorDemo): Promise<void> {
  const company = await expect<{ id: string }>(demo.admin('POST', '/v1/admin/companies', { name: 'Empresa Conector', code: 'EK' }), 201, 'empresa');
  await expect(demo.admin('PUT', `/v1/admin/companies/${company.id}/capabilities`, { capabilities: ['SEARCH_KNOWLEDGE'] }), 200, 'capacidades');
  const marta = await newWorker(demo, company.id, 'Marta', 'Comunidad Pinar ficticia');
  const javier = await newWorker(demo, company.id, 'Javier', 'Comunidad Robles ficticia');

  const asMarta = await connect(demo, marta);
  demo.check(asMarta.ok, 'Paso 20: el cliente OAuth del SDK conecta por <panel>/mcp con la clave de Marta (401, registro, página, 303, tokens)');
  const asJavier = await connect(demo, javier);
  const [seenByMarta, seenByJavier] = [await projectNames(asMarta.client), await projectNames(asJavier.client)];
  demo.check(seenByMarta.join() === marta.project && seenByJavier.join() === javier.project,
    'Paso 20b: por el conector, cada trabajador ve solo su comunidad');

  const issuer = demo.panelUrl;
  const metadata = await discoverAuthorizationServerMetadata(issuer);
  const resource = new URL(`${issuer}/mcp`);
  const old = asJavier.provider.saved?.refresh_token ?? '';
  const rotated = await refreshAuthorization(issuer, { metadata, clientInformation: asJavier.provider.info!, refreshToken: old, resource });
  const reuse = await refreshAuthorization(issuer, { metadata, clientInformation: asJavier.provider.info!, refreshToken: old, resource })
    .then(() => 'aceptado', (e: unknown) => String((e as { errorCode?: string }).errorCode ?? e));
  demo.check(!!rotated.refresh_token && rotated.refresh_token !== old && reuse === 'invalid_grant',
    'Paso 20c: renovar rota el token de refresco y reutilizar el viejo da invalid_grant');

  const revoked = await demo.admin('DELETE', `/v1/admin/keys/${marta.keyId}`);
  const after = await fetch(resource, { method: 'POST', headers: { Authorization: `Bearer ${asMarta.provider.saved?.access_token}`,
    'Content-Type': 'application/json', Accept: 'application/json, text/event-stream' },
  body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'initialize', params: { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 'd', version: '1' } } }) });
  demo.check(revoked.status === 204 && after.status === 401 && (after.headers.get('www-authenticate') ?? '').includes('resource_metadata='),
    'Paso 20d: al revocar la clave de Marta en el panel, su token deja de valer (401 con el desafío)');

  const internal = await fetch(`${issuer}/internal/oauth/introspect`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{"token":"x"}' });
  const adminMe = await fetch(`${issuer}/v1/admin/me`);
  demo.check(internal.status === 404 && adminMe.status === 401, 'Paso 20e: la ruta interna no se publica por el panel (404) y el panel sigue pidiendo sesión (401)');
  await Promise.all([asMarta.client.close(), asJavier.client.close()]);
}
