import { randomUUID } from 'node:crypto';
import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import { pathToFileURL } from 'node:url';
import { StreamableHTTPServerTransport } from '@modelcontextprotocol/sdk/server/streamableHttp.js';
import { isInitializeRequest } from '@modelcontextprotocol/sdk/types.js';
import { ApiError, createGrantApiClient } from './api/client.js';
import { introspect, resourceMetadataUrl, type OAuthConfig } from './oauth.js';
import { buildServer } from './server.js';

// Cada sesión recuerda el permiso del conector con el que se abrió: el id de sesión no sustituye al token.
type Session = { transport: StreamableHTTPServerTransport; grantId: string };
type Sessions = Map<string, Session>;
type Config = { apiUrl: string; issuer?: string; internalToken: string };

const MAX_BODY_BYTES = 1024 * 1024;

class HttpError extends Error {
  constructor(readonly status: number, message: string, readonly code = -32000) {
    super(message);
  }
}

/** Sin token válido: 401 con el desafío que lleva a la IA a los metadatos del recurso (RFC 9728). */
class Unauthorized extends Error {
  constructor(readonly invalidToken: boolean) {
    super('Hace falta conectar Odín de nuevo.');
  }
}

function reply(res: ServerResponse, status: number, message: string, code = -32000, headers: Record<string, string> = {}): void {
  res.writeHead(status, { 'Content-Type': 'application/json', ...headers });
  res.end(JSON.stringify({ jsonrpc: '2.0', error: { code, message }, id: null }));
}

const bearer = (req: IncomingMessage) => /^Bearer\s+(.+)$/i.exec(req.headers.authorization ?? '')?.[1];

async function readBody(req: IncomingMessage): Promise<unknown> {
  if (req.method !== 'POST') return undefined;
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of req) {
    size += (chunk as Buffer).length;
    if (size <= MAX_BODY_BYTES) chunks.push(chunk as Buffer);
  }
  if (size > MAX_BODY_BYTES) throw new HttpError(413, 'La petición supera el tamaño máximo de 1 MB.');
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  } catch {
    throw new HttpError(400, 'El cuerpo de la petición no es JSON válido.', -32700);
  }
}

/** Cada petición se comprueba contra la API: revocar la clave corta también las sesiones abiertas. */
async function authenticate(config: Config, req: IncomingMessage): Promise<string> {
  const token = bearer(req);
  if (!config.issuer) throw new Unauthorized(false);
  if (!token) throw new Unauthorized(false);
  const grantId = await introspect(config.apiUrl, config.internalToken, token);
  if (!grantId) throw new Unauthorized(true);
  return grantId;
}

async function openSession(config: Config, grantId: string, sessions: Sessions) {
  const server = await buildServer(createGrantApiClient(config.apiUrl, grantId, config.internalToken));
  const transport: StreamableHTTPServerTransport = new StreamableHTTPServerTransport({
    sessionIdGenerator: randomUUID,
    onsessioninitialized: (id): void => {
      sessions.set(id, { transport, grantId });
    },
  });
  transport.onclose = () => transport.sessionId && sessions.delete(transport.sessionId);
  await server.connect(transport);
  return transport;
}

async function route(config: Config, sessions: Sessions, req: IncomingMessage, res: ServerResponse): Promise<void> {
  const grantId = await authenticate(config, req);
  const body = await readBody(req);
  const sessionId = req.headers['mcp-session-id'];
  const existing = typeof sessionId === 'string' ? sessions.get(sessionId) : undefined;
  if (existing) {
    if (existing.grantId !== grantId) return reply(res, 404, 'Sesión MCP no encontrada.');
    return existing.transport.handleRequest(req, res, body);
  }
  if (sessionId || !isInitializeRequest(body)) return reply(res, 400, 'Sesión MCP no válida o no iniciada.');
  const transport = await openSession(config, grantId, sessions);
  return transport.handleRequest(req, res, body);
}

function challenge(config: Config, invalidToken: boolean): Record<string, string> {
  if (!config.issuer) return {};
  const error = invalidToken ? 'error="invalid_token", ' : '';
  return { 'WWW-Authenticate': `Bearer ${error}resource_metadata="${resourceMetadataUrl(config.issuer)}"` };
}

function fail(config: Config, res: ServerResponse, error: unknown): void {
  if (res.headersSent) return;
  if (error instanceof HttpError) return reply(res, error.status, error.message, error.code);
  if (error instanceof Unauthorized) return reply(res, 401, error.message, -32000, challenge(config, error.invalidToken));
  if (error instanceof ApiError && error.status === 401) {
    return reply(res, 401, 'Hace falta conectar Odín de nuevo.', -32000, challenge(config, true));
  }
  reply(res, 500, 'Error interno del servidor MCP.');
}

/**
 * El MCP remoto. Solo acepta tokens del conector OAuth de Odín (con {@code issuer}); sin emisor responde 401 a todo.
 * Con emisor y sin secreto interno no arranca: no podría comprobar ningún token.
 */
export function startHttpServer(
  apiUrl: string,
  port: number,
  host = process.env.MCP_HOST ?? '127.0.0.1',
  oauth: OAuthConfig = {},
): Promise<Server> {
  const issuer = oauth.issuer?.trim().replace(/\/+$/, '') || undefined;
  const internalToken = oauth.internalToken?.trim() ?? '';
  if (issuer && !internalToken) {
    return Promise.reject(new Error('Falta ODIN_MCP_INTERNAL_TOKEN: sin él no se pueden comprobar los tokens.'));
  }
  const config: Config = { apiUrl, issuer, internalToken };
  const sessions: Sessions = new Map();
  const server = createServer((req, res) => {
    route(config, sessions, req, res).catch((error) => fail(config, res, error));
  });
  return new Promise((resolve) => server.listen(port, host, () => resolve(server)));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const apiUrl = process.env.ODIN_API_URL;
  if (!apiUrl) {
    console.error('Falta ODIN_API_URL en el entorno.');
    process.exit(1);
  }
  await startHttpServer(apiUrl, Number(process.env.MCP_PORT ?? 8090), undefined, {
    issuer: process.env.ODIN_OAUTH_ISSUER,
    internalToken: process.env.ODIN_MCP_INTERNAL_TOKEN,
  }).catch((error: unknown) => {
    console.error(error instanceof Error ? error.message : error);
    process.exit(1);
  });
}
