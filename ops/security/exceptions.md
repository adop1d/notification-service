# Security exceptions

Every ignored critical or high finding must have a row here before its CVE is
added to `.trivyignore`. The exception expires automatically: remove the CVE
from `.trivyignore` on the expiry date and re-scan.

| CVE | Severity | Owner | Approved | Expires | Justification |
|---|---|---|---|---|---|
| _none_ | | | | | |

Rules:

- Critical: 7 days to remediate; emergency fix within 24 h when exploited.
- High: 30 days. Moderate: 90 days.
- An exception must name the compensating control and the upstream fix link.
- Expired exceptions block production promotion.
