import { useState } from 'react';
import { api } from '../api.js';
import { MEAL_IDEA_PROMPT } from '../coachPrompts.js';
import { dayPhrase, daysAfter, daysBefore, fmt, numberToInput, plural, shortDay, toNumber, todayLocal } from '../format.js';
import { useLoad } from '../useLoad.js';
import { usePagedList } from '../usePagedList.js';
import Pager from '../components/Pager.jsx';
import { toast } from '../components/Toast.jsx';

function emptyForm(mealDate = todayLocal()) {
  return { mealDate, food: '', calories: '', proteinG: '', carbsG: '', fatG: '', notes: '' };
}

export default function Nutrition({ authEpoch, askCoach }) {
  const [form, setForm] = useState(() => emptyForm());
  const [editingId, setEditingId] = useState(null);
  // The day shown before Edit, put back by Cancel (see N4).
  const [dateBeforeEdit, setDateBeforeEdit] = useState(null);
  const [message, setMessage] = useState({ text: '', type: '' });
  const [saving, setSaving] = useState(false);

  // The form's date is the day the cards show; a cleared date field means today (see N3).
  const today = todayLocal();
  const shownDate = form.mealDate || today;

  // All three requests start on mount, in parallel. The targets come from the dashboard (see P4); the cards'
  // totals come from the shown day (see N1, N8).
  const meals = usePagedList('/api/meals', 'meals', 20, authEpoch);
  const dashboard = useLoad(() => api('/api/dashboard'), authEpoch);
  const day = useLoad(() => api(`/api/meals/daily-totals?date=${encodeURIComponent(shownDate)}`), authEpoch, shownDate);

  const list = meals.items || [];
  const targets = dashboard.data?.targets;
  // While a new day loads, the previous day's numbers stay, dimmed, still labelled with their own day (see N8).
  const cardsFailed = Boolean(day.error);
  const cardsDate = cardsFailed ? shownDate : (day.data?.date ?? shownDate);
  // On a narrow card the unit wraps under the number; keep the date itself on one line when it does.
  const cardsPhrase = dayPhrase(cardsDate, today).replace(/^on (.+)$/, (_, date) => `on ${date.replaceAll(' ', '\u00a0')}`);
  const cardValue = (key, digits) => (cardsFailed ? '—' : fmt(day.data?.[key] ?? 0, digits));

  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }));
  const showDay = (date) => setForm((f) => ({ ...f, mealDate: date }));

  function startEdit(meal) {
    // Remember the day only when Edit starts from a new entry, so Edit → Edit → Cancel still goes back to
    // where you were before editing (see N4).
    if (editingId === null) setDateBeforeEdit(shownDate);
    setEditingId(meal.id);
    setForm({
      mealDate: meal.mealDate,
      food: meal.food,
      calories: numberToInput(meal.calories),
      proteinG: numberToInput(meal.proteinG),
      carbsG: numberToInput(meal.carbsG),
      fatG: numberToInput(meal.fatG),
      notes: meal.notes,
    });
    setMessage({ text: '', type: '' });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function cancelEdit() {
    setEditingId(null);
    setForm(emptyForm(dateBeforeEdit ?? shownDate));
    setDateBeforeEdit(null);
    setMessage({ text: '', type: '' });
  }

  async function submit(event) {
    event.preventDefault();
    setSaving(true);
    setMessage({ text: 'Saving…', type: '' });
    const body = {
      mealDate: form.mealDate,
      food: form.food,
      calories: toNumber(form.calories),
      proteinG: toNumber(form.proteinG),
      carbsG: toNumber(form.carbsG),
      fatG: toNumber(form.fatG),
      notes: form.notes,
    };
    try {
      const saved = editingId
        ? await api(`/api/meals/${editingId}`, { method: 'PUT', body })
        : await api('/api/meals', { method: 'POST', body });
      // A new meal may belong on any page: show the first; an edit stays on this page (see P7).
      if (editingId) meals.refetch();
      else meals.firstPage();
      dashboard.reload();
      day.reload();
      setEditingId(null);
      setDateBeforeEdit(null);
      // Keep the date the meal was saved to, so backfilling a day means picking it once (see N4).
      setForm(emptyForm(body.mealDate));
      setMessage({ text: 'Saved.', type: 'success' });
      toast(editingId ? 'Meal updated' : 'Meal saved');
    } catch (e) {
      setMessage({ text: e.message, type: 'error' });
    } finally {
      setSaving(false);
    }
  }

  async function remove(meal) {
    if (!confirm(`Delete "${meal.food}"? This cannot be undone.`)) return;
    try {
      await api(`/api/meals/${meal.id}`, { method: 'DELETE' });
      toast('Meal deleted');
    } catch (e) {
      if (e.status !== 404) {
        toast(e.message, true);
        return;
      }
    }
    meals.refetch();
    dashboard.reload();
    day.reload();
    if (editingId === meal.id) cancelEdit();
  }

  return (
    <section className="page">
      <div className="section-intro">
        <div>
          <div className="eyebrow accent">FUEL YOUR DAY</div>
          <h2>Nutrition</h2>
          <p className="subtle">Log meals and use estimates when exact labels aren't available.</p>
        </div>
        <DayStepper date={shownDate} today={today} disabled={editingId !== null} onChange={showDay} />
      </div>

      <div className={`stats-grid nutrition-stats${day.loading && day.data ? ' refreshing' : ''}`}>
        <StatCard label="CALORIES" value={cardValue('calories')} unit={`kcal ${cardsPhrase}`} target={targets && `of ${fmt(targets.calories)} kcal`} />
        <StatCard label="PROTEIN" value={cardValue('proteinG', 1)} unit={`g ${cardsPhrase}`} target={targets && `of ${fmt(targets.proteinG)} g`} />
        <StatCard label="CARBS" value={cardValue('carbsG', 1)} unit={`g ${cardsPhrase}`} target={targets && `of ${fmt(targets.carbsG)} g`} />
        <StatCard label="FAT" value={cardValue('fatG', 1)} unit={`g ${cardsPhrase}`} target={targets && `of ${fmt(targets.fatG)} g`} />
      </div>
      {cardsFailed && <div className="form-message error stats-message">{day.error}</div>}

      <div className="content-grid form-layout">
        <article className="panel form-panel">
          <div className="panel-heading">
            <div>
              <div className="eyebrow">{editingId ? 'EDIT ENTRY' : 'NEW ENTRY'}</div>
              {/* Name the day a new meal will go to whenever it isn't today (see N7). */}
              <h3>
                {editingId
                  ? `Editing ${shortDay(shownDate, today)}`
                  : shownDate === today
                    ? 'Log food'
                    : `Log food · ${shortDay(shownDate, today)}`}
              </h3>
            </div>
            <span className="form-icon">◉</span>
          </div>
          <form className="form-grid" onSubmit={submit}>
            <label className="field span-2">
              Food or meal
              <input value={form.food} onChange={set('food')} placeholder="e.g. Rice, grilled fish, vegetables" maxLength={180} required />
            </label>
            <label className="field">
              Date
              <input type="date" value={form.mealDate} onChange={set('mealDate')} required />
            </label>
            <label className="field">
              Calories (kcal)
              <input inputMode="decimal" value={form.calories} onChange={set('calories')} placeholder="0" required />
            </label>
            <label className="field">
              Protein (g)
              <input inputMode="decimal" value={form.proteinG} onChange={set('proteinG')} placeholder="0" />
            </label>
            <label className="field">
              Carbs (g)
              <input inputMode="decimal" value={form.carbsG} onChange={set('carbsG')} placeholder="0" />
            </label>
            <label className="field">
              Fat (g)
              <input inputMode="decimal" value={form.fatG} onChange={set('fatG')} placeholder="0" />
            </label>
            <label className="field span-2">
              Notes (optional)
              <textarea value={form.notes} onChange={set('notes')} placeholder="Portion size, brand, meal type…" rows={2} maxLength={500} />
            </label>
            <div className="span-2 form-actions">
              <span className={`form-message ${message.type}`}>{message.text}</span>
              <div className="button-row">
                {editingId && (
                  <button type="button" className="button button-outline" onClick={cancelEdit}>
                    Cancel
                  </button>
                )}
                <button className="button button-primary" type="submit" disabled={saving}>
                  {editingId ? 'Save' : 'Save meal'} <span>→</span>
                </button>
              </div>
            </div>
          </form>
          <div className="form-footnote">
            Nutrition values are only as accurate as the information entered. The app does not look up food databases.
          </div>
        </article>
        <article className="panel tip-panel">
          <div className="tip-number">02 / NUTRITION</div>
          <h3>A useful estimate beats an empty log.</h3>
          <p>
            Use the package label when you have it. For home-cooked meals, enter a reasonable estimate and keep
            portions consistent.
          </p>
          <div className="tip-divider" />
          <button type="button" className="button button-outline full-width" onClick={() => askCoach(MEAL_IDEA_PROMPT)}>
            Ask for a meal idea
          </button>
        </article>
      </div>

      <article className="panel table-panel">
        <div className="panel-heading">
          <div>
            <div className="eyebrow">HISTORY</div>
            <h3>Recent meals</h3>
          </div>
          <span className="table-count">{plural(meals.total ?? 0, 'entry', 'entries')}</span>
        </div>
        {meals.error && <div className="form-message error history-message">{meals.error}</div>}
        <div className={`table-wrap${meals.refreshing ? ' refreshing' : ''}`}>
          <table className="stack">
            <thead>
              <tr>
                <th>Date</th>
                <th>Food</th>
                <th>Calories</th>
                <th>Protein</th>
                <th>Carbs</th>
                <th>Fat</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {list.length === 0 ? (
                <tr>
                  <td colSpan={7} className="empty-cell">
                    {meals.loading ? 'Loading…' : 'No meals logged yet.'}
                  </td>
                </tr>
              ) : (
                list.map((m) => (
                  <tr key={m.id}>
                    <td data-label="Date">{m.mealDate}</td>
                    <td data-label="Food" title={m.notes}>
                      <strong>{m.food}</strong>
                    </td>
                    <td data-label="Calories">{fmt(m.calories)}</td>
                    <td data-label="Protein">{fmt(m.proteinG, 1)} g</td>
                    <td data-label="Carbs">{fmt(m.carbsG, 1)} g</td>
                    <td data-label="Fat">{fmt(m.fatG, 1)} g</td>
                    <td className="row-actions">
                      <button type="button" className="delete-button edit-button" onClick={() => startEdit(m)}>
                        Edit
                      </button>
                      <button type="button" className="delete-button" onClick={() => remove(m)}>
                        Delete
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
        <Pager list={meals} />
      </article>
    </section>
  );
}

/**
 * ‹ day › plus Today, stepping the form's date (see N5). › stops at today; a later date can still be typed into
 * the form. Today keeps its space while hidden so the arrows never move under the pointer.
 */
function DayStepper({ date, today, disabled, onChange }) {
  const onToday = date === today;
  return (
    <div className={`day-stepper${disabled ? ' is-disabled' : ''}`} role="group" aria-label="Day shown on the cards">
      <button
        type="button"
        className="button button-outline day-step"
        aria-label="Previous day"
        disabled={disabled}
        onClick={() => onChange(daysBefore(date, 1))}
      >
        ‹
      </button>
      <span className="day-stepper-label" aria-live="polite">
        {shortDay(date, today)}
      </span>
      <button
        type="button"
        className="button button-outline day-step"
        aria-label="Next day"
        disabled={disabled || date >= today}
        onClick={() => onChange(daysAfter(date, 1))}
      >
        ›
      </button>
      <button
        type="button"
        className={`button button-outline day-today${onToday ? ' is-hidden' : ''}`}
        disabled={disabled || onToday}
        aria-hidden={onToday}
        onClick={() => onChange(today)}
      >
        Today
      </button>
    </div>
  );
}

function StatCard({ label, value, unit, target }) {
  return (
    <article className="stat-card compact">
      <div className="stat-top">
        <span>{label}</span>
      </div>
      <div className="stat-value">
        <span>{value}</span>
        <small>{unit}</small>
      </div>
      <div className="stat-foot">
        <span>{target || ' '}</span>
      </div>
    </article>
  );
}
