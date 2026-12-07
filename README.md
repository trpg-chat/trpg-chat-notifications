# TRPG Chat notifications

This service owns the account inbox and read receipts. The main backend remains responsible for publishing and withdrawing announcements and accepting or declining campaign invitations. The inbox reads their current state through the PostgreSQL view installed by backend migration V15. Invite IDs remain stable until an invite is resolved or replaced.

The service accepts the current TRPG Chat HTTP session cookie. It checks session expiry, bans and invitation recipient on each request. It listens on port 8080 by default. The chat edge proxies the same-origin `/api/notifications` prefix here.

Build with Java 21 and `mvn verify`. Run the backend migrations before starting this service. For Vite local development start it on port 8082 with `PORT=8082`, then run the chat app with `VITE_NOTIFICATIONS=true`. Before pushing changes, run `docker build --tag trpg-notifications:check .` locally. Build the test site using the deployment repository’s `deploy/local-release.sh test trpg-chat-test.yaml` command.

## 许可证

本仓库采用 [PolyForm Noncommercial License 1.0.0](LICENSE)。原版或改版的商业用途如超出公开许可范围，须另行取得书面授权。适用范围、历史版本与第三方授权见[许可证说明](LICENSE-SCOPE.md)。
