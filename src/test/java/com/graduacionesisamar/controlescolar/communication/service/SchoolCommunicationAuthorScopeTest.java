package com.graduacionesisamar.controlescolar.communication.service;

import com.graduacionesisamar.controlescolar.appuser.entity.AppUser;
import com.graduacionesisamar.controlescolar.appuser.entity.AppUserRole;
import com.graduacionesisamar.controlescolar.appuser.repository.AppUserRepository;
import com.graduacionesisamar.controlescolar.communication.entity.SchoolCommunication;
import com.graduacionesisamar.controlescolar.communication.entity.CommunicationStatus;
import com.graduacionesisamar.controlescolar.communication.repository.SchoolCommunicationRepository;
import com.graduacionesisamar.controlescolar.communication.repository.SchoolCommunicationRecipientRepository;
import com.graduacionesisamar.controlescolar.guardiandevice.repository.GuardianDeviceRepository;
import com.graduacionesisamar.controlescolar.notification.repository.NotificationLogRepository;
import com.graduacionesisamar.controlescolar.school.entity.School;
import com.graduacionesisamar.controlescolar.school.repository.SchoolRepository;
import com.graduacionesisamar.controlescolar.security.service.SchoolAccessService;
import com.graduacionesisamar.controlescolar.student.repository.StudentRepository;
import com.graduacionesisamar.controlescolar.studentguardian.repository.StudentGuardianRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SchoolCommunicationAuthorScopeTest {
    private final SchoolCommunicationRepository repository = mock(SchoolCommunicationRepository.class);
    private final SchoolCommunicationRecipientRepository recipients = mock(SchoolCommunicationRecipientRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final SchoolAccessService schoolAccess = new SchoolAccessService(users);
    private final SchoolCommunicationService service = new SchoolCommunicationService(
            repository, recipients, mock(StudentRepository.class),
            mock(StudentGuardianRepository.class), mock(GuardianDeviceRepository.class),
            mock(NotificationLogRepository.class), mock(SchoolRepository.class),
            users, schoolAccess
    );
    private final School school = new School();
    private final AppUser current = new AppUser();
    private final AppUser other = new AppUser();
    private final SchoolCommunication own = new SchoolCommunication();
    private final SchoolCommunication foreign = new SchoolCommunication();

    @BeforeEach
    void setUp() {
        school.setId(4L);
        current.setId(8L);
        current.setSchool(school);
        current.setRole(AppUserRole.OPERATOR);
        current.setActive(true);
        other.setId(9L);
        other.setFullName("Otro profesor");
        current.setFullName("Profesor actual");
        own.setId(10L);
        own.setSchool(school);
        own.setCreatedBy(current);
        own.setStatus(CommunicationStatus.SCHEDULED);
        foreign.setId(11L);
        foreign.setSchool(school);
        foreign.setCreatedBy(other);
        foreign.setStatus(CommunicationStatus.SCHEDULED);
        when(users.findByEmailIgnoreCase("teacher@example.com")).thenReturn(Optional.of(current));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("teacher@example.com", null, List.of())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void operatorHistoryIsScopedInRepositoryBeforeLimit() {
        when(repository.findTop100BySchool_IdAndCreatedBy_IdOrderByCreatedAtDesc(4L, 8L))
                .thenReturn(List.of(own));
        assertEquals(List.of(10L), service.findHistory(4L).stream().map(r -> r.id()).toList());
        verify(repository, never()).findTop100BySchool_IdOrderByCreatedAtDesc(anyLong());
    }

    @Test
    void operatorCannotReadRecipientsOrMutateOtherAuthorsNotice() {
        when(repository.findById(11L)).thenReturn(Optional.of(foreign));
        denied(() -> service.findOne(11L));
        denied(() -> service.findRecipients(11L));
        denied(() -> service.updateScheduled(11L, null));
        denied(() -> service.cancel(11L));
        verifyNoInteractions(recipients);
        verify(repository, never()).save(any());
    }

    @Test
    void operatorCanReadAndCancelOwnScheduledNotice() {
        when(repository.findById(10L)).thenReturn(Optional.of(own));
        assertEquals(8L, service.findOne(10L).createdById());
        assertDoesNotThrow(() -> service.findRecipients(10L));
        assertEquals(CommunicationStatus.CANCELLED, service.cancel(10L).status());
    }

    @Test
    void adminCanViewAllAuthorsAndCancelWithinSchool() {
        current.setRole(AppUserRole.ADMIN);
        when(repository.findTop100BySchool_IdOrderByCreatedAtDesc(4L)).thenReturn(List.of(own, foreign));
        when(repository.findById(11L)).thenReturn(Optional.of(foreign));
        assertEquals(List.of(8L, 9L), service.findHistory(4L).stream().map(r -> r.createdById()).toList());
        assertEquals("Otro profesor", service.findOne(11L).createdByName());
        assertEquals(CommunicationStatus.CANCELLED, service.cancel(11L).status());
    }

    @Test
    void schoolBoundaryRemainsForBothSchoolRoles() {
        School otherSchool = new School();
        otherSchool.setId(5L);
        foreign.setSchool(otherSchool);
        when(repository.findById(11L)).thenReturn(Optional.of(foreign));
        for (AppUserRole role : List.of(AppUserRole.OPERATOR, AppUserRole.ADMIN)) {
            current.setRole(role);
            denied(() -> service.findHistory(5L));
            denied(() -> service.findOne(11L));
            denied(() -> service.findRecipients(11L));
            denied(() -> service.cancel(11L));
        }
        verifyNoInteractions(recipients);
    }

    @Test
    void superAdminCanReadSelectedSchoolHistory() {
        current.setRole(AppUserRole.SUPER_ADMIN);
        when(repository.findTop100BySchool_IdOrderByCreatedAtDesc(4L)).thenReturn(List.of(foreign));
        assertEquals(9L, service.findHistory(4L).getFirst().createdById());
    }

    private void denied(org.junit.jupiter.api.function.Executable action) {
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, action).getStatusCode());
    }
}
