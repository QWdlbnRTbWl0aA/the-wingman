Treat dev as the integration branch and source of truth.
Start new feature branches from up-to-date dev.
Rebase onto dev before submitting work for review, resolve
conflicts, and rerun tests.

Shared dependencies must be integrated into dev before
dependent features are developed. Do not independently
copy shared infrastructure from other feature branches.
Raise unresolved dependencies with the user.
