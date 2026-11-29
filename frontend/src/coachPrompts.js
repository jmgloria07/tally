// Every canned coach prompt (chips and tab buttons), kept in one place so wording can't drift between call sites.

// Coach "Weekly review" chip. Keeps its long text: trimmed versions dropped today's training or called today's meals a
// gap; its repeats reinforce the system rules instead of fighting them (coach-tuning T6).
export const WEEKLY_REVIEW_PROMPT =
  "Write my weekly review. Start from the 'at a glance' summary and use its numbers as given; use the daily lines for detail and the earlier blocks for comparison. Include any training logged today. Sections: what the logs show, wins, gaps in tracking, and one to three practical actions for next week. Do not infer a weight trend from fewer than two weigh-ins. Do not change my calorie or macro targets; if you think they should change, explain why and ask me.";

// Coach chip, Workout "Review with AI coach" and Overview "Plan my next workout" (coach-tuning T2).
// "ask one short question" matches the system rule; "ask for any missing details" made the model ask 5 at a time.
// No "Base loads on what I actually lifted": it overrode the system's planning rules and carried barbell loads
// onto Smith/cable replacements; the system rules already ground loads in the log (see T2, T3).
export const PLAN_WORKOUT_PROMPT =
  'Help me plan my next workout based on my recent sessions and my equipment. If something essential is missing, ask one short question; otherwise give the plan.';

// Coach "Meal idea" chip and the Nutrition tab's "Ask for a meal idea" button (coach-tuning T6).
// No "Ask about missing constraints rather than guessing": it made the model ask three questions at a time.
export const MEAL_IDEA_PROMPT = "Suggest a meal that fits what's left of today's targets and my dietary preferences.";
