import { ApiError } from './api/client.js';

export type OAuthConfig = { issuer?: string; internalToken?: string };

export const resourceMetadataUrl = (issuer: string) =>
  `${issuer.replace(/\/+$/, '')}/.well-known/oauth-protected-resource/mcp`;

/** El permiso al que pertenece un token de acceso vigente; undefined si no vale. Pregunta a la API cada vez. */
export async function introspect(apiUrl: string, internalToken: string, token: string): Promise<string | undefined> {
  let response: Response;
  try {
    response = await fetch(`${apiUrl.replace(/\/+$/, '')}/internal/oauth/introspect`, {
      method: 'POST',
      headers: { 'X-Odin-Internal': internalToken, 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ token }),
    });
  } catch {
    throw new ApiError(0, 'No se puede conectar con Odín.');
  }
  // Un rechazo aquí es de configuración (secreto interno o emisor), no del token: no se convierte en un 401.
  if (!response.ok) throw new Error(`La API rechazó la consulta interna del token (${response.status}).`);
  const result = (await response.json()) as { active?: boolean; grantId?: string };
  return result.active && result.grantId ? result.grantId : undefined;
}
