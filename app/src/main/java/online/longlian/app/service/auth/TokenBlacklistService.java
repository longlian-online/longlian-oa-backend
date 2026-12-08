package online.longlian.app.service.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.util.JwtUtil;
import online.longlian.app.pojo.bo.common.TokenRevocationSnapshotBO;
import online.longlian.app.pojo.entity.TokenBlacklist;
import online.longlian.common.enumeration.TokenType;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class TokenBlacklistService {
    private final TokenRevocationStore store;
    private final JwtUtil jwtUtil;
    private final Clock clock;

    public void addToBlacklist(String token, TokenType tokenType, Long userId, String reason, long expireSeconds) {
        if (expireSeconds <= 0) {
            return;
        }
        save(TokenRevocationStore.digest(token), tokenType, userId, reason, expireSeconds);
    }

    public boolean isBlacklisted(String token) {
        Claims claims = jwtUtil.parseTokenIfValid(token);
        if (claims == null) {
            return false;
        }
        TokenType type = tokenType(claims);
        long userId = Long.parseLong(claims.getSubject());
        long issuedAt = issuedAt(claims);
        String digest = TokenRevocationStore.digest(token);
        long now = clock.millis();
        TokenRevocationSnapshotBO snapshot = store.entries(type, userId);
        return snapshot.containsActiveRevocation(digest, issuedAt, now);
    }

    public void removeFromBlacklist(String token) {
        Claims claims;
        try {
            claims = jwtUtil.parseToken(token);
        } catch (ExpiredJwtException e) {
            claims = e.getClaims();
        }
        store.remove(tokenType(claims), Long.parseLong(claims.getSubject()), token);
    }

    public void blacklistAllUserTokens(TokenType tokenType, Long userId, String reason) {
        blacklistUserTokensBefore(tokenType, userId, clock.millis(), reason);
    }

    public void blacklistUserTokensBefore(TokenType tokenType, Long userId, long cutoffMillis, String reason) {
        String key = tokenType.getCode() + ":user:" + userId + ":before:" + cutoffMillis;
        save(key, tokenType, userId, reason, jwtUtil.getExpirationSeconds());
    }

    private void save(String key, TokenType type, Long userId, String reason, long expireSeconds) {
        LocalDateTime now = LocalDateTime.now(clock);
        store.save(TokenBlacklist.builder().token(key).tokenType(type).userId(userId).reason(reason)
                .createdAt(now).updatedAt(now).expiredAt(now.plusSeconds(expireSeconds)).build());
    }

    private TokenType tokenType(Claims claims) {
        String type = claims.get("type", String.class);
        if ("user".equals(type)) {
            return TokenType.User;
        }
        if ("admin".equals(type)) {
            return TokenType.Admin;
        }
        throw new IllegalArgumentException("未知凭证类型");
    }

    private long issuedAt(Claims claims) {
        Long precise = claims.get("issuedAtMillis", Long.class);
        if (precise != null) {
            return precise;
        }
        return claims.getIssuedAt() != null ? claims.getIssuedAt().getTime() : Long.MIN_VALUE;
    }
}
