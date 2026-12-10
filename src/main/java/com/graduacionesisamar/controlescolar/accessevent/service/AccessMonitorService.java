package com.graduacionesisamar.controlescolar.accessevent.service;

import com.graduacionesisamar.controlescolar.academiccycle.repository.AcademicCycleRepository;
import com.graduacionesisamar.controlescolar.appuser.repository.AppUserRepository;
import com.graduacionesisamar.controlescolar.schoolgroup.repository.SchoolGroupRepository;
import com.graduacionesisamar.controlescolar.accessevent.dto.AccessMonitorFilterOptions;
import com.graduacionesisamar.controlescolar.accessevent.dto.AccessMonitorEventResponse;
import com.graduacionesisamar.controlescolar.accessevent.dto.AccessMonitorPageResponse;
import com.graduacionesisamar.controlescolar.accessevent.entity.AccessEvent;
import com.graduacionesisamar.controlescolar.accessevent.entity.AccessEventType;
import com.graduacionesisamar.controlescolar.accessevent.repository.AccessEventRepository;
import com.graduacionesisamar.controlescolar.schoolgroup.entity.SchoolGroup;
import com.graduacionesisamar.controlescolar.security.service.SchoolAccessService;
import com.graduacionesisamar.controlescolar.student.entity.Student;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;

/**
 * Read-only history separated from the scan and notification workflow.
 * Access is scoped by both the authenticated user's school and query school.
 */
@Service
@RequiredArgsConstructor
public class AccessMonitorService {
    private static final ZoneId SCHOOL_TIME_ZONE =
            ZoneId.of("America/Mexico_City");

    private final AccessEventRepository accessEventRepository;
    private final SchoolAccessService schoolAccessService;
    private final AcademicCycleRepository academicCycleRepository;
    private final SchoolGroupRepository schoolGroupRepository;
    private final AppUserRepository appUserRepository;

    @Transactional(readOnly = true)
    public AccessMonitorFilterOptions findFilterOptions(Long schoolId) {
        schoolAccessService.requireAccessToSchool(schoolId);

        var cycles = academicCycleRepository
                .findAllBySchool_IdOrderByStartDateDesc(schoolId)
                .stream()
                .map(cycle -> new AccessMonitorFilterOptions.CycleOption(
                        cycle.getId(), cycle.getName(),
                        Boolean.TRUE.equals(cycle.getActive())
                ))
                .toList();

        var groups = schoolGroupRepository
                .findAllByAcademicCycle_School_IdOrderByGradeNameAscGroupNameAsc(schoolId)
                .stream()
                .map(group -> new AccessMonitorFilterOptions.GroupOption(
                        group.getId(), group.getAcademicCycle().getId(),
                        group.getGradeName(), group.getGroupName(),
                        Boolean.TRUE.equals(group.getActive())
                ))
                .toList();

        return new AccessMonitorFilterOptions(cycles, groups);
    }

    @Transactional(readOnly = true)
    public AccessMonitorPageResponse findPage(
            Long schoolId,
            LocalDate date,
            int page,
            int size,
            String search,
            Long academicCycleId,
            Long schoolGroupId,
            AccessEventType eventType
    ) {
        Page<AccessEvent> records = queryEvents(schoolId, date, page, size, search,
                academicCycleId, schoolGroupId, eventType);

        return new AccessMonitorPageResponse(
                date,
                records.getContent().stream().map(this::toResponse).toList(),
                records.getNumber(),
                records.getSize(),
                records.getTotalElements(),
                records.getTotalPages(),
                records.isFirst(),
                records.isLast()
        );
    }


    private Page<AccessEvent> queryEvents(Long schoolId, LocalDate date, int page, int size,
                                          String search, Long academicCycleId, Long schoolGroupId,
                                          AccessEventType eventType) {
        schoolAccessService.requireAccessToSchool(schoolId);

        DayWindow day = windowFor(date);
        String normalizedSearch = search == null
                ? ""
                : search.strip().replaceAll("\\s+", " ")
                        .toLowerCase(Locale.ROOT);

        Specification<AccessEvent> specification = (root, query, cb) -> {
            Join<AccessEvent, Student> student =
                    root.join("student", JoinType.INNER);
            List<Predicate> filters = new ArrayList<>();
            filters.add(cb.equal(student.get("school").get("id"), schoolId));
            filters.add(cb.greaterThanOrEqualTo(
                    root.get("occurredAt"), day.start()
            ));
            filters.add(cb.lessThan(root.get("occurredAt"), day.end()));

            if (eventType != null) {
                filters.add(cb.equal(root.get("eventType"), eventType));
            }
            if (academicCycleId != null) {
                filters.add(cb.equal(
                        student.get("schoolGroup").get("academicCycle").get("id"),
                        academicCycleId
                ));
            }
            if (schoolGroupId != null) {
                filters.add(cb.equal(
                        student.get("schoolGroup").get("id"),
                        schoolGroupId
                ));
            }
            if (!normalizedSearch.isEmpty()) {
                String match = "%" + escapeLike(normalizedSearch) + "%";
                var first = cb.lower(student.get("firstName"));
                var last = cb.lower(student.get("lastName"));
                filters.add(cb.or(
                        cb.like(cb.lower(student.get("enrollmentNumber")),
                                match, '\\'),
                        cb.like(first, match, '\\'),
                        cb.like(last, match, '\\'),
                        cb.like(cb.concat(cb.concat(first, " "), last),
                                match, '\\'),
                        cb.like(cb.concat(cb.concat(last, " "), first),
                                match, '\\')
                ));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };

        var sort = Sort.by(Sort.Direction.DESC, "occurredAt")
                .and(Sort.by(Sort.Direction.DESC, "id"));

        return accessEventRepository.findAll(
                specification,
                PageRequest.of(page, size, sort)
        );
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public byte[] exportExcel(Long schoolId, LocalDate date, String search, Long academicCycleId,
                              Long schoolGroupId, AccessEventType eventType) {
        // Same authorized query and stable order as the monitor, within one database snapshot.
        var first = queryEvents(schoolId,date,0,100,search,academicCycleId,schoolGroupId,eventType);
        if (first.getTotalElements() > 20000) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Demasiados movimientos para una exportación. Aplica filtros adicionales.");
        }
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
             var output = new java.io.ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Accesos");
            String[] headers = {"Fecha", "Hora", "Alumno", "Matrícula", "Ciclo actual",
                    "Grado", "Grupo", "Movimiento", "Captura", "Lector / dispositivo", "Registrado por"};
            int[] widths = {14,14,38,25,23,14,14,15,18,28,38};
            var header = sheet.createRow(0);
            var style = workbook.createCellStyle();
            var font = workbook.createFont();
            font.setBold(true);
            style.setFont(font);
            for (int i=0;i<headers.length;i++) {
                var cell=header.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(style);
                sheet.setColumnWidth(i,widths[i]*256);
            }
            var time = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
            int rowNumber=1;
            for (int p=0;p<Math.max(1,first.getTotalPages());p++) {
                var batch=p==0?first:queryEvents(schoolId,date,p,100,search,academicCycleId,schoolGroupId,eventType);
                Map<Long, String> recorderNames = recorderNames(batch.getContent());
                for (var access:batch.getContent()) {
                    var event=toResponse(access);
                    String recorder = access.getRecordedBy() == null
                            ? "Sin identificar"
                            : recorderNames.getOrDefault(access.getRecordedBy(), "Sin identificar");
                    var local=event.occurredAt().atZoneSameInstant(SCHOOL_TIME_ZONE);
                    String[] values={local.toLocalDate().toString(),time.format(local),event.studentName(),
                            event.enrollmentNumber(),event.academicCycleName(),event.gradeName(),event.groupName(),
                            event.eventType()==AccessEventType.ENTRY?"Entrada":"Salida",
                            switch(event.captureMethod().name()) {
                                case "QR_USB" -> "Lector USB"; case "QR_CAMERA" -> "Cámara"; default -> "Manual";
                            },event.deviceName(),recorder};
                    var row=sheet.createRow(rowNumber++);
                    // Explicit string cells preserve matrícula and prevent formula execution.
                    for(int i=0;i<values.length;i++) row.createCell(i).setCellValue(values[i]==null?"":values[i]);
                }
            }
            sheet.createFreezePane(0,1);
            sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0,Math.max(0,rowNumber-1),0,headers.length-1));
            workbook.write(output);
            return output.toByteArray();
        } catch (java.io.IOException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR,"No se pudo generar el Excel.");
        }
    }

    private Map<Long, String> recorderNames(List<AccessEvent> events) {
        var ids = events.stream().map(AccessEvent::getRecordedBy)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            // Only resolve IDs from the authorized events, including archived staff.
            appUserRepository.findAllById(ids).forEach(user -> {
                if (user.getFullName() != null && !user.getFullName().isBlank()) {
                    names.put(user.getId(), user.getFullName());
                }
            });
        }
        return names;
    }

    private static String escapeLike(String search) {
        return search.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    static DayWindow windowFor(LocalDate date) {
        OffsetDateTime start =
                date.atStartOfDay(SCHOOL_TIME_ZONE).toOffsetDateTime();
        OffsetDateTime end =
                date.plusDays(1).atStartOfDay(SCHOOL_TIME_ZONE).toOffsetDateTime();
        return new DayWindow(start, end);
    }

    record DayWindow(OffsetDateTime start, OffsetDateTime end) {}

    private AccessMonitorEventResponse toResponse(AccessEvent event) {
        Student student = event.getStudent();
        SchoolGroup group = student.getSchoolGroup();
        return new AccessMonitorEventResponse(
                event.getId(),
                student.getId(),
                student.getFirstName() + " " + student.getLastName(),
                student.getEnrollmentNumber(),
                group == null ? null : group.getAcademicCycle().getName(),
                student.getGradeName(),
                student.getGroupName(),
                event.getEventType(),
                event.getCaptureMethod(),
                event.getOccurredAt(),
                event.getDeviceName()
        );
    }
}
