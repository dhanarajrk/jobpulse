## 10. Matching and Scoring (deterministic, 0-100)

| Component | Weight | Rule |
|---|---|---|
| Skill overlap | 50 | `matchedWeightedSkills / requiredWeightedSkills`; advanced 1.0, intermediate 0.7, beginner 0.4 |
| Title match | 10 | Fuzzy match of job title to `targetTitles` (token-set ratio or Jaro-Winkler, implemented in-house; 0.8 gives full points, scaled below). A **generic title** from `generic-titles.json` (for example "Software Engineer", "Software Developer", "SDE 1", "Associate Software Engineer", "Graduate Engineer Trainee") also earns full points when skill overlap is at least 40%, so a non-matching title never blocks a skill match |
| Experience fit | 20 | Compare the years the job requires to the candidate's experience. Full if in range, or if the job says fresher, entry level, graduate or trainee and `isFresher`. 50% if the candidate has 3+ years and the job is fresher-only. Reduced proportionally when the candidate is up to 1 year short; zero when 2 or more years short |
| Location fit | 10 | 10 in a preferred city, or remote in the country when the user accepts remote; 8 in the same state; 5 elsewhere in the country (jobs outside the country never reach scoring) |
| Freshness | 10 | Linear decay from 10 (today) to 0 (at max age); unknown date gets 0 |

Sort order: score descending, then newer `postedAt`. The filters in 9.8 and 9.9 run before scoring.

Also output `matchedSkills[]`, `missingSkills[]`, and 2-3 deterministic `reasons[]` (for example "Matches 6 of 8 required skills"). Pass `now` into the scorer; never read the clock inside it. Job skills come from the same dictionary matcher as the parser.
