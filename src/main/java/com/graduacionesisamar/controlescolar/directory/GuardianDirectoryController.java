package com.graduacionesisamar.controlescolar.directory;

import com.graduacionesisamar.controlescolar.security.module.SchoolModule;
import com.graduacionesisamar.controlescolar.accessevent.dto.AccessMonitorFilterOptions;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.*;

@RestController
@RequiredArgsConstructor
@Validated
@SchoolModule(key="GUARDIANS", name="Tutores", description="Consultar, registrar, actualizar y relacionar tutores con alumnos.", defaultGranted=false, order=40)
@RequestMapping("/api/v1/guardians/directory")
public class GuardianDirectoryController {
    private final GuardianDirectoryService service;

    @GetMapping("/filters")
    public AccessMonitorFilterOptions filters(@RequestParam @Positive Long schoolId) {
        return service.filters(schoolId);
    }

    @GetMapping
    public GuardianDirectoryService.DirectoryPage page(@RequestParam @Positive Long schoolId,
            @RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="25") @Min(1) @Max(100) int size,
            @RequestParam(required=false) @Size(max=150) String search,
            @RequestParam(required=false) @Positive Long academicCycleId,
            @RequestParam(required=false) @Positive Long schoolGroupId,
            @RequestParam(required=false) Boolean active) {
        return service.page(schoolId,page,size,search,academicCycleId,schoolGroupId,active);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam @Positive Long schoolId,
            @RequestParam(required=false) @Size(max=150) String search,
            @RequestParam(required=false) @Positive Long academicCycleId,
            @RequestParam(required=false) @Positive Long schoolGroupId,
            @RequestParam(required=false) Boolean active) {
        return DirectoryWorkbook.response("tutores.xlsx",service.export(schoolId,search,academicCycleId,schoolGroupId,active));
    }
}
