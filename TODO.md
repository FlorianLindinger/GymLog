# TODO

## Next up

- Log one set at a time: single wheel, or highlight the wheel that would be added next.
- Stats: pick which numbered cards to keep/change in the merged Stats screen.
- Check colors aren't too yellow/orange/red (and green). Ask AI for a fatigue weighting curve.

## Progress warnings

- Ask AI: sensible windows and limits for the no-increase and trend warnings (1RM and weights); how often to increase weight.
- "X days no increase": should going down and back up count as no increase? Maybe use a slope instead.
- Trend wording: show total change vs. %/month (open question, see chat).
- Don't print the +5 % threshold; just warn when below it.
- 1RM warning over time, so training less isn't an excuse.
- More warning options (ask AI): reps dropping faster than expected; decrease from first and from previous session (-> more rest or fewer sets).
- Make warnings easy to disable or snooze from the warning itself.
- Explain somewhere what feeds the exercise order (time frames, trainings, trends); maybe settings for durations/weights, or training counts instead of days.

## Exercise screen & history

- Make Y-axis larger in the exercise plot.
- Trend numbers inline in the gym overview.
- What does the 1RM color code in exercise history mean? Maybe red-to-green over 3-month windows. Maybe keep colors within exercise history.

## Body

- Make the enlarged Body plots nicer; maybe show all data lines.
- Faster scale sync: Withings API instead of Withings app -> Health Connect (about a day of work; needs a free developer account at developer.withings.com). Try first: Health Connect sync on in the Withings app and no battery restriction for it.

## Exercises & training

- Which exercises to do less of (e.g. shoulders)? Consider all machines.
- Forearms: find a wrist curl setup; cable wrist curls both ways; other exercises that add forearm/wrist work.
- More seat height numbers, only if it helps.
- Add other conceivable gym exercises to the catalog so they show green, including legs.
- Ask AI: what's bad for muscle growth and what I should add.
- Weg finden, vor dem Gym mehr zu essen, über den Tag verteilt (ask AI).

## General

- Save more power.

## Notes

- Dip Klimmzug 8,10, 28

## Manual tests

- Body: indicator for a new low/high in all-time or x-day history.
- Rest timer: fires with screen off, wakes screen, reaches the Huawei watch.

## At the end

- Redo screenshots and README; prepare release.
- Ask AI for more ideas; let a fresh AI review everything.
- Remove migration and backwards-compatibility code (assume all files are up to date; check whether files opened in a previous version are updated). Simplify, even if the file scheme changes.
