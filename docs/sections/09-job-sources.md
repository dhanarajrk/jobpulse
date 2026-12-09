## 9. Job Sources (legal only)

### 9.1 Interface

```java
public interface JobSource {
    String id();                                   // "greenhouse", "lever", "adzuna"
    boolean supports(SearchRequest req);
    List<RawJob> fetch(SearchRequest req);         // must respect timeout; may throw
}
```

Each adapter has its own Resilience4j circuit breaker, retry and 8 second timeout. One failing source never fails the search; the SSE stream emits `source_error` and continues. New sources are one class plus config.

### 9.2 Normalized job

```json
{
  "id": "sha256(source + sourceJobId)",
  "source": "greenhouse",
  "title": "string",
  "company": "string",
  "location": "string",
  "country": "IN | null",
  "state": "string | null",
  "city": "string | null",
  "remote": true,
  "employmentType": "full-time|internship|contract|null",
  "experienceHint": "0-2 years | null",
  "description": "plain text, HTML stripped",
  "applyUrl": "https://...",
  "postedAt": "ISO-8601 instant | null",
  "fetchedAt": "ISO-8601 instant",
  "skillsDetected": ["Java", "Spring Boot"]
}
```

If `postedAt` is null, show the job with a "date unknown" badge and rank it below dated jobs.

### 9.3 Sources in scope

**A. Public ATS endpoints** (freshest, no key). `companies.yml` holds company slugs per ATS (the author fills it; start with 30-50 India-based product companies and startups, mostly Bangalore, plus global companies that hire in India).
- Greenhouse: `https://boards-api.greenhouse.io/v1/boards/{slug}/jobs?content=true`
- Lever: `https://api.lever.co/v0/postings/{slug}?mode=json`
- **VERIFY** exact response shapes and field names.

**B. Keyed free API.** Adzuna (country code from the search, default `in`; pass the state or city as location; max-days-old filter). **VERIFY** endpoint, parameters, supported countries, India coverage and free quota. Disabled automatically if keys are missing or the country is unsupported.

**C. Deep links (never fetched).** For LinkedIn, Naukri, Indeed and Foundit, build a pre-filtered search URL from keywords and location with the site's "past 24 hours / past week" parameter. Shown in a "Search on portal" panel, not scored. Templates live in `deeplinks.yml`. **VERIFY** current URL parameters.

Other adapters (Ashby, Jooble, JSearch, Remotive, Arbeitnow) are NOT in scope; the interface allows adding them later.

### 9.4 Query generation

From the profile, up to 8 queries: `"{targetTitle} {topSkill}"`, `"{targetTitle} fresher"` (only if `isFresher`), `"{skill1} {skill2} developer"`, plus generic-title queries from `generic-titles.json` such as `"Software Engineer {topSkill}"`, `"Software Developer"` and, only if `isFresher`, `"Associate Software Engineer"` and `"Graduate Engineer Trainee"`. Each query carries the search location (state or city, and country). ATS sources list all jobs per company, so fetch everything and keep a job when it passes the filters in 9.8 and 9.9.

### 9.5 Pipeline

```
fan-out (virtual threads, per-source timeout 8s)
  -> normalize -> strip HTML -> freshness filter -> dedupe -> batch score
  -> cache in Redis -> emit SSE batch
```

### 9.6 Deduplication

Key: lowercase `company|normalizedTitle|normalizedLocation`, normalization strips punctuation and suffixes like "- Bangalore" or "(Remote)". On collision keep the newest `postedAt`, preferring an `applyUrl` on the company's own ATS.

### 9.7 Caching

- `jobs:{source}:{queryHash}` TTL 15 minutes. `search:{searchId}` TTL 1 hour (also keeps full job descriptions for Phase 2). The search state records `ownerId`; every `/searches/{id}` endpoint returns 404 to anyone else.
- A cache failure falls back to a live call. Never cache keys or resume text.
- `refresh=true` on a search bypasses the cache (the UI's Refresh button).

### 9.8 Location filter (country scope)

- Resolve each job's location text with `locations.json` to country, state and city.
- Keep a job if its country equals the search country, or if it is remote and its text names the search country (for example "Remote - India").
- Drop worldwide-remote jobs and jobs in other countries unless `includeGlobalRemote=true`.
- A job whose location cannot be resolved is kept only if its source is already country-scoped (for example Adzuna with `in`); otherwise drop it.
- `scope` narrows what is kept: `city` (preferred cities only), `state`, or `country` (default). Closeness is also rewarded in scoring (section 10).

### 9.9 Relevance filter (runs before scoring)

- Keep a job if it has at least 2 matched skills, or if its title matches `targetTitles` (fuzzy 0.8 or higher) and it has at least 1 matched skill. A generic title therefore passes on skills alone.
- Experience gate (skipped when `includeSeniorRoles=true`): drop a job whose parsed minimum required years is greater than `floor(totalExperienceMonths / 12) + 1`. A job with no experience information is kept.
- The UI's default minimum score is 40, so the list is mostly strong matches.
