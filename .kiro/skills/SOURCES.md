# Agent skills: sources

Third-party skills copied as-is from the repositories below on 2026-11-29. Each folder keeps the
upstream license file. To update a skill, re-copy its folder from the same path.

| Skill | Source repository | Path | Commit | License file |
|---|---|---|---|---|
| `java-springboot` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `skills/java-springboot` | `93fc8b9ee3ef` | LICENSE |
| `java-hibernate-jpa` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `skills/java-hibernate-jpa` | `93fc8b9ee3ef` | LICENSE |
| `spring-boot-testing` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `skills/spring-boot-testing` | `93fc8b9ee3ef` | LICENSE |
| `spring-security` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `skills/spring-security` | `93fc8b9ee3ef` | LICENSE |
| `test-gap-audit` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `skills/test-gap-audit` | `93fc8b9ee3ef` | LICENSE |
| `docs-sync-audit` | [github/awesome-copilot](https://github.com/github/awesome-copilot) | `skills/docs-sync-audit` | `93fc8b9ee3ef` | LICENSE |
| `mysql-patterns` | [affaan-m/ECC](https://github.com/affaan-m/ECC) | `skills/mysql-patterns` | `4adeee6732a1` | LICENSE |
| `e2e-testing` | [affaan-m/ECC](https://github.com/affaan-m/ECC) | `.kiro/skills/e2e-testing` | `4adeee6732a1` | LICENSE |
| `angular-developer` | [angular/skills](https://github.com/angular/skills) | `angular-developer` | `8be7db32d66e` | LICENSE-NOTE.md (see note) |
| `impeccable` | [pbakaus/impeccable](https://github.com/pbakaus/impeccable) | `.kiro/skills/impeccable` | `89dd7ea1627f` | LICENSE, NOTICE.md |
| `accessibility-engineering` | [addyosmani/agent-skills](https://github.com/addyosmani/agent-skills) | `skills/accessibility-engineering` | `e997ac5b9a74` | LICENSE |
| `security-audit` | [cloudflare/security-audit-skill](https://github.com/cloudflare/security-audit-skill) | `skills/security-audit` | `c1c8a8c14710` | LICENSE |

Note: the angular/skills repository has no LICENSE file. Its SKILL.md front matter declares
`license: MIT` with "Copyright 2026 Google LLC"; `angular-developer/LICENSE-NOTE.md` records that.

These skills give general advice. When one disagrees with this project's conventions (error format,
test setup, build commands), the project wins: see "Agent skills" in `.kiro/steering/project-memory.md`.

Three general working-habit skills (verification-before-completion, systematic-debugging,
karpathy-guidelines) are installed at user level (`%USERPROFILE%\.kiro\skills`), not in this repository.
