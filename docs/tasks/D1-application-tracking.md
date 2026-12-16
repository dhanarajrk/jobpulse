# D1: Application tracking page

Owner-requested override of the earlier "application tracker NOT used" spec line
(amended in `docs/JOB_FINDER_SPEC.md` section 4 and `docs/sections/04-tech-stack.md`).

## Build
Backend (package `notify` in notification-service, reusing its JPA/Flyway/JWT patterns; no new service or library):
- Table `job_application` (Flyway V3): owner, job snapshot (job id, title, company, location, apply link, source), resume used (`profile_id` + label resolved server-side from the profile), status, timestamps. Unique per owner + job.
- Endpoints `/api/applications`: `POST` mark applied (idempotent per owner + job, default status `WAITING_FOR_REPLY`), `GET ?page&size` paged list newest first, `PATCH /{id}` status (`WAITING_FOR_REPLY`, `INTERVIEWING`, `SELECTED`, `NOT_SELECTED`). Every row owner-checked via `OwnerResolver` (404 for others); rows purged on `user.deleted`.
- Gateway routes `/api/applications/**` to notification-service.

Frontend:
- "Mark applied" button on each results job card (spinner while saving, then a disabled "Marked applied").
- Applications page (`/applications`, header nav): apply link, resume used, applied date, status dropdown, server-side pagination (10/page).
- Light entrance/hover animation (`rise` in `index.css`, respects reduced-motion) on the applications, results, saved-searches, upload and profile pages.

## Tests
- Backend: create defaults to waiting-for-reply with the resume label, idempotent re-mark, validation, other users get 404 on status change, pagination.
- Frontend: Mark applied sends the job snapshot with the search profile; tracking page renders link/resume/status, status dropdown updates, Next pages through results.

## Do not
- No new microservice, library or state-management library; no automatic marking (click only, like the tailor agent).
