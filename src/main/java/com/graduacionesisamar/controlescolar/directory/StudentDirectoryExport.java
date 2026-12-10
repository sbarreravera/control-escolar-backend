package com.graduacionesisamar.controlescolar.directory;

import com.graduacionesisamar.controlescolar.student.service.StudentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.util.ArrayList;

@Service
@RequiredArgsConstructor
public class StudentDirectoryExport {
    private final StudentService students;

    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public byte[] export(Long schoolId, String search, Long cycleId, Long groupId,
                         Boolean active, String sort, String direction) {
        var first=students.findPageBySchool(schoolId,0,100,search,cycleId,groupId,active,sort,direction);
        DirectoryWorkbook.checkLimit(first.totalElements());
        var rows=new ArrayList<String[]>();
        for(int p=0;p<Math.max(1,first.totalPages());p++) {
            var batch=p==0?first:students.findPageBySchool(schoolId,p,100,search,cycleId,groupId,active,sort,direction);
            for(var s:batch.content()) rows.add(new String[]{s.enrollmentNumber(),s.firstName()+" "+s.lastName(),
                    s.academicCycleName(),s.gradeName(),s.groupName(),Boolean.TRUE.equals(s.active())?"Activo":"Inactivo"});
        }
        return DirectoryWorkbook.build("Alumnos",new String[]{"Matrícula","Alumno","Ciclo escolar","Grado","Grupo","Estado"},
                new int[]{26,42,24,14,14,16},rows);
    }
}
