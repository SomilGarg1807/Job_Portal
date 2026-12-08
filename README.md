# HotDevJobs

**A full-stack recruitment portal with personalized job discovery, recruiter workflows, and AI-assisted career preparation.**

[Explore the application](https://job-portal-0lgp.onrender.com/)

HotDevJobs brings job seekers and recruiters into one application. Candidates can discover relevant roles, build a professional profile, save opportunities, and apply. Recruiters can publish openings, review applicants, and manage their company profile.

## Core workflows

| Job seekers | Recruiters |
| --- | --- |
| Discover jobs matched to a target role and skills | Publish and edit detailed job postings |
| Search by keyword, company, location, and work arrangement | Review candidates who applied to their openings |
| Save opportunities and track submitted applications | View posting and application counts |
| Maintain skills, experience, preferences, and a resume | Maintain a recruiter and company profile |
| Prepare for interviews with AI-generated practice plans | Draft job descriptions with AI assistance |

## Features

- **Application tracking:** Applied, Shortlisted, Interview, Offered and Rejected statuses, with dated candidate timelines.
- **Recruiter candidate board:** filter applicants by job, status, name, skill and experience; review profiles and resumes, and keep private notes.
- **Safe workflow updates:** recruiter ownership checks, CSRF protection, retained history and stale-update detection.
- **Personalized discovery:** profile-based ordering prioritizes relevant roles and uses posting date when no useful match exists.
- **Focused browsing:** 12 jobs per page in public search and the dashboard, with sorting and filters for experience, employment type, workplace, and posting date.
- **Public job details:** visitors can read descriptions and requirements before signing in; applications, saved jobs, and recruiter tools require authentication.
- **Search suggestions:** title and company suggestions come from posted jobs; location suggestions cover cities, states, and countries.
- **Consistent controls:** keyboard-accessible location menus, responsive filters, clear selection states, and country/state/city inputs across profiles and job posting.
- **Complete profiles:** skills, experience, employment preferences, resumes, and recruiter company information.
- **Job management:** rich-text descriptions, ownership checks for editing, candidate review, and saved/applied views.
- **Account verification:** email-code verification with expiry, resend limits, and single-use codes.
- **Responsive design:** dedicated recruiter and job-seeker dashboards with profile completion, activity counts, and clear empty states.

The catalogue includes a varied sample collection across India, the UK, the US, and Canada, allowing the search and application workflows to be explored with realistic roles, skills, and experience levels.

## AI assistance

Google Gemini supports **job-description drafting**, **interview preparation**, and **resume-to-job comparison**. Candidates can review text extracted from their uploaded PDF, or paste relevant resume text, before comparing it with a selected job. The comparison highlights relevant evidence, requirements not evidenced, resume improvements and preparation topics.

The backend selects the assistant task from the signed-in user's role. Assistant requests require consent, enforce input limits, and apply a cooldown. Generated content remains a draft for the user to review. Credentials stay on the server. When embeddings are enabled, selected profile fields (role, headline, experience, skills and work preferences) and job text are sent for embedding automatically; resumes and contact details are excluded. Search phrases are also embedded with bounded calls and caching.

With embeddings enabled, job recommendations compare stored vectors and search combines keyword hits with related roles found by cosine similarity. Location, experience and other filters remain enforced. Missing or stale vectors and provider failures fall back to existing keyword/profile matching. Similarity is not a candidate suitability percentage.

Job seekers can also ask, with consent, **why a job matches their profile**. Gemini returns matches and gaps through Spring AI structured output, and each point must quote both the profile and the job word for word. Points whose quotes cannot be found in that text are dropped before the user sees them.

## Architecture

```mermaid
flowchart LR
    UI["Thymeleaf · CSS · JavaScript"] --> Security["Spring Security"]
    Security --> Controllers["Spring MVC controllers"]
    Controllers --> Services["Application services"]
    Services --> Persistence["Spring Data JPA · Hibernate"]
    Persistence --> Database[("MySQL / TiDB")]
    Services --> AI["Google Gemini"]
    Services --> Locations["Location API"]
```

Controllers handle requests, services coordinate application behavior, and repositories manage persistence. Entity relationships connect accounts, profiles, companies, locations, job posts, applications, and saved opportunities.

| Area | Technologies |
| --- | --- |
| Backend | Java 17, Spring Boot, Spring MVC |
| Security | Spring Security, BCrypt |
| Persistence | Spring Data JPA, Hibernate, MySQL-compatible database |
| Frontend | Thymeleaf, JavaScript, CSS, Bootstrap |
| AI integration | Spring AI (Google GenAI), Google Gemini, TiDB vector search |
| Tests | JUnit 5, Mockito, MockMvc, H2 |
| Build and delivery | Maven, Docker, Render |

## Quality and validation

Automated tests cover application startup, authentication redirects, recruiter ownership, dashboard rendering, profile validation, pagination, recommendation ordering, search-provider failures, AI request handling, and email verification.

Browser checks cover desktop and mobile layouts, keyboard navigation, location selection, filter controls, and the rich-text editor. The public `/health` endpoint supports service monitoring.

Semantic search quality is measured by a separate evaluation harness against an isolated database: 288 synthetic jobs, 40 graded queries, precision@5, recall@10 and MRR@10 for keyword, semantic and hybrid search and for each embedding strategy. Results are exploratory; see [eval/README.md](eval/README.md).

## Configuration

All credentials are supplied at runtime through environment variables. Nothing sensitive is committed to this repository.

**Required** — the application refuses to start without these, with a message naming what is missing:

| Variable | Purpose |
| --- | --- |
| `DB_URL` | JDBC URL of the MySQL-compatible database (TiDB Cloud in production) |
| `DB_USERNAME` | Database user |
| `DB_PASSWORD` | Database password |

**Required in production:**

| Variable | Purpose |
| --- | --- |
| `REMEMBER_ME_KEY` | Signs the 7-day "keep me signed in" cookie. Must stay stable across deploys; generate with `openssl rand -hex 32`. |

**Optional** — each feature disables itself cleanly when its variables are absent:

| Variable | Purpose |
| --- | --- |
| `OPENROUTER_API_KEY` | Enables every AI feature: the assistant, resume comparison, match explanations and the AI studio (`/ai`) |
| `OPENROUTER_MODEL` | Overrides the default model, `openai/gpt-4.1-mini` (any OpenRouter model ID) |
| `GEMINI_API_KEY` | Embeddings for semantic job matching only |
| `AI_EMBEDDING_ENABLED` and related `GEMINI_EMBEDDING_*` / `AI_*` settings | Semantic job matching with TiDB vector search (off by default); see [the AI package README](src/main/java/com/somil/jobportal/ai/README.md) |
| `RESEND_API_KEY`, `EMAIL_FROM` | Sends email codes through Resend, also used when configured Gmail delivery fails |
| `GMAIL_CLIENT_ID`, `GMAIL_CLIENT_SECRET`, `GMAIL_REFRESH_TOKEN`, `GMAIL_FROM` | Sends email codes through Gmail (preferred when configured); `GMAIL_REDIRECT_URI` is additionally required to connect/reconnect OAuth |
| `REDIS_URL`, `CACHE_TYPE` | Cache backend; set `CACHE_TYPE=none` to run without Redis |
| `PORT` | HTTP port, defaults to `8080` |

Signup requires one of the two email providers; without either, existing users can still sign in but no one can register.

**Local development.** Copy the template and fill in your own values. The copy is git-ignored and loaded automatically at startup:

```bash
cp application-local.properties.example application-local.properties
```

Environment variables and your IDE's run configuration both still work and take precedence.

**Render.** Set each variable under your service -> Environment. `render.yaml` already declares them with `sync: false`, so they are entered in the dashboard and never stored in the repository. `REMEMBER_ME_KEY` is generated once by the blueprint. See [docs/operations.md](docs/operations.md) for provider-by-provider setup.

## Getting started

Use Java 17 and a MySQL-compatible database. Follow the [configuration guide](docs/operations.md) for database and integration settings.

```bash
./mvnw spring-boot:run
```

Open `http://localhost:8080`. On Windows, use `mvnw.cmd`.

Run the automated tests:

```bash
./mvnw test
```
