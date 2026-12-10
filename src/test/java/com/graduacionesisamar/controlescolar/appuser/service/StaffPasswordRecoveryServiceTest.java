package com.graduacionesisamar.controlescolar.appuser.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StaffPasswordRecoveryServiceTest {
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final PasswordEncoder encoder=mock(PasswordEncoder.class);
    private final AppUserSessionService sessions=mock(AppUserSessionService.class);
    private final StaffPasswordRecoveryService service=new StaffPasswordRecoveryService(jdbc,encoder,sessions);
    private final String token="A".repeat(43);
    private final StaffPasswordRecoveryService.Account account=
            new StaffPasswordRecoveryService.Account(7L,"staff@example.com","oldHash",true);

    @Test
    void unknownAccountDoesNotIssueToken() {
        doReturn(List.of()).when(jdbc).query(anyString(),any(RowMapper.class),eq("unknown@example.com"));
        assertTrue(service.request("unknown@example.com").isEmpty());
        verifyNoInteractions(encoder,sessions);
    }

    @Test
    void invalidTokenOrOversizePasswordDoesNotTouchDatabase() {
        assertThrows(ResponseStatusException.class,()->service.complete("invalid","password123"));
        assertThrows(ResponseStatusException.class,()->service.complete(token,"ñ".repeat(40)));
        verifyNoInteractions(jdbc,encoder,sessions);
    }

    @Test
    void expiredOrConsumedTokenCannotChangePassword() {
        doReturn(List.of()).when(jdbc).query(anyString(),any(RowMapper.class),eq(StaffPasswordRecoveryService.digest(token)));
        assertThrows(ResponseStatusException.class,()->service.complete(token,"newPassword123"));
        verifyNoInteractions(encoder,sessions);
    }

    @Test
    void validTokenIsConsumedAndSessionsInvalidated() {
        String hash=StaffPasswordRecoveryService.digest(token);
        String fingerprint=StaffPasswordRecoveryService.digest("staff@example.com\noldHash");
        doReturn(List.of(7L)).when(jdbc).query(anyString(),any(RowMapper.class),eq(hash));
        doReturn(List.of(account)).when(jdbc).query(anyString(),any(RowMapper.class),eq(7L));
        when(jdbc.update(contains("DELETE FROM staff_password_reset"),eq(7L),eq(hash),eq(fingerprint))).thenReturn(1,0);
        when(encoder.encode("newPassword123")).thenReturn("newHash");
        service.complete(token,"newPassword123");
        assertThrows(ResponseStatusException.class,()->service.complete(token,"newPassword456"));
        verify(jdbc).update(contains("UPDATE app_users"),eq("newHash"),eq(7L));
        verify(sessions).invalidateAllForPrincipal("staff@example.com");
        verify(encoder,times(1)).encode(anyString());
    }
}
