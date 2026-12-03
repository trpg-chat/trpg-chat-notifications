package chat.tabletop.notifications;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/notifications")
class Inbox {
    private static final int PAGE_SIZE = 30;
    private final JdbcTemplate db;

    Inbox(JdbcTemplate db) {
        this.db = db;
    }

    enum Kind { INVITATION, ANNOUNCEMENT }

    record Notice(Kind kind, long id, String title, String body, Instant occurredAt,
                  Long serverId, Long channelId, boolean read) {}

    record Page(List<Notice> items, long unread, boolean hasMore) {}

    @GetMapping
    ResponseEntity<Page> list(HttpServletRequest request, @RequestParam(defaultValue = "0") int page) {
        long user = authenticate(request);
        if (page < 0 || page > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var items = db.query("""
                SELECT n.*,r.user_id IS NOT NULL AS read
                FROM notification_inbox n
                LEFT JOIN notification_reads r ON r.user_id=? AND r.kind=n.kind AND r.source_id=n.source_id
                WHERE (n.user_id=? OR n.user_id IS NULL)
                ORDER BY n.occurred_at DESC,n.kind,n.source_id DESC LIMIT ? OFFSET ?
                """, (row, index) -> new Notice(Kind.valueOf(row.getString("kind")), row.getLong("source_id"),
                row.getString("title"), row.getString("body"), row.getTimestamp("occurred_at").toInstant(),
                row.getObject("server_id", Long.class), row.getObject("channel_id", Long.class), row.getBoolean("read")),
                user, user, PAGE_SIZE + 1, page * PAGE_SIZE);
        long unread = db.queryForObject("""
                SELECT count(*) FROM notification_inbox n
                WHERE (n.user_id=? OR n.user_id IS NULL) AND NOT EXISTS (
                    SELECT 1 FROM notification_reads r WHERE r.user_id=? AND r.kind=n.kind AND r.source_id=n.source_id
                )
                """, Long.class, user, user);
        boolean hasMore = items.size() > PAGE_SIZE && page < 100;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Page(items.subList(0, Math.min(PAGE_SIZE, items.size())), unread, hasMore));
    }

    @PutMapping("/{kind}/{id}/read")
    ResponseEntity<Void> markRead(HttpServletRequest request, @PathVariable Kind kind, @PathVariable long id) {
        long user = authenticate(request);
        if (!sameOrigin(request)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        // The visibility check and receipt write share one PostgreSQL statement.
        db.update("""
                INSERT INTO notification_reads (user_id,kind,source_id)
                SELECT ?,n.kind,n.source_id FROM notification_inbox n
                WHERE n.kind=? AND n.source_id=? AND (n.user_id=? OR n.user_id IS NULL)
                ON CONFLICT DO NOTHING
                """, user, kind.name(), id, user);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private long authenticate(HttpServletRequest request) {
        var cookies = request.getCookies();
        if (cookies == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var token = Arrays.stream(cookies).filter(cookie -> "trpg_session".equals(cookie.getName()))
                .map(Cookie::getValue).findFirst().orElse("");
        if (token.length() != 43) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return db.query("""
                SELECT u.id FROM sessions s JOIN users u ON u.id=s.user_id
                WHERE s.token_hash=? AND s.expires_at>now() AND NOT u.banned
                """, (row, index) -> row.getLong(1), hash(token)).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private boolean sameOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (origin == null) return !"cross-site".equals(request.getHeader("Sec-Fetch-Site"));
        try {
            var uri = URI.create(origin);
            int port = uri.getPort() == -1 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
            return request.getScheme().equalsIgnoreCase(uri.getScheme())
                    && request.getServerName().equalsIgnoreCase(uri.getHost()) && request.getServerPort() == port;
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
