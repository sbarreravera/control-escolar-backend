package com.graduacionesisamar.controlescolar.directory;

import com.graduacionesisamar.controlescolar.guardian.dto.GuardianResponse;
import com.graduacionesisamar.controlescolar.guardian.repository.GuardianRepository;
import com.graduacionesisamar.controlescolar.studentguardian.repository.StudentGuardianRepository;
import com.graduacionesisamar.controlescolar.security.service.SchoolAccessService;
import com.graduacionesisamar.controlescolar.academiccycle.repository.AcademicCycleRepository;
import com.graduacionesisamar.controlescolar.schoolgroup.repository.SchoolGroupRepository;
import com.graduacionesisamar.controlescolar.accessevent.dto.AccessMonitorFilterOptions;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GuardianDirectoryService {
    private final GuardianRepository guardians;
    private final StudentGuardianRepository links;
    private final SchoolAccessService access;
    private final AcademicCycleRepository cycles;
    private final SchoolGroupRepository groups;

    public record LinkedStudent(Long id, String name, String enrollmentNumber, String cycle, String grade, String group) {}
    public record Row(GuardianResponse guardian, List<LinkedStudent> students) {}
    public record DirectoryPage(List<Row> content, int page, int size, long totalElements, int totalPages) {}

    @Transactional(readOnly=true)
    public AccessMonitorFilterOptions filters(Long schoolId) {
        access.requireAccessToSchool(schoolId);
        return new AccessMonitorFilterOptions(
            cycles.findAllBySchool_IdOrderByStartDateDesc(schoolId).stream().map(c ->
                new AccessMonitorFilterOptions.CycleOption(c.getId(),c.getName(),Boolean.TRUE.equals(c.getActive()))).toList(),
            groups.findAllByAcademicCycle_School_IdOrderByGradeNameAscGroupNameAsc(schoolId).stream().map(g ->
                new AccessMonitorFilterOptions.GroupOption(g.getId(),g.getAcademicCycle().getId(),g.getGradeName(),g.getGroupName(),Boolean.TRUE.equals(g.getActive()))).toList());
    }

    @Transactional(readOnly=true)
    public DirectoryPage page(Long schoolId,int page,int size,String search,Long cycleId,Long groupId,Boolean active) {
        access.requireAccessToSchool(schoolId);
        return query(schoolId,page,size,search,cycleId,groupId,active);
    }

    private DirectoryPage query(Long schoolId,int page,int size,String search,Long cycleId,Long groupId,Boolean active) {
        var result=guardians.searchDirectory(schoolId,search==null?"":search.strip().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT),
                cycleId,groupId,active,PageRequest.of(page,size,Sort.by("fullName","id")));
        var ids=result.getContent().stream().map(g->g.getId()).toList();
        Map<Long,List<LinkedStudent>> students=new HashMap<>();
        if(!ids.isEmpty()) for(var link:links.findDirectoryLinks(schoolId,ids,cycleId,groupId)) {
            var s=link.getStudent(); var group=s.getSchoolGroup();
            students.computeIfAbsent(link.getGuardian().getId(),ignored->new ArrayList<>()).add(
                new LinkedStudent(s.getId(),s.getFirstName()+" "+s.getLastName(),s.getEnrollmentNumber(),
                    group==null?null:group.getAcademicCycle().getName(),s.getGradeName(),s.getGroupName()));
        }
        var rows=result.getContent().stream().map(g->new Row(
                new GuardianResponse(g.getId(),g.getSchool().getId(),g.getSchool().getName(),g.getExternalReference(),
                    g.getFullName(),g.getPhone(),g.getEmail(),g.getActive(),g.getCreatedAt(),g.getUpdatedAt()),
                students.getOrDefault(g.getId(),List.of()))).toList();
        return new DirectoryPage(rows,result.getNumber(),result.getSize(),result.getTotalElements(),result.getTotalPages());
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public byte[] export(Long schoolId,String search,Long cycleId,Long groupId,Boolean active) {
        access.requireAccessToSchool(schoolId);
        var first=query(schoolId,0,100,search,cycleId,groupId,active);
        DirectoryWorkbook.checkLimit(first.totalElements());
        List<String[]> rows=new ArrayList<>();
        for(int p=0;p<Math.max(1,first.totalPages());p++) {
            var batch=p==0?first:query(schoolId,p,100,search,cycleId,groupId,active);
            for(var row:batch.content()) {
                var g=row.guardian();
                rows.add(new String[]{g.externalReference(),g.fullName(),g.phone(),g.email(),
                    Boolean.TRUE.equals(g.active())?"Activo":"Inactivo",
                    join(row.students(),LinkedStudent::name),join(row.students(),LinkedStudent::enrollmentNumber),
                    join(row.students(),LinkedStudent::cycle),join(row.students(),s->Objects.toString(s.grade(),"")+" "+Objects.toString(s.group(),""))});
            }
        }
        return DirectoryWorkbook.build("Tutores",new String[]{"Clave","Tutor","Teléfono","Correo","Estado","Alumnos vinculados","Matrículas","Ciclos","Grados y grupos"},
            new int[]{26,38,22,38,16,50,36,30,24},rows);
    }

    private static String join(List<LinkedStudent> students,Function<LinkedStudent,String> value) {
        return students.stream().map(s->Objects.toString(value.apply(s),"—")).collect(Collectors.joining(" | "));
    }
}
