package com.graduacionesisamar.controlescolar.accessevent.service;

import com.graduacionesisamar.controlescolar.accessevent.controller.AccessMonitorController;
import com.graduacionesisamar.controlescolar.appuser.entity.AppUser;
import com.graduacionesisamar.controlescolar.appuser.repository.AppUserRepository;
import com.graduacionesisamar.controlescolar.accessevent.dto.AccessMonitorFilterOptions;
import com.graduacionesisamar.controlescolar.academiccycle.entity.AcademicCycle;
import com.graduacionesisamar.controlescolar.academiccycle.repository.AcademicCycleRepository;
import com.graduacionesisamar.controlescolar.schoolgroup.entity.SchoolGroup;
import com.graduacionesisamar.controlescolar.schoolgroup.repository.SchoolGroupRepository;
import com.graduacionesisamar.controlescolar.accessevent.dto.AccessMonitorPageResponse;
import com.graduacionesisamar.controlescolar.accessevent.entity.AccessEvent;
import com.graduacionesisamar.controlescolar.accessevent.entity.AccessEventType;
import com.graduacionesisamar.controlescolar.accessevent.entity.CaptureMethod;
import com.graduacionesisamar.controlescolar.accessevent.repository.AccessEventRepository;
import com.graduacionesisamar.controlescolar.school.entity.School;
import com.graduacionesisamar.controlescolar.security.module.SchoolModule;
import com.graduacionesisamar.controlescolar.security.service.SchoolAccessService;
import com.graduacionesisamar.controlescolar.student.entity.Student;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccessMonitorServiceTest {

    @Mock AccessEventRepository accessEventRepository;
    @Mock AppUserRepository appUserRepository;
    @Mock SchoolAccessService schoolAccessService;
    @Mock AcademicCycleRepository academicCycleRepository;
    @Mock SchoolGroupRepository schoolGroupRepository;
    @InjectMocks AccessMonitorService service;

    @Test
    void usesMexicoCityLocalDayWithExclusiveNextMidnight() {
        var window = AccessMonitorService.windowFor(LocalDate.of(2026, 11, 6));
        assertEquals(
                OffsetDateTime.of(2026, 11, 6, 0, 0, 0, 0, ZoneOffset.ofHours(-6)),
                window.start()
        );
        assertEquals(
                OffsetDateTime.of(2026, 11, 7, 0, 0, 0, 0, ZoneOffset.ofHours(-6)),
                window.end()
        );
    }

    @Test
    void returnsReadOnlyPaginatedEventsScopedToRequestedSchool() {
        Student student = new Student();
        student.setId(18L);
        student.setFirstName("Ana");
        student.setLastName("Pérez");
        student.setEnrollmentNumber("261018");
        student.setGradeName("1");
        student.setGroupName("A");
        School school = new School();
        school.setId(44L);
        student.setSchool(school);

        AccessEvent accessEvent = new AccessEvent();
        accessEvent.setId(20L);
        accessEvent.setStudent(student);
        accessEvent.setEventType(AccessEventType.ENTRY);
        accessEvent.setCaptureMethod(CaptureMethod.QR_USB);
        accessEvent.setOccurredAt(OffsetDateTime.parse("2026-11-06T07:35:00-06:00"));
        accessEvent.setDeviceName("Entrada 1");

        when(accessEventRepository.findAll(
                any(Specification.class),
                any(Pageable.class)
        )).thenReturn(new PageImpl<>(List.of(accessEvent)));

        AccessMonitorPageResponse result = service.findPage(
                44L,
                LocalDate.of(2026, 11, 6),
                0,
                25,
                "Ana",
                null,
                null,
                AccessEventType.ENTRY
        );

        assertEquals(1, result.totalElements());
        assertEquals(1, result.content().size());
        assertEquals("Ana Pérez", result.content().getFirst().studentName());
        assertEquals("261018", result.content().getFirst().enrollmentNumber());
        assertEquals("1", result.content().getFirst().gradeName());
        assertEquals(AccessEventType.ENTRY, result.content().getFirst().eventType());
        assertEquals("Entrada 1", result.content().getFirst().deviceName());

        verify(schoolAccessService).requireAccessToSchool(44L);
        ArgumentCaptor<Pageable> pageCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(accessEventRepository).findAll(any(Specification.class), pageCaptor.capture());
        assertEquals(0, pageCaptor.getValue().getPageNumber());
        assertEquals(25, pageCaptor.getValue().getPageSize());
        assertEquals("occurredAt: DESC,id: DESC", pageCaptor.getValue().getSort().toString());
        verifyNoMoreInteractions(accessEventRepository);
    }

    @Test
    void deniesAccessToAnotherSchoolBeforeQueryingDatabase() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(schoolAccessService).requireAccessToSchool(999L);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.findPage(
                        999L,
                        LocalDate.of(2026, 11, 6),
                        0, 25, "", null, null, null
                )
        );

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verifyNoInteractions(accessEventRepository);
    }

    @Test
    void returnsOnlyAuthorizedSchoolAcademicFilters() {
        School school = new School();
        school.setId(44L);

        AcademicCycle cycle = new AcademicCycle();
        cycle.setId(20L);
        cycle.setSchool(school);
        cycle.setName("2026-2027");
        cycle.setActive(true);

        SchoolGroup group = new SchoolGroup();
        group.setId(31L);
        group.setAcademicCycle(cycle);
        group.setGradeName("1");
        group.setGroupName("A");
        group.setActive(true);

        when(academicCycleRepository.findAllBySchool_IdOrderByStartDateDesc(44L))
                .thenReturn(List.of(cycle));
        when(schoolGroupRepository
                .findAllByAcademicCycle_School_IdOrderByGradeNameAscGroupNameAsc(44L))
                .thenReturn(List.of(group));

        AccessMonitorFilterOptions result = service.findFilterOptions(44L);

        assertEquals("2026-2027", result.cycles().getFirst().name());
        assertEquals(20L, result.groups().getFirst().academicCycleId());
        assertEquals("A", result.groups().getFirst().groupName());
        verify(schoolAccessService).requireAccessToSchool(44L);
        verifyNoInteractions(accessEventRepository);
    }

    @Test
    void deniesOtherSchoolWhenLoadingFilterOptions() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(schoolAccessService).requireAccessToSchool(999L);

        assertThrows(
                ResponseStatusException.class,
                () -> service.findFilterOptions(999L)
        );

        verifyNoInteractions(academicCycleRepository, schoolGroupRepository);
    }

    @Test
    void exportsAllPagesAsRealWorkbookWithTextCells() throws Exception {
        Student student = new Student();
        student.setId(18L);
        student.setFirstName("Ana");
        student.setLastName("Pérez");
        student.setEnrollmentNumber("00018");
        student.setGradeName("1");
        student.setGroupName("A");
        AccessEvent event = new AccessEvent();
        event.setId(20L);
        event.setStudent(student);
        event.setEventType(AccessEventType.ENTRY);
        event.setCaptureMethod(CaptureMethod.QR_USB);
        event.setOccurredAt(OffsetDateTime.parse("2026-11-06T13:35:00Z"));
        event.setDeviceName("=1+1");
        event.setRecordedBy(5L);
        AppUser entryRecorder = new AppUser();
        entryRecorder.setId(5L);
        entryRecorder.setFullName("Personal de entrada");
        AppUser exitRecorder = new AppUser();
        exitRecorder.setId(6L);
        exitRecorder.setFullName("Personal de salida");
        exitRecorder.setActive(false);
        exitRecorder.setArchivedAt(OffsetDateTime.parse("2026-11-07T00:00:00Z"));
        AccessEvent exit = new AccessEvent();
        exit.setId(21L);
        exit.setStudent(student);
        exit.setEventType(AccessEventType.EXIT);
        exit.setCaptureMethod(CaptureMethod.QR_CAMERA);
        exit.setOccurredAt(OffsetDateTime.parse("2026-11-06T19:35:00Z"));
        exit.setRecordedBy(6L);
        exit.setDeviceName("=1+1");
        when(appUserRepository.findAllById(List.of(5L))).thenReturn(List.of(entryRecorder));
        when(appUserRepository.findAllById(List.of(6L))).thenReturn(List.of(exitRecorder));
        when(accessEventRepository.findAll(any(Specification.class),any(Pageable.class)))
                .thenAnswer(call -> {
                    Pageable page=call.getArgument(1);
                    return new PageImpl<>(java.util.Collections.nCopies(
                            page.getPageNumber()==0?100:1,page.getPageNumber()==0?event:exit),page,101);
                });
        byte[] bytes=service.exportExcel(44L,LocalDate.of(2026,11,6),"Ana",20L,31L,null);
        try(var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            var sheet=workbook.getSheetAt(0);
            assertEquals(102,sheet.getPhysicalNumberOfRows());
            assertEquals("07:35:00",sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("00018",sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals(org.apache.poi.ss.usermodel.CellType.STRING,sheet.getRow(1).getCell(9).getCellType());
            assertEquals("=1+1",sheet.getRow(101).getCell(9).getStringCellValue());
            assertEquals("Registrado por",sheet.getRow(0).getCell(10).getStringCellValue());
            assertEquals("Personal de entrada",sheet.getRow(1).getCell(10).getStringCellValue());
            assertEquals("Personal de salida",sheet.getRow(101).getCell(10).getStringCellValue());
            assertEquals("Salida",sheet.getRow(101).getCell(7).getStringCellValue());
        }
        verify(schoolAccessService,times(2)).requireAccessToSchool(44L);
        verify(appUserRepository).findAllById(List.of(5L));
        verify(appUserRepository).findAllById(List.of(6L));
    }

    @Test
    void exportKeepsEventsWithUnknownRecorder() throws Exception {
        Student student = new Student();
        student.setId(18L);
        student.setFirstName("Ana");
        student.setLastName("Pérez");
        student.setEnrollmentNumber("00018");
        AccessEvent event = new AccessEvent();
        event.setStudent(student);
        event.setEventType(AccessEventType.ENTRY);
        event.setCaptureMethod(CaptureMethod.QR_USB);
        event.setOccurredAt(OffsetDateTime.parse("2026-11-06T13:35:00Z"));
        when(accessEventRepository.findAll(any(Specification.class),any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(event)));
        byte[] bytes=service.exportExcel(44L,LocalDate.of(2026,11,6),null,null,null,null);
        try(var workbook=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            assertEquals("Sin identificar",workbook.getSheetAt(0).getRow(1).getCell(10).getStringCellValue());
        }
        verifyNoInteractions(appUserRepository);
    }

    @Test
    void exportDeniesOtherSchoolBeforeReadingEvents() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(schoolAccessService).requireAccessToSchool(999L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.exportExcel(999L,LocalDate.of(2026,11,6),null,null,null,null)).getStatusCode());
        verifyNoInteractions(accessEventRepository, appUserRepository);
    }

    @Test
    void controllerRequiresSeparateAccessMonitorModule() {
        SchoolModule access = AccessMonitorController.class.getAnnotation(SchoolModule.class);
        assertNotNull(access);
        assertEquals("ACCESS_MONITOR", access.key());
        assertFalse(access.defaultGranted());
    }
}
