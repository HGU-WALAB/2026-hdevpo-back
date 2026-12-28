# H-DevPo Backend

H-DevPo helps Handong Global University students turn their work into a developer portfolio. It brings together GitHub repositories, mileage records (coursework and extracurricular activities) and personal activities. Students can also generate a CV with an LLM and share it by link.

This repository is the REST API. The web client is [2026-hdevpo-front](https://github.com/HGU-WALAB/2026-hdevpo-front).

**Naim Kim** was the backend lead in a team of two at WA Lab.

**Stack:** Java 8 source level, Spring Boot 2.7, Spring Security with JWT cookies, JPA, MyBatis, MySQL, packaged as a WAR for Tomcat.

## Repository list

The list screen shows every GitHub repository a student can add to the portfolio. The API reads it from MySQL. Reading the list never calls GitHub. Refreshing it, saving a selection and editing a repository do.

```mermaid
flowchart LR
    Client["Web client"]
    API["H-DevPo API"]
    Cache[("MySQL<br/>repository cache")]
    GitHub["GitHub API"]

    Client -- "1. refresh" --> API
    API -- "repository list, 100 per page" --> GitHub
    API -- "insert or update rows" --> Cache

    Client -- "2. list" --> API
    API -- "read only" --> Cache

    Client -- "3. save selection" --> API
    API -- "details for selected repositories only" --> GitHub
```

| Step | Endpoint | GitHub calls |
|---|---|---|
| Refresh | `POST /api/portfolio/repositories/github-cache/refresh` | About one per page of repositories |
| List | `GET /api/portfolio/repositories` | None |
| Save selection | `PUT /api/portfolio/repositories` | Contribution check, details and languages for each selected repository |

### Why a cache table

Asking GitHub for details of each repository makes the number of calls grow with the number of repositories. The list needs only fields that GitHub already returns in its paged list, so the API stores those fields and reads them back. Language breakdowns need a call per repository, so they are loaded only for the few that a student selects.

The trade-offs:

- **Data can be out of date.** The list shows the state at the last refresh. There is no automatic expiry; the student decides when to refresh.
- **The first list is empty** until the first refresh.
- **Refresh adds and updates rows but does not remove them.** A repository deleted on GitHub stays in the list until the student disconnects GitHub.
- **Sorting, search and paging run in application memory.**

## Main API areas

| Path | Purpose |
|---|---|
| `/api/portfolio` | Profile, tech stack, linked mileage, section order, HTML export |
| `/api/portfolio/repositories` | Repository cache, selection, custom titles and descriptions |
| `/api/portfolio/activities` | Personal activities |
| `/api/portfolio/cv` | CV prompts, HTML generation through the OpenAI API, saved CVs |
| `/api/portfolio/share` | Shared CV pages |
| `/api/mileage` | Mileage search, capability milestones, awards, other activity records, announcements |
| `/api/mileage/github` | Connect and disconnect a GitHub account |

Swagger UI is at `/swagger-ui.html`, behind its own login.

## Test

You need JDK 17. The tests use in-memory H2 and mocked GitHub and OpenAI calls, so no database or key is needed.

```bash
sh ./gradlew build
```

Without a local JDK, use Docker:

```bash
docker run --rm -v "$PWD":/app -w /app eclipse-temurin:17-jdk sh ./gradlew build
```

CI runs the same build on every push and pull request.

## Run

The full application needs files that the lab keeps outside this repository: `src/main/resources/application.yml`, the MySQL schema, and the Hisnet login and scholarship controller classes listed in `.gitignore`.

`application.yml` must define:

- `spring.datasource.*`
- `mybatis.mapper-locations`
- `custom.jwt.secret`
- `app.frontend-url`
- `file.dir`, `file.upload-dir`
- `github.client-id`, `github.client-secret`, `github.redirect-uri`, `github.token-url`, `github.api-base-url`, `github.token-encryption-key`
- `openai.api.key` (only for CV generation)
- `swagger.auth.user`, `swagger.auth.password`

[`application-test.yml`](src/test/resources/application-test.yml) shows the structure with dummy values.

```bash
sh ./gradlew bootRun
```

`sh ./gradlew bootWar` writes `build/libs/milestone25_1.war` for Tomcat.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for the issue, branch and commit workflow (in Korean).

---

## 한국어 요약

H-DevPo는 한동대학교 학생이 GitHub 레포지토리, 마일리지, 활동 기록을 모아 개발자 포트폴리오를 만드는 서비스입니다. LLM으로 이력서를 만들어 링크로 공유할 수도 있습니다. 이 저장소는 백엔드 API입니다.

- **역할:** 김나임, 백엔드 리드 (WA Lab, 2인 팀)
- **레포 목록:** 새로고침할 때만 GitHub에서 목록을 받아 MySQL 캐시 테이블에 저장하고, 목록 조회는 캐시만 읽습니다. 언어 비율 같은 상세 정보는 선택한 레포만 가져옵니다.
- **감수한 점:** 목록은 마지막 새로고침 시점의 정보입니다. GitHub에서 삭제한 레포는 연결을 해제할 때까지 목록에 남습니다.
- **테스트:** JDK 17에서 `sh ./gradlew build`. 데이터베이스나 API 키가 필요 없습니다.
- **협업 방식:** [CONTRIBUTING.md](CONTRIBUTING.md)
