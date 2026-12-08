# Deployment and operations

## Email verification

New accounts are created only after a six-digit email code is verified. Existing accounts remain usable. Codes expire after 10 minutes, are single-use, and are stored as BCrypt hashes alongside the hashed pending password. Pending registrations persist across restarts. Verification allows five incorrect attempts per hourly window; sending is limited to five codes per email per hour with at least 60 seconds between requests. Resending invalidates the old code without resetting failed attempts. Registration POSTs require CSRF tokens.

Gmail API is preferred when these environment variables are present:

- `GMAIL_CLIENT_ID`
- `GMAIL_CLIENT_SECRET`
- `GMAIL_REDIRECT_URI`
- `GMAIL_REFRESH_TOKEN`
- `GMAIL_FROM`, defaulting to `hotdevjobs.co@gmail.com`

The OAuth client ID, client secret and redirect URI identify the app. The refresh token is created once when `hotdevjobs.co@gmail.com` authorizes the app with the `https://www.googleapis.com/auth/gmail.send` scope. Without `GMAIL_REFRESH_TOKEN`, Gmail cannot send unattended OTP emails from Render.

After `GMAIL_CLIENT_ID`, `GMAIL_CLIENT_SECRET` and `GMAIL_REDIRECT_URI` are deployed, open `/oauth2/gmail/start`, sign in as `hotdevjobs.co@gmail.com`, approve access, then copy the returned value into Render as `GMAIL_REFRESH_TOKEN`. Redeploy after adding it.

Resend is used when Gmail variables are incomplete or a Gmail token/send request fails, if both Resend settings are present. Both providers receive the same code. A Gmail timeout can mean it accepted the message, so in that case two emails containing the same code may arrive. No account is created if all configured providers fail.

1. Create a [Resend](https://resend.com) account and [verify a domain you own](https://resend.com/docs/dashboard/domains/introduction) by adding its DNS records. A Gmail address or the shared `onrender.com` domain cannot be your verified sender domain.
2. Create a sending API key. In Render -> your service -> Environment, add `RESEND_API_KEY`.
3. Add `EMAIL_FROM`, for example `HotDevJobs <verify@your-domain.com>`, using the verified domain. Keep `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `OPENROUTER_API_KEY`, and optional `OPENROUTER_MODEL`.
4. Save and redeploy. Register a test account, confirm the code arrives, verify it, and sign in. Automated tests mock email delivery and do not verify the live sender.

Delivery uses HTTPS APIs, since [Render free services block SMTP ports](https://render.com/docs/free). No SMTP password is needed. Missing settings or delivery failure prevent new registration and show an error; existing users can still sign in. `/health` does not check email delivery. Check sending quotas in the provider dashboard.
### Diagnosing failed email delivery

Look for `Email delivery failed` in Render logs. Only the stage, HTTP status and an allowlisted reason are logged; provider response bodies, addresses, codes and credentials are excluded.

| Log | Operator action |
| --- | --- |
| `stage=gmail-token reason=invalid_grant` | Reauthorize the sender using `/oauth2/gmail/start`, replace `GMAIL_REFRESH_TOKEN` in Render and redeploy. Confirm the token belongs to the configured OAuth client. |
| `stage=gmail-token reason=invalid_client` | Check the client ID/secret pair in Render. |
| `stage=gmail-send status=403` | Check that Gmail API is enabled, the sender granted `gmail.send`, and the account has not reached its sending limits. |
| `stage=resend-send status=403` | Check the API key's permissions and that `EMAIL_FROM` uses a verified domain; Resend's test sender cannot send to arbitrary signup addresses. |
| `status=0 reason=transport-error` | Check provider availability and outbound connectivity. Requests have a 5-second connect and 10-second read timeout. |

Google external OAuth apps in **Testing** normally receive refresh tokens that expire after seven days for Gmail scopes. Review the app's publishing status and Google's production requirements, then reauthorize the sender; do not assume a token lasts indefinitely. See [Google's token expiration documentation](https://developers.google.com/identity/protocols/oauth2#expiration) and [Resend's error reference](https://resend.com/docs/api-reference/errors).

`GMAIL_REDIRECT_URI` is required for reconnecting OAuth, not for normal sending. Keep the refresh token and client secret in Render's secret environment settings, never in source control or screenshots.

### Browser error recovery

`GET /register/new` redirects to `/register`; signup still requires a CSRF-protected POST. Failed submissions redirect back with a one-time message, email and role, never the password. Refreshing that page does not send another code. Browser error dispatches render `templates/error.html` with recovery links and retain their HTTP status (including 403, 404, 405 and 500). JSON error responses remain handled by Spring Boot; exception messages and stack traces are excluded.

## Search and recommendations

Public search and dashboard results are paginated in groups of 12. Experience filters match jobs whose stated requirement range overlaps the selected years; jobs without stated experience appear under “Not specified”. New job posts support nullable `min_experience_years` and `max_experience_years` columns, created through the existing Hibernate schema-update configuration. Existing posts use explicit year ranges in their descriptions until a recruiter supplies structured values.

Only GET requests for `/job-details-apply/{id}` are public. Applying, saving, editing and accessing profiles remain authenticated; applicant lists are rendered only for the posting recruiter.

The September 13 expansion added 350 sample postings (200 India; 50 each UK, US and Canada). The catalogue contains 478 jobs, including the eight original non-seeded postings. On September 26, the sample notices and hidden demo markers were removed from the 470 seeded descriptions, and the `(Demo)` suffix was removed from 20 company names.

`GET /api/search/jobs?q=...` suggests titles, keywords and companies from posted jobs. `GET /api/search/locations?q=...` combines posted cities/states/countries with [Open-Meteo geocoding](https://open-meteo.com/en/docs/geocoding-api), based on GeoNames data. The demo's non-commercial geocoding endpoint needs no key; commercial use requires the appropriate provider plan. Results are bounded and cached; manual search works during provider failures.

The dashboard renders 12 jobs per page and preserves filters, sort and applied/saved views while paging. Ranking runs locally using target role, headline and skills. Preferred city and workplace are secondary signals for relevant jobs; no profile data goes to an AI service. If nothing matches, posting date determines order. Explicit Newest and Title sorting remain available. The current implementation ranks the matching collection in memory before slicing the page; a larger catalogue should move ranking and paging into database queries.

## Optional AI assistant

The dashboard now includes two AI workflows:

- Job seekers: enter a target role and skills to generate interview questions and a practice plan.
- Recruiters: enter a role and requirements to generate a job-description draft, then review and copy it into the existing job-posting form.

Create a key at [OpenRouter](https://openrouter.ai/settings/keys) and give it a spending limit. Requests go through OpenRouter rather than straight to Google, because the Gemini API's free tier rejected calls from the Render server with `400 FAILED_PRECONDITION`.

Set the following in your IDE's run configuration, Windows environment variables, or Render's secret environment variables, then restart the application:

```text
OPENROUTER_API_KEY=your-key
OPENROUTER_MODEL=openai/gpt-4.1-mini
```

`OPENROUTER_MODEL` is optional and defaults to the model above; any ID from [openrouter.ai/models](https://openrouter.ai/models) works. Match explanations need a model that supports JSON output. Never put the key in HTML, JavaScript, Git, or screenshots.

The browser calls the authenticated Spring endpoint `POST /api/ai/assist`; the backend calls OpenRouter's [chat completions API](https://openrouter.ai/docs/api-reference/chat-completion). The server selects the task from the signed-in user's role. Requests require explicit consent, contain at most 3,000 characters, and are limited to one request per 30 seconds per session. Connection/read timeouts and output limits keep requests bounded. The UI handles missing configuration, quota errors and failed requests, and renders responses as plain text.

Only text deliberately entered into the assistant is sent. Profiles, resumes, applications and database records are not automatically shared. Check the data policies in your OpenRouter privacy settings, since they decide which providers may receive this text. AI output is a draft for human review, and is never automatically published or used to rank applicants.

Without a key, all other portal features work and the assistant explains that it has not been configured. Live provider calls require your own key; automated tests mock the provider. Before a larger public rollout, add account-level quotas backed by a shared store (the current session limit resets on a new session), and choose a provider/data policy suitable for your users.

Potential follow-up AI features: a user-approved resume feedback tool, cover-letter drafting from verified experience, and skill-gap explanations against a selected role. These are not implemented yet.

## Verification

Run `mvn test`. Dashboard tests cover role-specific rendering, recruiter search ownership, applied/saved views, sorting, empty states, and AI authorization/validation/throttling. Provider tests cover response parsing and safe error handling without making external AI calls.

To export rendered dashboard fixtures for visual inspection, run `mvn test -Dtest=DashboardTests -Ddashboard.preview=true`. HTML files are written under the ignored `target/dashboard-preview` directory using mock data only.

## Render health check and UptimeRobot

`GET /health` returns HTTP 200 and `{"status":"UP"}` without authentication, database queries, or AI requests. It also supports HEAD and disables caching. This is a process liveness check, not a database readiness check. The Render blueprint uses `/health`. For a manually managed service, set **Settings → Health Checks → Health Check Path** to `/health` after deployment.

1. Deploy these changes. Open `https://job-portal-0lgp.onrender.com/health` and confirm the JSON above. The first request can still have a cold start.
2. Sign in to [UptimeRobot](https://uptimerobot.com/) and select **Add New Monitor**.
3. Choose **HTTP(s) / Website** and name it **HotDevJobs health**.
4. Enter `https://job-portal-0lgp.onrender.com/health` (replace the hostname if yours differs).
5. Set the interval to **5 minutes**, use GET if offered, and select your alert contact. No authentication, API key or custom headers are needed.
6. Create the monitor and confirm it becomes **Up**.

See the official [UptimeRobot setup guide](https://help.uptimerobot.com/en/articles/11358364-how-to-create-your-first-monitor-on-uptimerobot-quick-setup-guide). The monitor must be created in your account; this code does not create it or deploy itself.

[Render's free-service documentation](https://render.com/docs/free) specifies 15 minutes without inbound traffic before sleep and 750 free instance hours per workspace each month. Five-minute external checks should prevent ordinary inactivity sleep while they reach the service, but cannot guarantee uptime during restarts, outages or quota exhaustion. One service running continuously uses up to 744 hours in a 31-day month; other free services share the same allowance. Render's internal health checks do not replace the external monitor for this purpose.

## Remember me (7 days)

The login form has a "Keep me signed in for 7 days" checkbox, ticked by default. It sets a signed `remember-me` cookie so returning users are signed in without the password check, which takes 1-2 s on Render's free CPU. Signing out, or changing/resetting the password, invalidates the cookie.

- **`REMEMBER_ME_KEY`** signs the cookie and must stay the same across deploys. The Render blueprint generates it once (`generateValue: true`). For a manually managed service, add it under Environment with a long random value (e.g. `openssl rand -hex 32`). If it is missing, the app logs a warning and uses a random key, so every deploy signs remembered users out.

## Database keep-warm probe

`GET /health/db` is public, uncached, and runs `SELECT 1` against TiDB, returning `{"status":"UP","database":"UP","latencyMs":N}` or `503` with `DOWN`. Add it as a second UptimeRobot HTTP monitor (5-minute interval) to keep the database and connection pool warm and to get alerts when the database is unreachable. Keep Render's health check on `/health`, which never touches the database, so a database hiccup cannot restart the service or fail a deploy. The probe costs a negligible share of TiDB Starter's free 50M monthly Request Units.

The connection pool pings idle connections every 60 s and recycles them after 5 minutes, below the 340 s idle timeout of TiDB Cloud public endpoints, so requests after a quiet period do not stall on dropped connections.

## Redis caching

Two read-heavy queries are cached in Redis via Spring's `@Cacheable`:

| Cache | Method | Key | TTL | Evicted when |
|---|---|---|---|---|
| `jobCount` | `JobPostActivityService.countAll()` | `jobCount::all` | 10 min | a job is created or edited |
| `recruiterJobs` | `JobPostActivityService.getRecruiterJobs(id)` | `recruiterJobs::<recruiterId>` | 5 min | a job is created/edited or a candidate applies |

Values are stored as plain JSON. Configuration lives in `config/CacheConfig.java`. If Redis is down, cache errors are logged and requests fall back to the database.

- **Render:** the blueprint creates a free Key Value instance `jobportal-cache` (25 MB, no persistence, internal-only) and injects its internal URL as `REDIS_URL`. For a manually managed service, create a Key Value instance in the same region and set `REDIS_URL` to its **Internal Key Value URL**.
- **Local:** run `docker run -d --name redis -p 6379:6379 redis`, start the app, load the dashboard, then inspect with `docker exec -it redis redis-cli` → `KEYS *`, `GET jobCount::all`, `TTL jobCount::all`.
- **Disable caching:** set `CACHE_TYPE=none` (or `simple` for an in-memory cache without Redis).

## Uploaded files

Profile photos and resumes are stored in the database (`stored_file` table), not on disk, because Render's free disk is wiped on every deploy.

- One row per user and file type: re-uploading replaces the previous file, so storage does not grow with repeat uploads.
- Photos (candidate and recruiter) are re-encoded to a JPEG with the longest side 320px, typically 10–40 KB, whatever the original size.
- Resumes must be real PDFs (checked by file signature) of at most 3 MB, the same limit as resume text extraction. They are stored unchanged so ATS scoring can read the text.
- Candidate photos and resumes are only served to the candidate and recruiters they applied to. Recruiter photos are public and cached by browsers for a week; each upload gets a new name, so a new photo shows immediately.
- Files uploaded before this change lived on the old disk and are gone; affected users need to re-upload. Profiles without a stored photo show their initial.

## Application workflow and resume comparison

- `/applications` gives candidates their own applications, 12 per page, with per-application timelines.
- `/recruiter/candidates` queries only the signed-in recruiter's applications, 24 per page, filtered in the database by job, status, name/skill and experience. Columns group the current page by status.
- `/applications/{id}` is visible only to the applicant and posting recruiter. Only the posting recruiter can change status or private notes. Returning to an earlier status is allowed to correct a decision; history is retained. A revision check under a database row lock prevents stale submissions overwriting changes.
- Existing application rows with a null status display as Applied. Hibernate schema update adds nullable status, recruiter notes and workflow revision fields, plus the application status event table. Initial timeline entries use the existing application date.
- Resume/profile access is limited to the candidate and recruiters whose jobs they applied to, including direct candidate-file URLs.
- `/resume-comparison/{jobId}` is candidate-only. Text PDFs up to 3 MB and 10 pages can be extracted from the profile resume. Scanned, encrypted, missing or unsupported files fall back to manual text entry. Candidates must review and consent before text is sent to the AI provider; extracted and generated text is not persisted by this feature.
- Comparison shares the 30-second AI cooldown and existing `OPENROUTER_API_KEY`/`OPENROUTER_MODEL` configuration. No additional environment variables are required. Provider calls are mocked in automated tests.

### AI studio

`/ai` holds the AI tools, one tab each. The page only renders forms; every tool is a JSON endpoint under `/api/ai/`, protected like `/api/ai/assist` (an `X-Requested-With: HotDevJobs` header, a consent flag, and the shared 30-second limit per session).

| Endpoint | Who | What the model receives |
| --- | --- | --- |
| `POST /api/ai/job-search` | Job seekers | Profile summary with location preferences, an optional request, optionally the PDF resume text with emails, phone numbers, links and the person's name removed, and up to 30 open jobs they have not applied to, ranked by keywords first |
| `POST /api/ai/roadmap` | Job seekers | Profile summary, goal, hours per week and number of weeks |
| `POST /api/ai/candidates` | Recruiters | The role, and up to 30 of the recruiter's own applicants as `CANDIDATE n` summaries. Pay, location and notice period are filtered on the server and never sent |

Picks and suggestions must name an item from the list sent and quote its text, or they are dropped and counted. Roadmap strengths must quote the profile, and links are stripped from roadmap text. `AiStudioLiveTests` calls the real model with `-Dlive.ai=true` and `OPENROUTER_API_KEY` set.

Email delivery remains unchanged. `spring-boot-starter-mail` provides an SMTP client, not an email delivery service. Render free web services block outbound ports 25, 465 and 587, so Gmail SMTP is unavailable there. The existing HTTPS mail integration avoids those ports. Sending specifically as a Gmail account through HTTPS requires a separate Gmail API OAuth setup.
