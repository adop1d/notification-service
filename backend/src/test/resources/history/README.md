# Replay fixtures

`WorkflowReplayTest` replays both files against the versioned workflow.

`websocket-v1.json` came from a real pre-006 execution. It was sanitized
(user id, title, body) before commit; keep that practice for new captures.
`external-v1.json` was generated with `TestWorkflowEnvironment` running an
email workflow with fake activities, so it exercises the external branch
without provider payloads.

To refresh from a real deployment:

```sh
temporal workflow show --workflow-id <id> --output json > websocket-v1.json
temporal workflow show --workflow-id <external-id> --output json > external-v1.json
```

Histories contain the workflow input (user id, title, body); sanitize those
values before committing, then re-run `WorkflowReplayTest`.
