## 1. Goal

A web app where a user uploads a resume (PDF or DOCX). The system:

1. Extracts text and builds a structured candidate profile (a free LLM first, with a rule-based parser as the fallback).
2. Searches legal job sources in real time for fresh postings located in the user's country (default India), ranking the user's state and cities first, that match the profile's skills and experience level (fresher or experienced).
3. Scores and ranks jobs deterministically, showing a match score, "why it matches" and "missing skills". Jobs with generic titles (for example "Software Engineer 1") are included when their description matches the candidate's skills.
4. Streams results to the UI as each source responds.
5. (Phase 2) On a button click for one chosen job, a small, bounded **tailor agent** rates the job out of 10, recommends Apply / Apply with changes / Skip, and tailors the resume into a one-page ATS-friendly PDF (Format 4: chronological, single column, sans-serif, keyword-dense).
6. Users sign in with Google. Each user's data (profiles, searches, saved searches) is private to that user.
7. A user can save a search and receive a daily email digest containing only new matching jobs.

Secondary goal: showcase **Spring Boot + microservices** (missing from the author's resume), so the final architecture must be genuinely service-based, and the project must be built to production standards (section 22) while staying on free tools.
