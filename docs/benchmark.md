# Repository list benchmark

How fast is the repository list, and why the cached number alone says little.

## What is measured, and the caveat

The repository list has two paths, and they are timed **separately**:

| | Request | What it does |
|---|---|---|
| **cold** | `POST /api/portfolio/repositories/github-cache/refresh` | Calls GitHub live: `GET /user/repos`, one call per 100 repositories, one after another, then writes the rows into `_sw_mileage_portfolio_github_repo_cache`. |
| **warm** | `GET /api/portfolio/repositories` | Reads the cache table only. It never calls GitHub. |

**Caveat: a warm number is a cache hit.** Putting it next to the old live time ("28 s → 10 ms") compares two different kinds of work. The honest summary has three numbers:

1. **Before (old live fan-out).** Up to commit `0cd9870^` (April 2026), every list request called GitHub: the list API, then one `GET /repos/{owner}/{repo}/commits?per_page=1` *per repository* for its commit count. The ~28 s average (p95 43 s) came from production logs of that version. `0cd9870` removed the per-repository calls, and `ebf0533` / `1ee1c23` moved the list to the cache table. It can be re-measured with the same script; see "Old live path" below.
2. **After, cold.** One refresh, now without the per-repository calls. It costs one GitHub call per 100 repositories, so it grows with the number of repositories and with GitHub's latency.
3. **After, warm.** Every list request after a refresh. This is the "about 10 ms" figure.

The list stays as fresh as the last refresh. A user presses refresh (or the front end calls it) when they want new GitHub data; otherwise they see the cached rows.

## Running it

You need a running H-DevPo server and your **own** login token. The cold path also needs a GitHub account linked to that user. With a linked OAuth token the refresh uses `GET /user/repos`. Without one it falls back to the public `GET /users/{username}/repos` and returns a `NO_GITHUB_TOKEN` warning.

```sh
# ACCESS_TOKEN: value of the "accessToken" cookie after you log in (browser dev tools → Application → Cookies).
# Keep it out of shell history, commits and shared output.
read -rs ACCESS_TOKEN && export ACCESS_TOKEN
BASE_URL=http://localhost:8080 ./scripts/bench-repositories.sh
```

Options (environment variables):

| Variable | Default | Meaning |
|---|---|---|
| `COLD_RUNS` | 5 | refresh requests (each one calls GitHub) |
| `WARM_RUNS` | 100 | list requests (after one warm-up request that is not counted) |
| `MODE` | `both` | `cold`, `warm` or `both` |
| `VISIBLE_ONLY` | `false` | `true` times `?visible_only=true` (the list the export uses) instead of `?page=1&per_page=20` |

Each run prints n, min, median, p95 and max in milliseconds. Requests that do not return 200 are counted and left out. Times are `curl`'s `time_total`, so they include the network between the client and the server. Run the script from the server's own machine (or the same network) to keep that small. Write down where you ran it.

Requirements: `bash`, `curl`, `awk`, `sort` (Git Bash on Windows works).

### Old live path

To time the version before the cache:

```sh
git worktree add ../hdevpo-before-cache 0cd9870^
# build and run it with the same configuration, then:
BASE_URL=http://localhost:8080 MODE=warm WARM_RUNS=5 ./scripts/bench-repositories.sh
```

On that version `GET /api/portfolio/repositories` calls GitHub on every request, so the "warm" label does not apply. Read that number as the old live time. Keep the run count low: each request makes one GitHub call per repository plus the list calls and counts against the hourly limit of 5,000.

## Reporting results

Write each result with its context, for example:

> cold refresh, 120 repositories: median X s (n=5) · warm list: median Y ms, p95 Z ms (n=100) · server: …, client on the same host · 2027-01-xx

Keep run results out of this file: they change with the account, the number of repositories and GitHub's latency. They belong in the PR or commit message that reports a run.
