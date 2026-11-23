# TRPG Chat notifications

This service owns the account inbox and read receipts. The main backend remains responsible for publishing and withdrawing announcements and accepting or declining campaign invitations. The inbox reads their current state through the PostgreSQL view installed by backend migration V15. Invite IDs remain stable until an invite is resolved or replaced.

The service accepts the current TRPG Chat HTTP session cookie. It checks session expiry, bans and invitation recipient on each request. It listens on port 8080 by default. The chat edge proxies the same-origin `/api/notifications` prefix here.

Build with Java 21 and `mvn verify`. Run the backend migrations before starting this service. For Vite local development start it on port 8082 with `PORT=8082`, then run the chat app with `VITE_NOTIFICATIONS=true`. The test environment is built and deployed by the deployment repository's Build k3s test site workflow.
