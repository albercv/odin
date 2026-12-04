import type { Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { startHttpServer } from '../src/http.js';
import type { OAuthConfig } from '../src/oauth.js';
import { meWith, startFakeApi, type FakeApi, type Recorded } from './fakeApi.js';

const ISSUER = 'https://odin.test';
const INTERNAL = 'secreto-interno-de-prueba';
const METADATA = `resource_metadata="${ISSUER}/.well-known/oauth-protected-resource/mcp"`;

let fake: FakeApi;
let mcp: Server;
let grants: Map<string, string>;

beforeEach(() => {
  grants = new Map([['odin-at_A', 'grant-a'], ['odin-at_A2', 'grant-a'], ['odin-at_B', 'grant-b']]);
});

afterEach(async () => {
  mcp?.close();
  await fake?.close();
});

function api(r: Recorded) {
  if (r.url === '/internal/oauth/introspect') {
    if (r.headers['x-odin-internal'] !== INTERNAL) return { status: 401, body: {} };
    const grant = grants.get((JSON.parse(r.body) as { token: string }).token);
    return { status: 200, body: grant ? { active: true, grantId: grant } : { active: false } };
  }
  return r.url === '/v1/me' ? meWith(['SEARCH_KNOWLEDGE']) : { status: 200, body: { verified: true } };
}

async function start(oauth: OAuthConfig = { issuer: ISSUER, internalToken: INTERNAL }) {
  fake = await startFakeApi(api);
  mcp = await startHttpServer(fake.url, 0, '127.0.0.1', oauth);
  return `http://127.0.0.1:${(mcp.address() as AddressInfo).port}/mcp`;
}

async function openSession(url: string, token: string) {
  const transport = new StreamableHTTPClientTransport(new URL(url), { requestInit: { headers: { Authorization: `Bearer ${token}` } } });
  const client = new Client({ name: 'test', version: '1' });
  await client.connect(transport);
  return { client, sessionId: transport.sessionId ?? '' };
}

const post = (url: string, body: string, headers: Record<string, string> = {}) =>
  fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json', Accept: 'application/json, text/event-stream', ...headers }, body });

const initialize = JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'initialize',
  params: { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 't', version: '1' } } });
const citations = { citations: [{ documentId: 'd', pageNumber: 1, quote: 'q' }] };
const verifyCall = JSON.stringify({ jsonrpc: '2.0', id: 9, method: 'tools/call', params: { name: 'verifyCitation', arguments: citations } });
const workerCalls = () => fake.requests.filter((r) => r.url.startsWith('/v1/'));
const verifyCalls = () => fake.requests.filter((r) => r.url === '/v1/citations/verify-batch');

describe('http transport con OAuth', () => {
  it('noTokenIs401WithResourceMetadata', async () => {
    const res = await post(await start(), initialize);
    expect(res.status).toBe(401);
    expect(res.headers.get('www-authenticate')).toBe(`Bearer ${METADATA}`);
    expect(fake.requests).toHaveLength(0);
  });

  it('invalidTokenIs401WithInvalidTokenError', async () => {
    const res = await post(await start(), initialize, { Authorization: 'Bearer odin-at_nope' });
    expect(res.status).toBe(401);
    expect(res.headers.get('www-authenticate')).toBe(`Bearer error="invalid_token", ${METADATA}`);
    expect(workerCalls()).toHaveLength(0);
  });

  it('nonInitializeWithoutTokenIs401NotBadRequest', async () => {
    expect((await post(await start(), verifyCall)).status).toBe(401);
  });

  it('rawWorkerKeyIs401', async () => {
    const res = await post(await start(), initialize, { Authorization: 'Bearer odin_12345678_secreto' });
    expect(res.status).toBe(401);
    expect(workerCalls()).toHaveLength(0);
  });

  it('validTokenOpensSessionAndCallsApiWithGrant', async () => {
    const { client } = await openSession(await start(), 'odin-at_A');
    await client.callTool({ name: 'verifyCitation', arguments: citations });
    expect(verifyCalls()).toHaveLength(1);
    for (const call of workerCalls()) {
      expect(call.headers['x-odin-grant']).toBe('grant-a');
      expect(call.headers['x-odin-internal']).toBe(INTERNAL);
      expect(call.authorization).toBeUndefined();
    }
  });

  it('refreshedTokenOfSameGrantKeepsSession', async () => {
    const url = await start();
    const { sessionId } = await openSession(url, 'odin-at_A');
    const res = await post(url, verifyCall, { 'mcp-session-id': sessionId, Authorization: 'Bearer odin-at_A2' });
    expect(res.status).toBe(200);
    await res.text();
    expect(verifyCalls().map((r) => r.headers['x-odin-grant'])).toEqual(['grant-a']);
  });

  it('tokenOfOtherGrantOnOpenSessionIs404', async () => {
    const url = await start();
    const { sessionId } = await openSession(url, 'odin-at_A');
    expect((await post(url, verifyCall, { 'mcp-session-id': sessionId, Authorization: 'Bearer odin-at_B' })).status).toBe(404);
    expect(verifyCalls()).toHaveLength(0);
  });

  it('revokedTokenOnOpenSessionIs401WithChallenge', async () => {
    const url = await start();
    const { sessionId } = await openSession(url, 'odin-at_A');
    grants.delete('odin-at_A');
    const res = await post(url, verifyCall, { 'mcp-session-id': sessionId, Authorization: 'Bearer odin-at_A' });
    expect(res.status).toBe(401);
    expect(res.headers.get('www-authenticate')).toContain('error="invalid_token"');
    expect(verifyCalls()).toHaveLength(0);
  });

  it('withoutIssuerIs401WithoutChallenge', async () => {
    const res = await post(await start({}), initialize, { Authorization: 'Bearer odin-at_A' });
    expect(res.status).toBe(401);
    expect(res.headers.get('www-authenticate')).toBeNull();
    expect(fake.requests).toHaveLength(0);
  });

  it('issuerWithoutInternalTokenRefusesToStart', async () => {
    fake = await startFakeApi(api);
    await expect(startHttpServer(fake.url, 0, '127.0.0.1', { issuer: ISSUER, internalToken: ' ' })).rejects.toThrow(
      'ODIN_MCP_INTERNAL_TOKEN',
    );
  });

  it('httpMalformedJsonIs400', async () => {
    const res = await post(await start(), '{"jsonrpc":', { Authorization: 'Bearer odin-at_A' });
    expect(res.status).toBe(400);
    expect(((await res.json()) as { error: { code: number } }).error.code).toBe(-32700);
  });

  it('httpBodyOverOneMegabyteIs413', async () => {
    const big = JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'initialize', params: { pad: 'x'.repeat(1024 * 1024) } });
    expect((await post(await start(), big, { Authorization: 'Bearer odin-at_A' })).status).toBe(413);
    expect(workerCalls()).toHaveLength(0);
  });

  it('httpBindsToLoopbackByDefault', async () => {
    delete process.env.MCP_HOST;
    fake = await startFakeApi(() => ({ status: 200, body: {} }));
    mcp = await startHttpServer(fake.url, 0);
    expect((mcp.address() as AddressInfo).address).toBe('127.0.0.1');
  });
});
