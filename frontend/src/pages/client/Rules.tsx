import { useEffect, useState, type FormEvent } from 'react';
import {
  ApiError,
  changeRulesOfUse,
  changeSlaHours,
  loadRulesOfUse,
  loadSlaDeadlines,
  useStore,
  type Settings,
} from '../../api/store';
import { Alert, PageHead } from '../../components/ui';
import { RULES, RULES_OF_USE_LIMITS, rulesOfUseProblem } from '../../domain/rules';
import type { RulesOfUse, TicketType } from '../../domain/types';
import { TICKET_LABEL } from '../../lib/format';

type Result = { tone: 'ok' | 'danger'; text: string } | null;

/** The time `minutes` before `hhmm`, or a dash while the time is empty or incomplete. */
function minusMinutes(hhmm: string, minutes: number): string {
  if (!/^\d{2}:\d{2}$/.test(hhmm)) return '—';
  const [h, m] = hhmm.split(':').map(Number);
  const total = h * 60 + m - minutes;
  return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`;
}

function rulesOfUseOf(settings: Settings): RulesOfUse {
  return {
    maxTripMinutes: settings.maxTripMinutes,
    opensAt: settings.opensAt,
    closesAt: settings.closesAt,
    minDriverAge: { ...settings.minAge },
  };
}

/** US-26 + US-28: rules of use and SLA deadlines. New values apply to the next trips and tickets. */
export function Rules() {
  const settings = useStore((s) => s.settings);
  const loadError = useStore((s) => s.rulesOfUseError);
  const slaLoadError = useStore((s) => s.slaDeadlinesError);
  const saved = rulesOfUseOf(settings);
  // The results live here: saving changes the saved values, which remounts the form.
  const [tripsResult, setTripsResult] = useState<Result>(null);
  const [slaResult, setSlaResult] = useState<Result>(null);

  useEffect(() => {
    void loadRulesOfUse();
    void loadSlaDeadlines();
  }, []);

  return (
    <div className="stack">
      <PageHead
        eyebrow="Client backoffice"
        title="Rules of Use"
        lead="The rules the city sets for the service. Barkito enforces them on every reservation, unlock and ticket."
      />
      {loadError && <Alert tone="danger">{loadError}</Alert>}
      {slaLoadError && <Alert tone="danger">{slaLoadError}</Alert>}

      <div className="grid-2">
        {/* A new form whenever the saved rules change, so the draft starts from them. */}
        <TripsForm
          key={JSON.stringify(saved)}
          saved={saved}
          result={tripsResult}
          onResult={setTripsResult}
        />
        <SlaForm
          key={JSON.stringify(settings.slaHours)}
          saved={settings.slaHours}
          result={slaResult}
          onResult={setSlaResult}
        />
      </div>
    </div>
  );
}

/** US-26: the maximum trip duration, the operating hours and the minimum ages, saved to the API. */
interface FormProps<T> {
  saved: T;
  result: Result;
  onResult: (result: Result) => void;
}

function TripsForm({ saved, result, onResult: setResult }: FormProps<RulesOfUse>) {
  const [draft, setDraft] = useState<RulesOfUse>(saved);
  const [saving, setSaving] = useState(false);
  const dirty = JSON.stringify(draft) !== JSON.stringify(saved);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const problem = rulesOfUseProblem(draft);
    if (problem) {
      setResult({ tone: 'danger', text: problem });
      return;
    }
    setSaving(true);
    try {
      await changeRulesOfUse(draft);
      setResult({
        tone: 'ok',
        text: 'Saved. The new rules apply to the next trips; trips in progress keep their rules.',
      });
    } catch (e) {
      setResult({
        tone: 'danger',
        text: e instanceof ApiError ? e.message : 'Something went wrong.',
      });
    } finally {
      setSaving(false);
    }
  }

  const age = (type: keyof RulesOfUse['minDriverAge'], value: number) =>
    setDraft({ ...draft, minDriverAge: { ...draft.minDriverAge, [type]: value } });

  return (
    <form className="card stack" aria-labelledby="trips-rules" onSubmit={submit} noValidate>
      <h2 id="trips-rules">Trips</h2>
      {result && <Alert tone={result.tone}>{result.text}</Alert>}
      <div className="field">
        <label htmlFor="max-trip">Maximum trip duration (minutes)</label>
        <input
          id="max-trip"
          name="maxTripMinutes"
          className="input"
          type="number"
          inputMode="numeric"
          min={RULES_OF_USE_LIMITS.maxTripMinutesFloor + 1}
          value={draft.maxTripMinutes}
          onChange={(e) => setDraft({ ...draft, maxTripMinutes: Number(e.target.value) })}
        />
        <p className="help">
          Users are warned 10 minutes before and at the limit; later minutes are overtime. Default{' '}
          {RULES.maxTripMinutes}.
        </p>
      </div>
      <div className="form-grid cols-2">
        <div className="field">
          <label htmlFor="opens">Opens at</label>
          <input
            id="opens"
            name="opensAt"
            className="input"
            type="time"
            value={draft.opensAt}
            onChange={(e) => setDraft({ ...draft, opensAt: e.target.value })}
          />
        </div>
        <div className="field">
          <label htmlFor="closes">Closes at</label>
          <input
            id="closes"
            name="closesAt"
            className="input"
            type="time"
            value={draft.closesAt}
            onChange={(e) => setDraft({ ...draft, closesAt: e.target.value })}
          />
        </div>
      </div>
      <p className="help">
        Reservations close one hold ({RULES.holdMinutes} min) before closing: last reservation at{' '}
        <strong className="num">{minusMinutes(draft.closesAt, RULES.holdMinutes)}</strong>, last
        unlock at <strong className="num">{minusMinutes(draft.closesAt, 1)}</strong>.
      </p>
      <div className="form-grid cols-2">
        <div className="field">
          <label htmlFor="age-standard">Minimum age, Standard</label>
          <input
            id="age-standard"
            name="minAgeStandard"
            className="input"
            type="number"
            inputMode="numeric"
            min={RULES_OF_USE_LIMITS.minDriverAgeFloor}
            value={draft.minDriverAge.STANDARD}
            onChange={(e) => age('STANDARD', Number(e.target.value))}
          />
        </div>
        <div className="field">
          <label htmlFor="age-xl">Minimum age, XL</label>
          <input
            id="age-xl"
            name="minAgeXl"
            className="input"
            type="number"
            inputMode="numeric"
            min={RULES_OF_USE_LIMITS.minDriverAgeFloor}
            value={draft.minDriverAge.XL}
            onChange={(e) => age('XL', Number(e.target.value))}
          />
        </div>
      </div>
      <div>
        <button type="submit" className="btn btn-primary" disabled={!dirty || saving}>
          Save Trip Rules
        </button>
      </div>
    </form>
  );
}

/** US-28: the SLA deadline of each ticket type, shown in hours and saved to the API in minutes. */
function SlaForm({ saved, result, onResult: setResult }: FormProps<Record<TicketType, number>>) {
  const [draft, setDraft] = useState(saved);
  const [saving, setSaving] = useState(false);
  const dirty = JSON.stringify(draft) !== JSON.stringify(saved);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSaving(true);
    try {
      await changeSlaHours(draft);
      setResult({ tone: 'ok', text: 'Saved. The new deadlines apply to the next tickets.' });
    } catch (e) {
      setResult({
        tone: 'danger',
        text: e instanceof ApiError ? e.message : 'Something went wrong.',
      });
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="card stack" aria-labelledby="sla-rules" onSubmit={submit} noValidate>
      <h2 id="sla-rules">SLA Deadlines</h2>
      {result && <Alert tone={result.tone}>{result.text}</Alert>}
      <p className="small muted">
        Time to close each ticket type. The clock runs within operating hours, except for towing.
      </p>
      <div className="form-grid cols-2">
        {(Object.keys(draft) as TicketType[]).map((type) => (
          <div className="field" key={type}>
            <label htmlFor={`sla-${type}`}>{TICKET_LABEL[type]} (hours)</label>
            <input
              id={`sla-${type}`}
              name={`sla${type}`}
              className="input"
              type="number"
              inputMode="decimal"
              min={0.5}
              step={0.5}
              value={draft[type]}
              onChange={(e) => setDraft({ ...draft, [type]: Number(e.target.value) })}
            />
          </div>
        ))}
      </div>
      <p className="help">
        Towing also needs a technician on site within 30 minutes. New deadlines apply to tickets
        opened afterwards.
      </p>
      <div>
        <button type="submit" className="btn btn-primary" disabled={!dirty || saving}>
          Save SLA Deadlines
        </button>
      </div>
    </form>
  );
}
