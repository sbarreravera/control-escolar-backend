package com.graduacionesisamar.controlescolar.security.module;

import com.graduacionesisamar.controlescolar.academiccycle.controller.AcademicCycleController;
import com.graduacionesisamar.controlescolar.appuser.entity.AppUser;
import com.graduacionesisamar.controlescolar.appuser.entity.AppUserRole;
import com.graduacionesisamar.controlescolar.appuser.repository.AppUserRepository;
import com.graduacionesisamar.controlescolar.school.entity.School;
import com.graduacionesisamar.controlescolar.schoolgroup.controller.SchoolGroupController;
import com.graduacionesisamar.controlescolar.security.service.SchoolAccessService;
import com.graduacionesisamar.controlescolar.student.controller.StudentController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommunicationsReadAccessTest {
    private final AppUserRepository repository = mock(AppUserRepository.class);
    private final SchoolAccessService schoolAccess = new SchoolAccessService(repository);
    private final SchoolModuleAuthorizationInterceptor interceptor =
            new SchoolModuleAuthorizationInterceptor(new SchoolModuleAccessService(schoolAccess));
    private final AppUser user = new AppUser();

    @BeforeEach
    void setUp() {
        School school = new School();
        school.setId(44L);
        user.setSchool(school);
        user.setRole(AppUserRole.OPERATOR);
        user.setActive(true);
        user.getModulePermissions().add("COMMUNICATIONS");
        when(repository.findByEmailIgnoreCase("teacher@example.com"))
                .thenReturn(Optional.of(user));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("teacher@example.com", null, List.of())
        );
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void communicationsCanReadOnlyDesignatedRosterLookups() throws Exception {
        assertTrue(check(StudentController.class, "findAllBySchool", "GET", Long.class));
        assertTrue(check(AcademicCycleController.class, "findAllBySchool", "GET", Long.class));
        assertTrue(check(SchoolGroupController.class, "findAllByAcademicCycle", "GET", Long.class));
        assertDenied(() -> check(StudentController.class, "findById", "GET", Long.class));
        assertDenied(() -> check(StudentController.class, "findAllBySchool", "POST", Long.class));
        assertDenied(() -> check(AcademicCycleController.class, "delete", "DELETE", Long.class));
        assertDenied(() -> check(SchoolGroupController.class, "delete", "DELETE", Long.class));
    }

    @Test
    void operatorWithoutCommunicationsOrRosterPermissionIsDenied() {
        user.getModulePermissions().clear();
        assertDenied(() -> check(StudentController.class, "findAllBySchool", "GET", Long.class));
        assertDenied(() -> check(AcademicCycleController.class, "findAllBySchool", "GET", Long.class));
        assertDenied(() -> check(SchoolGroupController.class, "findAllByAcademicCycle", "GET", Long.class));
    }

    @Test
    void schoolScopeStillRejectsOtherSchools() {
        assertDoesNotThrow(() -> schoolAccess.requireAccessToSchool(44L));
        assertDenied(() -> schoolAccess.requireAccessToSchool(3L));
    }

    private boolean check(Class<?> controller, String name, String verb, Class<?>... args) throws Exception {
        Method method = controller.getMethod(name, args);
        HandlerMethod handler = new HandlerMethod(mock(controller), method);
        return interceptor.preHandle(new MockHttpServletRequest(verb, "/"),
                new MockHttpServletResponse(), handler);
    }

    private void assertDenied(org.junit.jupiter.api.function.Executable action) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }
}
