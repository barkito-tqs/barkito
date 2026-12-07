/**
 * The rules of use through the REST API (US-26): the client manager reads and changes the maximum
 * trip duration (BR12), the operating hours (BR6) and the minimum driver age per boat type (BR1).
 */

import type { RulesOfUse } from '../domain/types';
import { http } from './http';

export type { RulesOfUse };

export function getRulesOfUse(): Promise<RulesOfUse> {
  return http.get<RulesOfUse>('/rules-of-use');
}

/** Replaces the rules of use; a value outside the limits is refused with 422. */
export function saveRulesOfUse(rules: RulesOfUse): Promise<RulesOfUse> {
  return http.put<RulesOfUse>('/rules-of-use', rules);
}
