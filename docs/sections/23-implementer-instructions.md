## 23. Instructions to the Implementing Model

- Implement one checklist item at a time. Do not jump ahead to Stage B or Phase 2.
- Do not add libraries, services, sources or tools not listed here without asking.
- Where this spec says **VERIFY**, consult official documentation and note any deviation in `docs/api.md`.
- If a requirement conflicts with a provider's terms of service, stop and flag it.
- The app must work end to end with `AI_ENABLED=false` or no keys.
- The security rules in sections 20 and 22 are requirements, not suggestions. Add a test for each rule you implement.
- Never put a secret, token, resume text or contact detail in a log, a commit or a test fixture.
- Prefer small, tested, readable code. The author must be able to explain every part in an interview.
