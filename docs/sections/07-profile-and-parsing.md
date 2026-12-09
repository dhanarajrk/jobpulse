## 7. Candidate Profile and Parsing

### 7.1 Profile schema (contract for both parsers)

```json
{
  "fullName": "string | null",
  "contact": { "email": "string | null", "phone": "string | null", "location": "string | null", "links": [ { "label": "GitHub", "url": "https://..." } ] },
  "headline": "string | null",
  "totalExperienceMonths": 0,
  "isFresher": true,
  "targetTitles": ["Java Backend Developer", "Full Stack Developer"],
  "skills": [
    { "name": "Spring Boot", "category": "framework", "level": "beginner|intermediate|advanced", "evidence": "short phrase from resume" }
  ],
  "education": [ { "degree": "string", "institution": "string", "startYear": 2020, "endYear": 2024 } ],
  "projects": [ { "name": "string", "techStack": ["React", "Node.js"], "summary": "string", "bullets": ["original bullet text"] } ],
  "workHistory": [ { "title": "string", "company": "string", "startDate": "2024-11", "endDate": "2025-04 | present", "months": 6, "bullets": ["original bullet text"] } ],
  "country": "IN",
  "state": "Karnataka",
  "preferredLocations": ["Bangalore", "Remote"],
  "searchKeywords": ["java", "spring boot", "react"]
}
```

Rules:
- `category` is one of `language`, `framework`, `database`, `cloud`, `tool`, `concept`, `soft`.
- Skill names are canonical via `skill-aliases.json` ("Springboot" becomes "Spring Boot", "NodeJS" becomes "Node.js"). Start with about 100 common skills.
- `country` is an ISO 3166 alpha-2 code (default `IN`). `state` and `preferredLocations` are resolved through `locations.json`.
- `contact` is filled by the local extractor from the raw text BEFORE PII stripping, is editable by the user, is stored with the profile until the user deletes it and is **never sent to any LLM**. The LLM schema and prompt exclude it. It is used only when rendering the downloaded resume. Provide two projections of the profile: `llm` (no `contact`) and `full`.
- `bullets` keep the candidate's original wording (verbatim, after PII stripping); dates use `YYYY-MM`.
- The user's UI edits overwrite parser output.

### 7.2 Rule-based parser (the fallback; no AI, no network)

- Split text into sections by headings (Skills, Projects, Experience/Internships, Education, Summary), tolerant of case and common variants.
- **Skills:** dictionary match against `skill-aliases.json` with word boundaries ("Java" must not match "JavaScript"; handle "C++", ".NET", "Node.js").
- **Level:** skill seen in Projects or Experience gets `intermediate`; only in a Skills list gets `beginner`. The rule-based parser never assigns `advanced`.
- **Experience:** parse date ranges ("Nov 2024 - Apr 2025") in the Experience/Internships section and sum months. `isFresher` is true when the total is under 12 months.
- **Education and projects:** best-effort extraction by section structure.
- **Bullets, dates and contact:** under each Experience or Project entry, collect the bullet lines (starting with •, - or *) verbatim into `bullets`; parse start and end dates to `YYYY-MM`; extract email, phone and links with regex into `contact` before PII stripping.
- **targetTitles:** derived from `title-rules.json` (for example Java plus Spring gives "Java Backend Developer"; React plus Node gives "Full Stack Developer"; React alone gives "Frontend Developer").
- **country, state, preferredLocations:** resolve known cities from `locations.json` (city, state, country and aliases such as Bengaluru and Bangalore) found in the text. The first city found gives the state and country; default country is `IN` when none is found; the user's UI choice overrides. Add "Remote" if the user allows it.
- **searchKeywords:** top skills by level and frequency.
- The parser is deterministic: same text gives the same profile.
