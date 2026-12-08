/**
 * Calls the Barkito REST API under /api/v1 (proxied to the backend by Vite and nginx). Errors come
 * back as RFC 9457 Problem Details and are thrown as ApiError with their status and detail.
 */

import { authorizationHeader, SessionLostError } from './auth';

export type ApiStatus = 400 | 401 | 403 | 404 | 409 | 422 | 429 | 500 | 502 | 503 | 504;

export class ApiError extends Error {
  constructor(
    readonly status: ApiStatus,
    message: string,
    /** The whole Problem Details body, for members beyond the detail (e.g. why it was refused). */
    readonly problem: Record<string, unknown> = {},
  ) {
    super(message);
  }
}

const BASE = '/api/v1';
const UNAUTHENTICATED = 401;
const UNREACHABLE = 503;
const NO_CONTENT = 204;
const MESSAGES: Partial<Record<number, string>> = {
  400: 'Check the fields and try again.',
  401: 'Sign in to continue.',
  403: 'Your role cannot do this.',
  404: 'Not found.',
  422: 'The request breaks a business rule.',
  429: 'Too many attempts. Try again in a few minutes.',
  502: 'A partner service is unavailable. Try again later.',
  504: 'The boat did not answer. Try again.',
};

async function problemOf(response: Response): Promise<ApiError> {
  let problem: Record<string, unknown> = {};
  try {
    problem = (await response.json()) as Record<string, unknown>;
  } catch {
    // Not a Problem Details body; fall back to a generic message.
  }
  const detail = typeof problem.detail === 'string' ? problem.detail : undefined;
  const message = detail ?? MESSAGES[response.status] ?? 'Something went wrong.';
  return new ApiError(response.status as ApiStatus, message, problem);
}

async function request<T>(
  method: 'GET' | 'POST' | 'PUT' | 'DELETE',
  path: string,
  body?: unknown,
): Promise<T> {
  let authorization: Record<string, string>;
  try {
    authorization = await authorizationHeader();
  } catch (error) {
    if (error instanceof SessionLostError) throw new ApiError(UNAUTHENTICATED, MESSAGES[401]!);
    throw error;
  }
  let response: Response;
  try {
    response = await fetch(`${BASE}${path}`, {
      method,
      headers: {
        ...authorization,
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(UNREACHABLE, 'The server cannot be reached.');
  }
  if (!response.ok) {
    throw await problemOf(response);
  }
  if (response.status === NO_CONTENT) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export const http = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body),
  put: <T>(path: string, body: unknown) => request<T>('PUT', path, body),
  delete: (path: string) => request<void>('DELETE', path),
};
