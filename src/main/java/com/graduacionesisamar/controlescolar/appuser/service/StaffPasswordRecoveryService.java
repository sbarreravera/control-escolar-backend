package com.graduacionesisamar.controlescolar.appuser.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class StaffPasswordRecoveryService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final AppUserSessionService sessions;

    record Account(long id, String email, String passwordHash, boolean eligible) {}
    public record ResetMail(String email, String token) {
        @Override public String toString() { return "ResetMail[redacted]"; }
    }

    @Transactional
    public Optional<ResetMail> request(String email) {
        var accounts = jdbc.query("""
                SELECT u.id,u.email,u.password_hash,
                  (u.active AND u.archived_at IS NULL AND
                    (u.school_id IS NULL OR s.active IS TRUE)) AS eligible
                FROM app_users u LEFT JOIN schools s ON s.id=u.school_id
                WHERE lower(u.email)=lower(?) FOR UPDATE OF u
                """, (rs,n) -> new Account(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getBoolean(4)), email.strip());
        if (accounts.isEmpty() || !accounts.getFirst().eligible()) return Optional.empty();
        Account account = accounts.getFirst();
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        int changed = jdbc.update("""
                INSERT INTO staff_password_reset(user_id,token_hash,account_fingerprint,requested_at,expires_at)
                VALUES (?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP + INTERVAL '1 hour')
                ON CONFLICT(user_id) DO UPDATE SET token_hash=EXCLUDED.token_hash,
                    account_fingerprint=EXCLUDED.account_fingerprint,requested_at=EXCLUDED.requested_at,expires_at=EXCLUDED.expires_at
                WHERE staff_password_reset.requested_at <= CURRENT_TIMESTAMP - INTERVAL '5 minutes'
                """, account.id(), digest(token), fingerprint(account));
        return changed == 1 ? Optional.of(new ResetMail(account.email(),token)) : Optional.empty();
    }

    @Transactional
    public void complete(String token, String password) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) throw invalidLink();
        if (password == null || password.length() < 8 || password.isBlank()
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La contraseña debe tener al menos 8 caracteres y máximo 72 bytes.");
        }
        String hash = digest(token);
        var ids = jdbc.query("SELECT user_id FROM staff_password_reset WHERE token_hash=? AND expires_at>CURRENT_TIMESTAMP",
                (rs,n) -> rs.getLong(1),hash);
        if (ids.isEmpty()) throw invalidLink();
        var accounts = jdbc.query("""
                SELECT u.id,u.email,u.password_hash,
                  (u.active AND u.archived_at IS NULL AND
                    (u.school_id IS NULL OR s.active IS TRUE)) AS eligible
                FROM app_users u LEFT JOIN schools s ON s.id=u.school_id
                WHERE u.id=? FOR UPDATE OF u
                """, (rs,n) -> new Account(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getBoolean(4)),ids.getFirst());
        if (accounts.isEmpty() || !accounts.getFirst().eligible()) throw invalidLink();
        Account account=accounts.getFirst();
        int consumed=jdbc.update("""
                DELETE FROM staff_password_reset WHERE user_id=? AND token_hash=?
                    AND account_fingerprint=? AND expires_at>CURRENT_TIMESTAMP
                """,account.id(),hash,fingerprint(account));
        if (consumed!=1) throw invalidLink();
        jdbc.update("UPDATE app_users SET password_hash=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",
                passwords.encode(password),account.id());
        sessions.invalidateAllForPrincipal(account.email());
    }

    static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static String fingerprint(Account account) {
        return digest(account.email()+"\n"+account.passwordHash());
    }

    private static ResponseStatusException invalidLink() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,"El enlace no es válido o ha vencido. Solicita uno nuevo.");
    }
}
