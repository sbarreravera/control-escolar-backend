package com.graduacionesisamar.controlescolar.directory;

import com.graduacionesisamar.controlescolar.student.service.StudentService;
import com.graduacionesisamar.controlescolar.student.dto.StudentResponse;
import com.graduacionesisamar.controlescolar.student.dto.StudentPageResponse;
import com.graduacionesisamar.controlescolar.student.entity.Student;
import com.graduacionesisamar.controlescolar.guardian.entity.Guardian;
import com.graduacionesisamar.controlescolar.guardian.repository.GuardianRepository;
import com.graduacionesisamar.controlescolar.studentguardian.entity.StudentGuardian;
import com.graduacionesisamar.controlescolar.studentguardian.repository.StudentGuardianRepository;
import com.graduacionesisamar.controlescolar.academiccycle.repository.AcademicCycleRepository;
import com.graduacionesisamar.controlescolar.schoolgroup.repository.SchoolGroupRepository;
import com.graduacionesisamar.controlescolar.school.entity.School;
import com.graduacionesisamar.controlescolar.security.service.SchoolAccessService;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.ByteArrayInputStream;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DirectoryExportTest {
    @Test
    void studentExportUsesAllPagesAndPreservesFiltersAndText() throws Exception {
        var service=mock(StudentService.class);
        var row=new StudentResponse(1L,4L,"School","00018","Ana","Pérez","1","A",31L,20L,"2026-2027",true,null,null);
        when(service.findPageBySchool(4L,0,100,"Ana",20L,31L,true,"studentName","asc"))
            .thenReturn(new StudentPageResponse(java.util.Collections.nCopies(100,row),0,100,101,2,true,false));
        when(service.findPageBySchool(4L,1,100,"Ana",20L,31L,true,"studentName","asc"))
            .thenReturn(new StudentPageResponse(List.of(row),1,100,101,2,false,true));
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(new StudentDirectoryExport(service)
                .export(4L,"Ana",20L,31L,true,"studentName","asc")))) {
            var sheet=book.getSheetAt(0);
            assertEquals(102,sheet.getPhysicalNumberOfRows());
            assertEquals("00018",sheet.getRow(101).getCell(0).getStringCellValue());
        }
    }

    @Test
    void guardianExportUsesSameScopeAndOneRowPerTutorWithMultipleChildren() throws Exception {
        var guardians=mock(GuardianRepository.class);
        var links=mock(StudentGuardianRepository.class);
        var access=mock(SchoolAccessService.class);
        var service=new GuardianDirectoryService(guardians,links,access,mock(AcademicCycleRepository.class),mock(SchoolGroupRepository.class));
        var school=new School();school.setId(4L);school.setName("School");
        var tutor=new Guardian();tutor.setId(8L);tutor.setSchool(school);tutor.setFullName("Tutor");tutor.setPhone("001234");tutor.setActive(true);
        var first=student(1L,"Ana","0001",school,tutor);
        var second=student(2L,"Luis","0002",school,tutor);
        when(guardians.searchDirectory(eq(4L),eq("0001"),eq(20L),eq(31L),eq(true),any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(tutor)));
        when(links.findDirectoryLinks(4L,List.of(8L),20L,31L)).thenReturn(List.of(first,second));
        var page=service.page(4L,0,25,"0001",20L,31L,true);
        assertEquals(1,page.totalElements());assertEquals(2,page.content().getFirst().students().size());
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(service.export(4L,"0001",20L,31L,true)))) {
            var sheet=book.getSheetAt(0);
            assertEquals(2,sheet.getPhysicalNumberOfRows());
            assertEquals("001234",sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("0001 | 0002",sheet.getRow(1).getCell(6).getStringCellValue());
        }
        verify(access,times(2)).requireAccessToSchool(4L);
    }

    @Test
    void guardianDirectoryDeniesOtherSchoolBeforeReading() {
        var guardians=mock(GuardianRepository.class);
        var links=mock(StudentGuardianRepository.class);
        var access=mock(SchoolAccessService.class);
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(access).requireAccessToSchool(99L);
        var service=new GuardianDirectoryService(guardians,links,access,mock(AcademicCycleRepository.class),mock(SchoolGroupRepository.class));
        assertThrows(ResponseStatusException.class,()->service.page(99L,0,25,"",null,null,null));
        assertThrows(ResponseStatusException.class,()->service.export(99L,"",null,null,null));
        verifyNoInteractions(guardians,links);
    }

    private StudentGuardian student(Long id,String name,String enrollment,School school,Guardian tutor) {
        var student=new Student();student.setId(id);student.setFirstName(name);student.setLastName("Pérez");
        student.setEnrollmentNumber(enrollment);student.setSchool(school);
        var link=new StudentGuardian();link.setStudent(student);link.setGuardian(tutor);return link;
    }
}
