# CLAUDE.md

@AGENTS.md

## Claude Code specifics
- Prefer the commands in the table above; run `mvn test -Punit` before saying framework work is done.
- When asked to "add tests for <endpoint>", follow the recipe in AGENTS.md. If an OpenAPI spec is
  available, you may run `generate-tests` to draft, but review and adapt the output to the rules.
- When a CI run failed, run `mvn -q compile exec:java -Dexec.args="triage --print"` (after the tests have
  produced `target/surefire-reports`) and start from its report.
- Never print or commit values of `ANTHROPIC_API_KEY` or any `auth.*` secret.
