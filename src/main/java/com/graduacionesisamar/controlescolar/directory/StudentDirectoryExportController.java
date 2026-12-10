package com.graduacionesisamar.controlescolar.directory;

import com.graduacionesisamar.controlescolar.security.module.SchoolModule;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@SchoolModule(key="STUDENTS", name="Alumnos", description="Consultar, registrar y actualizar alumnos.", defaultGranted=false, order=20)
@RequestMapping("/api/v1/students")
public class StudentDirectoryExportController {
    private final StudentDirectoryExport service;
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam Long schoolId,
            @RequestParam(required=false) String search,
            @RequestParam(required=false) Long academicCycleId,
            @RequestParam(required=false) Long schoolGroupId,
            @RequestParam(required=false) Boolean active,
            @RequestParam(defaultValue="studentName") String sort,
            @RequestParam(defaultValue="asc") String direction) {
        return DirectoryWorkbook.response("alumnos.xlsx",service.export(schoolId,search,academicCycleId,schoolGroupId,active,sort,direction));
    }
}
