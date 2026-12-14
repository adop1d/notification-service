# Replay fixtures

`WorkflowReplayTest` skips while these files are absent. Capture them from a
deployment that still runs the pre-006 image, before switching it:

```sh
temporal workflow show --workflow-id <id> --output json > websocket-v1.json
temporal workflow show --workflow-id <external-id> --output json > external-v1.json
```

Use one WebSocket notification for `websocket-v1.json`; it may still be
waiting on its timer. Capture `external-v1.json` after the first successful
external send. Histories contain the workflow input (user id, title, body);
sanitize those values before committing, then re-run `WorkflowReplayTest`.
