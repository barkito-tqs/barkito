import http from 'k6/http';
import { check, fail } from 'k6';

/** The backend of the Compose stack; its REST API is under /api/v1. */
export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

/** The seeded docks (DevDockSeeder), by id. */
export const DOCK_IDS = [1, 2, 3, 4, 5, 6].map((n) => `d0c0a000-0000-4000-8000-00000000000${n}`);

/** A 409 is the right answer when two users race for one boat or berth (SLO4), not an error. */
export const CREATED_OR_CONFLICT = http.expectedStatuses({ min: 200, max: 299 }, 409);

/** "No trip in progress" (404) is a plain answer when the user checks before a new trip. */
export const FOUND_OR_NONE = http.expectedStatuses({ min: 200, max: 299 }, 404);

export function params(token, tags = {}, extra = {}) {
  return {
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    tags,
    ...extra,
  };
}

export const get = (path, token, tags, extra) =>
  http.get(`${BASE_URL}/api/v1${path}`, params(token, tags, extra));

export const post = (path, body, token, tags, extra) =>
  http.post(`${BASE_URL}/api/v1${path}`, JSON.stringify(body), params(token, tags, extra));

export const put = (path, body, token, tags, extra) =>
  http.put(`${BASE_URL}/api/v1${path}`, JSON.stringify(body), params(token, tags, extra));

/** Fails the setup or teardown when a preparation request does not answer as expected. */
export function expectStatus(response, status, what) {
  if (!check(response, { [`${what}: ${status}`]: (r) => r.status === status })) {
    fail(`${what} answered ${response.status}: ${response.body}`);
  }
  return response;
}
